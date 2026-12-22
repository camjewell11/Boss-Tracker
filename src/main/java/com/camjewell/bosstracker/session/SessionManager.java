package com.camjewell.bosstracker.session;

import com.camjewell.bosstracker.BossTrackerConfig;
import com.camjewell.bosstracker.boss.Boss;
import com.camjewell.bosstracker.boss.KillTiming;
import com.camjewell.bosstracker.boss.TimingFamily;
import com.camjewell.bosstracker.chat.ChatKillParser;
import com.camjewell.bosstracker.history.SessionHistoryManager;
import com.camjewell.bosstracker.loot.LootTracker;
import com.camjewell.bosstracker.persistence.BossStats;
import com.camjewell.bosstracker.persistence.BossStatsStore;
import com.camjewell.bosstracker.persistence.LiveSessionStore;
import com.camjewell.bosstracker.persistence.SessionHistoryEntry;
import com.camjewell.bosstracker.persistence.SessionHistoryStore;
import com.camjewell.bosstracker.persistence.Trip;
import com.camjewell.bosstracker.persistence.TripEndReason;
import com.camjewell.bosstracker.util.TimeFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.concurrent.Executor;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.slayer.SlayerPluginService;

/**
 * Owns the live {@link BossSession} and drives its lifecycle from game events. Replaces the
 * original plugin's ~1600-line god-object plugin class: chat parsing lives in
 * {@link ChatKillParser}, per-boss data lives in {@link Boss}, and this class only orchestrates
 * session state transitions.
 */
@Slf4j
@Singleton
public class SessionManager
{
	@Inject
	private BossTrackerConfig config;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Client client;

	@Inject
	private BossStatsStore statsStore;

	@Inject
	private GoalManager goalManager;

	@Inject
	private LootTracker lootTracker;

	@Inject
	private SessionHistoryStore historyStore;

	@Inject
	private LiveSessionStore liveSessionStore;

	@Inject
	private BossAreaTracker areaTracker;

	@Inject
	private SessionHistoryManager historyManager;

	@Inject
	private ClientThread clientThread;

	/**
	 * Ticks spent outside the boss's learned area during an open trip. A few are allowed so a
	 * step outside the edge of an area, or a knockback, doesn't end the trip.
	 */
	private int ticksOutsideArea;
	private static final int LEAVE_AREA_GRACE_TICKS = 10;

	/** Last time the player was seen raiding for the session's raid; see checkSessionTimeout. */
	private Instant lastRaidPresence;

	/** Last raid-state reading, logged on change so the varbits' meanings can be confirmed. */
	private int lastRaidStateValue = -1;

	/**
	 * Bound via the Slayer plugin's own module, pulled in through {@code @PluginDependency} on
	 * {@link com.camjewell.bosstracker.BossTrackerPlugin}. Only reports live task data while the
	 * Slayer plugin is actually enabled and running; otherwise its fields stay at their unset
	 * defaults (null/0), which {@link #isOnSlayerTaskFor} treats as "not on task".
	 */
	@Inject
	private SlayerPluginService slayerPluginService;

	@Getter
	private BossSession session;

	/**
	 * Retained after {@link #end()} so the "!Info" chat command and side panel can still show
	 * the last completed session's stats.
	 */
	@Getter
	private BossSession lastCompletedSession;

	private final FamilyKillClock familyClock = new FamilyKillClock();

	private Boss currentAttackedBoss;
	private String currentAttackedNpcName;
	private int attackCount;
	private int ticksSinceLastAttack;
	private int currentAttackTimeoutTicks;
	private boolean earlyStartPending;
	private boolean autoResumed;
	private int ticksSinceTimeoutCheck;

	private static final Duration PENDING_SELF_REPORTED_TIMEOUT = Duration.ofMinutes(2);

	private Boss pendingSelfReportedBoss;
	private Integer pendingKillCount;
	private Integer pendingDurationSeconds;
	private Instant pendingSelfReportedSince;

	/**
	 * The Fractured Archive run in progress: true from its start until it's cleared or wiped,
	 * with the team's deaths so far (the game's running total) and the player's own.
	 */
	private boolean inArchiveRun;
	private int archiveRunTeamDeaths;
	private int archiveRunOwnDeaths;

	private Executor asyncExecutor;

	/** What the running session looked like when it was last saved, so a tick only saves a change. */
	private int checkpointSignature;
	/** The account whose cut-off session has been looked for since the client started. */
	private long recoveryCheckedFor = -1;

	/**
	 * Must be called once by the plugin during startUp() with an executor that runs off the
	 * client thread; persistence is a no-op until this is set.
	 */
	public void setAsyncExecutor(Executor executor)
	{
		this.asyncExecutor = executor;
	}

	// ---- chat ----

	public void onChatMessage(String message, boolean inFightCavesOrInferno)
	{
		if (ChatKillParser.isOwnPetMessage(message))
		{
			onPetObtained();
			return;
		}

		if (trackArchiveRun(message))
		{
			return;
		}

		boolean resumedByThisMessage = false;
		if (session != null && session.isPaused()
			&& ChatKillParser.isRecognizedBossMessage(message, config.dksSelector(), inFightCavesOrInferno))
		{
			resume();
			resumedByThisMessage = true;
		}

		Boss earlyStartBoss = ChatKillParser.findEarlyStartBoss(message);
		if (earlyStartBoss != null)
		{
			triggerEarlyStart(earlyStartBoss);
		}

		Boss kcBoss = ChatKillParser.findKcBoss(message, config.dksSelector());
		if (kcBoss != null)
		{
			int killCount = ChatKillParser.parseKillCount(message);
			log.debug("KC message matched boss={} killCount={} message=\"{}\"", kcBoss, killCount, message);
			lootTracker.onKillCount(kcBoss, killCount);
			if (kcBoss.getTiming() == KillTiming.HITSPLAT)
			{
				finalizeHitsplatKill(kcBoss, killCount, resumedByThisMessage);
			}
			else
			{
				discardStalePendingSelfReported();
				pendingSelfReportedBoss = kcBoss;
				pendingKillCount = killCount;
				markPendingTouched();
				tryFinalizePendingSelfReported();
			}
			return;
		}

		// Checked unconditionally, not just while pendingSelfReportedBoss is already set: the
		// kill-count and duration messages for a SELF_REPORTED boss (e.g. Chambers of Xeric) don't
		// always arrive in the same order, so whichever shows up first must be buffered rather than
		// discarded, or the kill silently never finalizes if the duration happens to lead.
		Integer seconds = ChatKillParser.parseDurationSeconds(message, inFightCavesOrInferno);
		if (seconds != null)
		{
			discardStalePendingSelfReported();
			log.debug("Duration message matched pendingBoss={} seconds={} message=\"{}\"",
				pendingSelfReportedBoss, seconds, message);
			pendingDurationSeconds = seconds;
			markPendingTouched();
			tryFinalizePendingSelfReported();
		}
		else if (pendingSelfReportedBoss != null)
		{
			log.debug("Awaiting duration for pendingBoss={}, unmatched message=\"{}\"", pendingSelfReportedBoss, message);
		}
	}

	/**
	 * Follows a Fractured Archive run's start, deaths and wipe, so a clear can add its deaths to
	 * the session. Deaths outside a run are ignored, so another raid's death messages can't count.
	 *
	 * @return true if the message was one of these and needs no further handling
	 */
	private boolean trackArchiveRun(String message)
	{
		if (ChatKillParser.isFracturedArchiveStart(message))
		{
			inArchiveRun = true;
			archiveRunTeamDeaths = 0;
			archiveRunOwnDeaths = 0;
			return true;
		}
		if (ChatKillParser.isFracturedArchiveWipe(message))
		{
			log.debug("Fractured Archive run wiped with {} team deaths", archiveRunTeamDeaths);
			inArchiveRun = false;
			return true;
		}
		if (!inArchiveRun)
		{
			return false;
		}
		Integer totalDeaths = ChatKillParser.parseRaidTotalDeaths(message);
		if (totalDeaths == null)
		{
			return false;
		}
		archiveRunTeamDeaths = totalDeaths;
		if (ChatKillParser.isOwnRaidDeath(message))
		{
			archiveRunOwnDeaths++;
		}
		return true;
	}

	private void markPendingTouched()
	{
		if (pendingSelfReportedSince == null)
		{
			pendingSelfReportedSince = Instant.now();
		}
	}

	/**
	 * Drops a half-paired self-reported kill (kill-count message received with no matching
	 * duration, or vice versa) once it's old enough that the missing half clearly isn't coming.
	 * Without this, a single dropped/unparsed message on one kill could sit around indefinitely
	 * and get wrongly paired with an unrelated kill of the same boss much later.
	 */
	private void discardStalePendingSelfReported()
	{
		if (pendingSelfReportedSince == null
			|| Duration.between(pendingSelfReportedSince, Instant.now()).compareTo(PENDING_SELF_REPORTED_TIMEOUT) <= 0)
		{
			return;
		}

		log.debug("Discarding stale pending self-reported kill: boss={} killCount={} durationSeconds={}",
			pendingSelfReportedBoss, pendingKillCount, pendingDurationSeconds);
		pendingSelfReportedBoss = null;
		pendingKillCount = null;
		pendingDurationSeconds = null;
		pendingSelfReportedSince = null;
	}

	private void tryFinalizePendingSelfReported()
	{
		if (pendingSelfReportedBoss != null && pendingKillCount != null && pendingDurationSeconds != null)
		{
			finalizeKill(pendingSelfReportedBoss, pendingKillCount, pendingDurationSeconds);
			pendingSelfReportedBoss = null;
			pendingKillCount = null;
			pendingDurationSeconds = null;
			pendingSelfReportedSince = null;
		}
		else if (pendingSelfReportedBoss != null || pendingDurationSeconds != null)
		{
			log.debug("Still awaiting finalize: boss={} killCount={} durationSeconds={}",
				pendingSelfReportedBoss, pendingKillCount, pendingDurationSeconds);
		}
	}

	/**
	 * @param resumedByThisMessage true when this kill's own message auto-resumed a paused
	 * session. The fight then ran while paused, and resume() has already cleared its start time,
	 * so the duration is unknown rather than zero. Recording it as 0:00 would make it the fastest
	 * kill and drag the average down, so it is estimated from the average fight time instead.
	 */
	private void finalizeHitsplatKill(Boss boss, int killCount, boolean resumedByThisMessage)
	{
		String key = clockKey(boss, currentAttackedNpcName);
		Instant start = familyClock.peek(key);
		familyClock.clear(key);
		attackCount = 0;

		if (start == null && resumedByThisMessage)
		{
			int estimate = estimateKillSeconds(boss);
			if (estimate <= 0)
			{
				log.debug("Skipping untimed kill of {} (kc {}): paused, and no average to estimate from",
					boss, killCount);
				return;
			}
			log.debug("Estimating untimed kill of {} (kc {}) at {}s: it finished while paused",
				boss, killCount, estimate);
			finalizeKill(boss, killCount, estimate, true);
			return;
		}

		int durationSeconds = start != null ? (int) Duration.between(start, Instant.now()).getSeconds() : 0;
		finalizeKill(boss, killCount, durationSeconds, false);
	}

	/**
	 * Average pure fight time for {@code boss}: this session's if it has timed kills, otherwise the
	 * saved history. Deliberately not the session's displayed average, which in ACTUAL mode also
	 * includes idle time.
	 *
	 * @return seconds, or -1 if neither source has anything to average.
	 */
	private int estimateKillSeconds(Boss boss)
	{
		if (session != null && session.getBoss() == boss && session.getKillsThisSession() > 0)
		{
			return session.getCumulativeKillTimeSeconds() / session.getKillsThisSession();
		}
		return lootTracker.historicalAverageKillSeconds(boss);
	}

	private void finalizeKill(Boss boss, int killCount, int durationSeconds)
	{
		finalizeKill(boss, killCount, durationSeconds, false);
	}

	/**
	 * @param estimated the duration is an average standing in for an unknown fight time. It still
	 * feeds the totals, which leaves the average unchanged, but never counts as a fastest kill.
	 */
	private void finalizeKill(Boss boss, int killCount, int durationSeconds, boolean estimated)
	{
		boolean bossChanged = session == null || session.getBoss() != boss;
		if (bossChanged)
		{
			if (session != null)
			{
				closeOpenTrip(session, TripEndReason.SESSION_ENDED);
				maybeAnnounceOnChange(session);
				persistSession(session);
				persistHistory(session);
				clearCheckpoint();
			}
			session = new BossSession(boss);
			lootTracker.startNewSession(boss);
		}

		session.setKillsThisSession(session.getKillsThisSession() + 1);
		if (boss.tracksTeamDeaths())
		{
			session.setTeamDeaths(session.getTeamDeaths() + archiveRunTeamDeaths);
			session.setOwnDeaths(session.getOwnDeaths() + archiveRunOwnDeaths);
			inArchiveRun = false;
			archiveRunTeamDeaths = 0;
			archiveRunOwnDeaths = 0;
		}
		recordTripKill(durationSeconds);
		session.setKillCount(killCount);

		goalManager.ensureLoaded(boss);
		goalManager.onKillCounted(boss, killCount);

		boolean isFirstKillOfSession = session.getKillsThisSession() == 1;
		if (isFirstKillOfSession)
		{
			session.setSessionStart(Instant.now());
		}
		if (isFirstKillOfSession || autoResumed)
		{
			session.setTimerOffsetSeconds(session.getTimerOffsetSeconds() + durationSeconds);
			autoResumed = false;
		}

		session.setCumulativeKillTimeSeconds(session.getCumulativeKillTimeSeconds() + durationSeconds);
		if (!estimated)
		{
			session.setFastestKillSeconds(Math.min(session.getFastestKillSeconds(), durationSeconds));
		}
		session.setLastKillAt(Instant.now());
		if (isOnSlayerTaskFor(boss))
		{
			session.setOnSlayerTask(true);
		}
		if (petMessageAt != null && Duration.between(petMessageAt, Instant.now()).compareTo(PET_MESSAGE_WINDOW) <= 0)
		{
			// The pet message arrived before the kill count that created this session.
			recordPet(boss);
		}
		petMessageAt = null;

		recalculateKph();
		maybeAnnounceKillDuration(boss, durationSeconds);
		maybePrintKphInChat();
		persistKill(boss, killCount, durationSeconds, estimated);
	}

	/**
	 * @return true if a Slayer task is currently active and this boss counts toward it.
	 * <p>
	 * The Slayer plugin clears the task name as soon as the assignment completes, so a non-empty
	 * name is sufficient to prove a task is active; the remaining count is deliberately not checked,
	 * because it can already have hit zero by the time the final kill's chat message is parsed.
	 */
	/**
	 * How long a pet message waits for its kill. The two arrive on the same tick, in either
	 * order, so this only needs to cover that.
	 */
	private static final Duration PET_MESSAGE_WINDOW = Duration.ofSeconds(10);

	/** When a pet message arrived that no session had yet claimed, or null. */
	private Instant petMessageAt;

	private void onPetObtained()
	{
		if (session != null)
		{
			recordPet(session.getBoss());
			return;
		}
		// On a session's first kill the message can arrive before the kill count that creates
		// the session; finalizeKill picks it up from here.
		petMessageAt = Instant.now();
	}

	private void recordPet(Boss boss)
	{
		log.debug("Pet obtained during session for {}", boss);
		session.setPetObtained(true);
		lootTracker.recordPetDrop(boss);
	}

	private boolean isOnSlayerTaskFor(Boss boss)
	{
		if (slayerPluginService == null)
		{
			return false;
		}
		String task = slayerPluginService.getTask();
		if (task == null || task.isEmpty())
		{
			return false;
		}
		boolean onTask = boss.countsForSlayerTask(task);
		if (!onTask)
		{
			log.debug("Slayer task '{}' does not credit {}", task, boss.getBossName());
		}
		return onTask;
	}

	private void recalculateKph()
	{
		int totalTimeSeconds = session.getCalcMode() == CalcMode.VIRTUAL
			? session.getCumulativeKillTimeSeconds()
			: computeActualElapsedSeconds();

		int killsThisSession = session.getKillsThisSession();
		int averageKillTime = killsThisSession > 0 ? totalTimeSeconds / killsThisSession : 0;
		session.setAverageKillTimeSeconds(averageKillTime);
		session.setKillsPerHour(averageKillTime == 0 ? 0 : 3600.0 / averageKillTime);
		session.setIdleSeconds(Math.max(0, totalTimeSeconds - session.getCumulativeKillTimeSeconds()));
	}

	/**
	 * Real wall-clock time elapsed since the session's first kill, plus the offset accounting
	 * for the fight already in progress when tracking started, minus any paused time. Used for
	 * ACTUAL calc mode and always used for the "session time" display regardless of calc mode.
	 */
	public int computeActualElapsedSeconds()
	{
		if (session == null)
		{
			return 0;
		}
		long elapsed = Duration.between(session.getSessionStart(), Instant.now()).getSeconds();
		return (int) elapsed + session.getTimerOffsetSeconds() - totalPausedSeconds();
	}

	/**
	 * The session time the side panel shows: the running session's, still counting, or else the
	 * last ended session's final time, as History records it.
	 */
	public int computeDisplayedElapsedSeconds()
	{
		if (session != null)
		{
			return computeActualElapsedSeconds();
		}
		if (lastCompletedSession == null || lastCompletedSession.getLastKillAt() == null)
		{
			return 0;
		}
		return computeFinalSessionSeconds(lastCompletedSession);
	}

	/**
	 * Completed pauses plus the one currently in progress, if any. {@code pausedSeconds} is only
	 * banked by {@link #resume()}, so counting it alone leaves the live timer running throughout a
	 * pause and then snapping backwards on resume.
	 */
	private int totalPausedSeconds()
	{
		int paused = session.getPausedSeconds();
		if (session.isPaused() && session.getPauseStart() != null)
		{
			paused += (int) Duration.between(session.getPauseStart(), Instant.now()).getSeconds();
		}
		return paused;
	}

	public void toggleCalcMode()
	{
		if (session != null)
		{
			session.setCalcMode(session.getCalcMode() == CalcMode.ACTUAL ? CalcMode.VIRTUAL : CalcMode.ACTUAL);
			recalculateKph();
		}
	}

	// ---- hitsplat / attack tracking ----

	public void onHitsplatApplied(NPC npc)
	{
		Boss boss = Boss.byNpcName(npc.getName());
		if (boss == null || boss.getTiming() != KillTiming.HITSPLAT)
		{
			return;
		}

		ticksSinceLastAttack = 0;
		earlyStartPending = false;

		attackCount++;
		if (attackCount == 1)
		{
			startNewAttackSequence(boss, npc.getName());
		}
		else if (!npc.getName().equals(currentAttackedNpcName) && !boss.isMultiPhase())
		{
			attackCount = 1;
			startNewAttackSequence(boss, npc.getName());
		}
	}

	private void startNewAttackSequence(Boss boss, String npcName)
	{
		currentAttackedBoss = boss;
		currentAttackedNpcName = npcName;
		currentAttackTimeoutTicks = boss.getAttackTimeoutTicks();
		familyClock.start(clockKey(boss, npcName));
	}

	private void triggerEarlyStart(Boss boss)
	{
		String key = clockKey(boss, boss.getBossName());
		if (familyClock.peek(key) == null)
		{
			familyClock.start(key);
			earlyStartPending = true;
			currentAttackedBoss = boss;
			currentAttackedNpcName = boss.getBossName();
			currentAttackTimeoutTicks = boss.getAttackTimeoutTicks();
			ticksSinceLastAttack = 0;
		}
	}

	private String clockKey(Boss boss, String npcName)
	{
		if (boss.getFamily().isPerNpcClock())
		{
			return npcName != null ? npcName : boss.getBossName();
		}
		if (boss.getFamily() != TimingFamily.NONE)
		{
			return boss.getFamily().name();
		}
		return boss.getBossName();
	}

	// ---- ticks ----

	public void onGameTick()
	{
		if (attackCount > 0 || earlyStartPending)
		{
			ticksSinceLastAttack++;
			if (ticksSinceLastAttack == currentAttackTimeoutTicks)
			{
				attackCount = 0;
				earlyStartPending = false;
				if (currentAttackedBoss != null)
				{
					familyClock.clear(clockKey(currentAttackedBoss, currentAttackedNpcName));
				}
			}
		}

		checkTripArea();

		ticksSinceTimeoutCheck++;
		if (ticksSinceTimeoutCheck >= 2)
		{
			ticksSinceTimeoutCheck = 0;
			if (session != null && session.getKillsThisSession() > 0 && !session.isPaused()
				&& config.sessionTimeoutMinutes() != 0)
			{
				checkSessionTimeout();
			}
		}

		checkpointIfChanged();
	}

	/**
	 * Ends the session after the configured minutes of inactivity. A raid is one "kill" every
	 * 25-30 minutes, so counting from the last kill alone timed sessions out mid-way through the
	 * next run. Time spent raiding is activity, not inactivity: while raiding the session can't
	 * time out, and the clock counts from when the player stopped, if that is later than the kill.
	 */
	private void checkSessionTimeout()
	{
		if (isRaidingFor(session.getBoss()))
		{
			lastRaidPresence = Instant.now();
			return;
		}

		Instant since = session.getLastKillAt();
		if (lastRaidPresence != null && lastRaidPresence.isAfter(since))
		{
			since = lastRaidPresence;
		}
		if (Duration.between(since, Instant.now()).toMinutes() >= config.sessionTimeoutMinutes())
		{
			end();
		}
	}

	/**
	 * @return true while the player is taking part in {@code boss}'s raid. For ToB, ToA and the
	 * Fractured Archive, being in a party counts, so regearing between runs with the same team
	 * keeps a session alive; for
	 * CoX, which has no party varbit, only being inside the raid does. Always false for non-raids.
	 */
	private boolean isRaidingFor(Boss boss)
	{
		int varbit;
		switch (boss)
		{
			case CHAMBERS:
			case CM_CHAMBERS:
				varbit = VarbitID.RAIDS_CLIENT_INDUNGEON;
				break;
			case THEATRE_OF_BLOOD_ENTRY:
			case THEATRE_OF_BLOOD:
			case THEATRE_OF_BLOOD_HM:
				varbit = VarbitID.TOB_CLIENT_PARTYSTATUS;
				break;
			case TOA_ENTRY:
			case TOA_NORMAL:
			case TOA_EXPERT:
				varbit = VarbitID.TOA_CLIENT_PARTYSTATUS;
				break;
			case FRACTURED_ARCHIVE:
				varbit = VarbitID.TFA_CLIENT_PARTYSTATUS;
				break;
			default:
				return false;
		}

		int value = client.getVarbitValue(varbit);
		if (value != lastRaidStateValue)
		{
			log.debug("Raid state for {} changed: {} -> {}", boss, lastRaidStateValue, value);
			lastRaidStateValue = value;
		}
		return value != 0;
	}

	// ---- lifecycle ----

	/**
	 * Called when hopping worlds or logging back in: cancels any in-progress attack tracking
	 * without touching the session itself (a world hop mid-fight shouldn't end the session).
	 */
	public void onWorldHopOrLogin()
	{
		attackCount = 0;
		ticksSinceLastAttack = 0;
		earlyStartPending = false;
		familyClock.clearAll();
	}

	// ---- trips ----

	/**
	 * Adds a kill to the open trip, opening one first if the previous trip ended. The trip's start
	 * is backdated by the kill's duration so it begins when this fight did, not when it ended.
	 */
	private void recordTripKill(int durationSeconds)
	{
		if (!session.getBoss().tracksTrips())
		{
			return;
		}

		int region = currentRegionId();
		if (region >= 0 && session.getBoss().endsTripOnLeavingArea())
		{
			areaTracker.learn(session.getBoss(), region);
		}

		Trip trip = session.getOpenTrip();
		if (trip == null)
		{
			trip = new Trip(System.currentTimeMillis() - durationSeconds * 1000L);
			session.getTrips().add(trip);
			log.debug("Trip {} started for {}", session.getTrips().size(), session.getBoss());
		}
		trip.setKills(trip.getKills() + 1);
		trip.setFightSeconds(trip.getFightSeconds() + durationSeconds);
	}

	/**
	 * Called with loot already accepted for the session's boss, so it is credited to the trip that
	 * produced it as well as the session. Loot arriving with no open trip (after a death or bank)
	 * still counts for the session; it just has no trip to belong to.
	 */
	public void onTripLoot(Collection<ItemStack> items)
	{
		Trip trip = session != null ? session.getOpenTrip() : null;
		if (trip == null)
		{
			return;
		}
		for (ItemStack stack : items)
		{
			trip.getLootItemQuantities().merge(stack.getId(), stack.getQuantity(), Integer::sum);
		}
	}

	/**
	 * Ends the open trip, if any. Repeated signals (opening the bank twice) are harmless: with no
	 * open trip there is nothing to end, and the next kill opens a fresh one.
	 */
	public void endTrip(TripEndReason reason)
	{
		if (session != null)
		{
			closeOpenTrip(session, reason);
		}
	}

	private void closeOpenTrip(BossSession target, TripEndReason reason)
	{
		ticksOutsideArea = 0;
		Trip trip = target.getOpenTrip();
		if (trip == null)
		{
			return;
		}
		trip.setEndedAtEpochMilli(System.currentTimeMillis());
		trip.setEndReason(reason);
		log.debug("Trip {} for {} ended ({}): {} kills", target.getTrips().size(), target.getBoss(), reason,
			trip.getKills());
	}

	/**
	 * Ends the open trip once the player has spent {@link #LEAVE_AREA_GRACE_TICKS} consecutive
	 * ticks outside every region the boss has been killed in. Runs regardless of pause: leaving
	 * to restock ends a trip whether or not the session timer is running.
	 */
	private void checkTripArea()
	{
		if (session == null || session.getOpenTrip() == null || !session.getBoss().endsTripOnLeavingArea())
		{
			ticksOutsideArea = 0;
			return;
		}

		int region = currentRegionId();
		if (region < 0 || areaTracker.isInsideOrUnknown(session.getBoss(), region))
		{
			ticksOutsideArea = 0;
			return;
		}

		if (++ticksOutsideArea >= LEAVE_AREA_GRACE_TICKS)
		{
			log.debug("Left {}'s area (now in region {})", session.getBoss(), region);
			closeOpenTrip(session, TripEndReason.LEFT_AREA);
		}
	}

	/**
	 * @return the region the player is standing in, translated out of any instance so instanced
	 * fights report the real region they are a copy of, or -1 if there is no player yet.
	 */
	private int currentRegionId()
	{
		Player player = client.getLocalPlayer();
		LocalPoint location = player != null ? player.getLocalLocation() : null;
		if (location == null)
		{
			return -1;
		}
		return WorldPoint.fromLocalInstance(client, location).getRegionID();
	}

	public void pause()
	{
		if (session != null && !session.isPaused())
		{
			session.setPaused(true);
			session.setPauseStart(Instant.now());
			queueGameMessage("Session Paused");
		}
	}

	public void resume()
	{
		if (session != null && session.isPaused())
		{
			session.setPaused(false);
			int pausedSeconds = (int) Duration.between(session.getPauseStart(), Instant.now()).getSeconds();
			session.setPausedSeconds(session.getPausedSeconds() + pausedSeconds);
			session.setLastKillAt(Instant.now());
			familyClock.clearAll();
			attackCount = 0;
			autoResumed = true;
			queueGameMessage("Session Resumed");
		}
	}

	public void end()
	{
		if (session != null)
		{
			closeOpenTrip(session, TripEndReason.SESSION_ENDED);
			maybeAnnounceOnChange(session);
			persistSession(session);
			persistHistory(session);
			clearCheckpoint();
			lastRaidPresence = null;
			lastCompletedSession = session;
			session = null;
			familyClock.clearAll();
			attackCount = 0;
			currentAttackedBoss = null;
			currentAttackedNpcName = null;
		}
	}

	/**
	 * Equivalent to {@link #end()}, but writes the session directly instead of handing it to
	 * {@code asyncExecutor}. Called only from the plugin's shutDown() when the whole client is
	 * closing: a task queued on the executor can be lost if the process exits before that thread
	 * gets to run it, and shutDown() isn't allowed to block on executor.awaitTermination() to wait
	 * for it. This runs once, inline, off the game tick loop, so blocking briefly here is safe.
	 */
	public void endForClientShutdown()
	{
		if (session != null)
		{
			BossSession endedSession = session;
			closeOpenTrip(endedSession, TripEndReason.SESSION_ENDED);
			long accountHash = client.getAccountHash();
			writeSessionStats(accountHash, endedSession, computeFinalSessionSeconds(endedSession));
			writeHistoryEntry(accountHash, endedSession);
			liveSessionStore.invalidate();
			liveSessionStore.delete(accountHash);
			lastCompletedSession = endedSession;
			session = null;
			familyClock.clearAll();
			attackCount = 0;
			currentAttackedBoss = null;
			currentAttackedNpcName = null;
		}
	}

	/**
	 * Puts a session the client was killed in the middle of (a crash, or the machine restarting)
	 * into History, as it was at its last save, so Resume Session can pick it back up. Called on
	 * every login; it looks once per account, as only a client that's just started can find one.
	 */
	public void recoverUnfinishedSession()
	{
		long accountHash = client.getAccountHash();
		// A session running here is this client's own, and its saved copy is current.
		if (asyncExecutor == null || session != null || accountHash == -1 || accountHash == recoveryCheckedFor)
		{
			return;
		}
		recoveryCheckedFor = accountHash;
		asyncExecutor.execute(() ->
		{
			SessionHistoryEntry entry = liveSessionStore.take(accountHash);
			if (entry == null)
			{
				return;
			}
			Boss boss = Boss.byName(entry.getBossName());
			if (boss == null || entry.getKillsThisSession() == 0 || isNewestInHistory(accountHash, entry))
			{
				return;
			}
			historyStore.save(accountHash, entry);
			// What ending it would have added to the boss's total, and resuming it takes back off.
			BossStats stats = statsStore.load(accountHash, boss);
			stats.setTotalTimeActualSeconds(stats.getTotalTimeActualSeconds() + entry.getSessionDurationSeconds());
			statsStore.save(accountHash, boss, stats);

			log.debug("Recovered a cut-off {} session with {} kills", boss, entry.getKillsThisSession());
			queueGameMessage("Your last " + boss.getBossName() + " session was cut off, so it's been saved to History."
				+ " Resume Session picks it back up.");
			clientThread.invoke(historyManager::reload);
		});
	}

	/**
	 * Whether this session already reached History: it ended, and the client was killed after
	 * saving it but before deleting its running copy.
	 */
	private boolean isNewestInHistory(long accountHash, SessionHistoryEntry entry)
	{
		SessionHistoryEntry newest = historyStore.loadNewest(accountHash);
		return newest != null && newest.getBossName().equals(entry.getBossName())
			&& newest.getKillsThisSession() == entry.getKillsThisSession()
			&& newest.getSessionDurationSeconds() == entry.getSessionDurationSeconds();
	}

	/**
	 * Saves a copy of the running session whenever it has changed (a kill, loot, a trip ending,
	 * notes or splits), so a killed client loses at most what came after. That's a small file
	 * once or twice a kill, written off the client thread.
	 */
	private void checkpointIfChanged()
	{
		if (asyncExecutor == null || session == null || session.getKillsThisSession() == 0)
		{
			return;
		}
		int signature = Objects.hash(System.identityHashCode(session), session.getKillsThisSession(),
			lootTracker.getVersion(), session.getTrips().size(), session.getOpenTrip() == null, session.getNotes(),
			System.identityHashCode(session.getUniqueSplits()), System.identityHashCode(session.getTeammateUniques()),
			session.isPetObtained());
		if (signature == checkpointSignature)
		{
			return;
		}
		checkpointSignature = signature;

		long accountHash = client.getAccountHash();
		long generation = liveSessionStore.generation();
		// Serialised here: the open trip's loot is added to on this thread.
		String json = liveSessionStore.toJson(buildHistoryEntry(session));
		asyncExecutor.execute(() -> liveSessionStore.save(accountHash, json, generation));
	}

	/** The session has ended and gone to History, so its saved copy goes. */
	private void clearCheckpoint()
	{
		liveSessionStore.invalidate();
		if (asyncExecutor == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		asyncExecutor.execute(() -> liveSessionStore.delete(accountHash));
	}

	/**
	 * Picks the last ended session back up, as though it had only been paused: its kills, loot,
	 * trips, splits and notes carry on, and the time since it ended doesn't count. Its History
	 * entry is removed, as ending it again saves the whole session afresh. Does nothing while a
	 * session is running. Callable from any thread.
	 */
	public void resumeLastSession()
	{
		// Logged out, there's no account to read the History of
		if (asyncExecutor == null || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		asyncExecutor.execute(() ->
		{
			// The same executor saves ended sessions, so one ended just now is already on disk.
			SessionHistoryEntry entry = historyStore.loadNewest(accountHash);
			Boss boss = entry != null ? Boss.byName(entry.getBossName()) : null;
			if (boss == null)
			{
				queueGameMessage("There's no ended session to resume");
				return;
			}
			int killCount = statsStore.load(accountHash, boss).getTotalKc();
			clientThread.invoke(() -> restoreSession(accountHash, entry, boss, killCount));
		});
	}

	private void restoreSession(long accountHash, SessionHistoryEntry entry, Boss boss, int killCount)
	{
		if (session != null)
		{
			queueGameMessage("End the current session before resuming the last one");
			return;
		}

		BossSession resumed = new BossSession(boss);
		resumed.setKillsThisSession(entry.getKillsThisSession());
		resumed.setKillCount(killCount);
		// Starts the clock where the session left off: the time since it ended doesn't count
		resumed.setSessionStart(Instant.now());
		resumed.setLastKillAt(Instant.now());
		resumed.setTimerOffsetSeconds(entry.getSessionDurationSeconds());
		resumed.setCumulativeKillTimeSeconds(savedFightSeconds(entry));
		resumed.setFastestKillSeconds(entry.getFastestKillSeconds());
		resumed.setOnSlayerTask(entry.isOnSlayerTask());
		resumed.setPetObtained(entry.isPetObtained());
		resumed.setTeamDeaths(entry.getTeamDeaths());
		resumed.setOwnDeaths(entry.getOwnDeaths());
		resumed.setNotes(entry.getNotes());
		resumed.setUniqueSplits(Collections.unmodifiableMap(new LinkedHashMap<>(entry.getUniqueSplits())));
		resumed.setTeammateUniques(Collections.unmodifiableList(new ArrayList<>(entry.getTeammateUniques())));
		resumed.getTrips().addAll(entry.getTrips());
		session = resumed;

		// Ending it again adds its whole time to the boss's total, so take off what was added
		// the first time. Queued before the loot tracker reloads the totals, so it sees this.
		int savedSeconds = entry.getSessionDurationSeconds();
		asyncExecutor.execute(() ->
		{
			BossStats stats = statsStore.load(accountHash, boss);
			stats.setTotalTimeActualSeconds(Math.max(0, stats.getTotalTimeActualSeconds() - savedSeconds));
			statsStore.save(accountHash, boss, stats);
		});
		lootTracker.resumeSession(boss, entry);
		goalManager.ensureLoaded(boss);
		historyManager.delete(entry);

		recalculateKph();
		log.debug("Resumed {} session with {} kills", boss, entry.getKillsThisSession());
		queueGameMessage("Session Resumed: " + boss.getBossName());
	}

	/**
	 * A saved session's total fight time. Sessions saved before it was recorded fall back to
	 * their trips' fight times, then to their length less idle time, which is exact for
	 * sessions ended in ACTUAL mode.
	 */
	static int savedFightSeconds(SessionHistoryEntry entry)
	{
		if (entry.getFightSeconds() > 0)
		{
			return entry.getFightSeconds();
		}
		int tripFightSeconds = 0;
		for (Trip trip : entry.getTrips())
		{
			tripFightSeconds += trip.getFightSeconds();
		}
		if (tripFightSeconds > 0)
		{
			return tripFightSeconds;
		}
		return Math.max(0, entry.getSessionDurationSeconds() - entry.getIdleSeconds());
	}

	public void announceCurrentInfo()
	{
		BossSession toAnnounce = session != null ? session : lastCompletedSession;
		if (toAnnounce != null)
		{
			announceSessionInfo(toAnnounce);
		}
	}

	// ---- chat announcements ----

	private void maybeAnnounceOnChange(BossSession s)
	{
		if (config.outputOnChange())
		{
			announceSessionInfo(s);
		}
	}

	private void announceSessionInfo(BossSession s)
	{
		queueGameMessage("Session Info");
		queueGameMessage("-------------------------");
		queueGameMessage("KPH: " + TimeFormat.kph(s.getKillsPerHour(), config.kphMethod()));
		queueGameMessage("Kills: " + s.getKillsThisSession());
		queueGameMessage("Avg Kill: " + TimeFormat.minutesSeconds(s.getAverageKillTimeSeconds()));
		queueGameMessage("Idle Time: " + TimeFormat.minutesSeconds(s.getIdleSeconds()));
		int sessionSeconds = s == session ? computeActualElapsedSeconds()
			: s.getLastKillAt() != null ? computeFinalSessionSeconds(s) : 0;
		queueGameMessage("Session Time: " + TimeFormat.minutesSeconds(sessionSeconds));
		queueGameMessage("-------------------------");
	}

	private void maybeAnnounceKillDuration(Boss boss, int durationSeconds)
	{
		if (config.displayKillTimes())
		{
			client.addChatMessage(ChatMessageType.GAMEMESSAGE, "",
				boss.getBossName() + " Fight Duration: <col=ff0000>" + TimeFormat.minutesSeconds(durationSeconds), "");
		}
	}

	private void maybePrintKphInChat()
	{
		if (config.printKphInChat())
		{
			client.addChatMessage(ChatMessageType.GAMEMESSAGE, "",
				"KPH: <col=ff0000>" + TimeFormat.kph(session.getKillsPerHour(), config.kphMethod()) + "</col>", "");
		}
	}

	private void queueGameMessage(String text)
	{
		chatMessageManager.queue(QueuedMessage.builder().type(ChatMessageType.GAMEMESSAGE).runeLiteFormattedMessage(text).build());
	}

	// ---- persistence ----

	private void persistKill(Boss boss, int killCount, int durationSeconds, boolean estimated)
	{
		if (asyncExecutor == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		asyncExecutor.execute(() ->
		{
			BossStats stats = statsStore.load(accountHash, boss);
			stats.setKillsTracked(stats.getKillsTracked() + 1);
			stats.setTotalKc(killCount);
			if (!estimated)
			{
				stats.setFastestKillSeconds(Math.min(stats.getFastestKillSeconds(), durationSeconds));
			}
			stats.setTotalTimeVirtualSeconds(stats.getTotalTimeVirtualSeconds() + durationSeconds);
			statsStore.save(accountHash, boss, stats);
		});
	}

	private void persistSession(BossSession endedSession)
	{
		if (asyncExecutor == null || endedSession == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		long actualSeconds = computeFinalSessionSeconds(endedSession);
		asyncExecutor.execute(() -> writeSessionStats(accountHash, endedSession, actualSeconds));
	}

	private void writeSessionStats(long accountHash, BossSession endedSession, long actualSeconds)
	{
		BossStats stats = statsStore.load(accountHash, endedSession.getBoss());
		stats.setTotalTimeActualSeconds(stats.getTotalTimeActualSeconds() + actualSeconds);
		statsStore.save(accountHash, endedSession.getBoss(), stats);
	}

	/**
	 * Elapsed session time up to the last real kill, excluding any trailing idle time between
	 * that kill and whenever the session actually got ended (which could be minutes or days
	 * later, e.g. with a very high/disabled session timeout) — that dead time shouldn't count
	 * against KPH/idle stats just because the player forgot to end the session. Only used when
	 * finalizing a session for persistence; the live in-progress display still uses
	 * {@link #computeActualElapsedSeconds()} so it keeps counting up in real time while the
	 * session is still open.
	 */
	private int computeFinalSessionSeconds(BossSession endedSession)
	{
		long elapsed = Duration.between(endedSession.getSessionStart(), endedSession.getLastKillAt()).getSeconds();
		return (int) elapsed + endedSession.getTimerOffsetSeconds() - endedSession.getPausedSeconds();
	}

	/**
	 * Records a history-log entry for a just-ended session (via {@link #end()} or a boss switch
	 * in {@link #finalizeKill}). Skips sessions with no kills to avoid empty log noise.
	 */
	private void persistHistory(BossSession endedSession)
	{
		if (asyncExecutor == null || endedSession == null || endedSession.getKillsThisSession() == 0)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		SessionHistoryEntry entry = buildHistoryEntry(endedSession);
		asyncExecutor.execute(() -> historyStore.save(accountHash, entry));
	}

	private void writeHistoryEntry(long accountHash, BossSession endedSession)
	{
		if (endedSession.getKillsThisSession() == 0)
		{
			return;
		}
		historyStore.save(accountHash, buildHistoryEntry(endedSession));
	}

	private SessionHistoryEntry buildHistoryEntry(BossSession endedSession)
	{
		SessionHistoryEntry entry = new SessionHistoryEntry();
		entry.setBossName(endedSession.getBoss().getBossName());
		entry.setEndedAtEpochMilli(System.currentTimeMillis());
		entry.setKillsThisSession(endedSession.getKillsThisSession());
		entry.setSessionDurationSeconds(computeFinalSessionSeconds(endedSession));
		entry.setKillsPerHour(endedSession.getKillsPerHour());
		entry.setAverageKillTimeSeconds(endedSession.getAverageKillTimeSeconds());
		entry.setFastestKillSeconds(endedSession.getFastestKillSeconds());
		entry.setIdleSeconds(endedSession.getIdleSeconds());
		entry.setFightSeconds(endedSession.getCumulativeKillTimeSeconds());
		entry.setOnSlayerTask(endedSession.isOnSlayerTask());
		entry.setPetObtained(endedSession.isPetObtained());
		entry.setTeamDeaths(endedSession.getTeamDeaths());
		entry.setOwnDeaths(endedSession.getOwnDeaths());
		entry.setLootItemQuantities(new LinkedHashMap<>(lootTracker.getSessionLoot()));
		// Every trip is closed by now: each path that ends a session closes the open trip first.
		entry.setTrips(new ArrayList<>(endedSession.getTrips()));
		entry.setMinionLootItemQuantities(new LinkedHashMap<>(lootTracker.getSessionMinionLoot()));
		entry.setMinionKills(lootTracker.getSessionMinionKills());
		entry.setPerfectBonusItemQuantities(new LinkedHashMap<>(lootTracker.getSessionPerfectBonusLoot()));
		entry.setPerfectKills(lootTracker.getSessionPerfectKills());
		entry.setCacheLootItemQuantities(new LinkedHashMap<>(lootTracker.getSessionCacheLoot()));
		entry.setCachesOpened(lootTracker.getSessionCachesOpened());
		entry.setSupplyItemQuantities(new LinkedHashMap<>(lootTracker.getSessionSupplyLoot()));
		entry.setSupplyDrops(lootTracker.getSessionSupplyDrops());
		entry.setItemPricesAtDrop(new LinkedHashMap<>(lootTracker.getSessionDropPrices()));
		entry.setUniqueKillCounts(lootTracker.getSessionUniqueKillCounts());
		entry.setNotes(endedSession.getNotes());
		entry.setUniqueSplits(new LinkedHashMap<>(endedSession.getUniqueSplits()));
		entry.setTeammateUniques(new ArrayList<>(endedSession.getTeammateUniques()));
		return entry;
	}
}
