package com.camjewell.bosstracker.loot;

import com.camjewell.bosstracker.boss.Boss;
import com.camjewell.bosstracker.persistence.BossLoot;
import com.camjewell.bosstracker.persistence.BossLootStore;
import com.camjewell.bosstracker.persistence.BossStats;
import com.camjewell.bosstracker.persistence.BossStatsStore;
import com.camjewell.bosstracker.persistence.SessionHistoryEntry;
import com.camjewell.bosstracker.session.GoalManager;
import com.camjewell.bosstracker.util.ItemPriceCache;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemStack;

/**
 * Tracks loot for whichever boss the current session is tracking: this session's drops (reset
 * whenever a new session starts) and the all-time totals for that boss (loaded async, mirroring
 * {@link com.camjewell.bosstracker.session.GoalManager}). Boss-name resolution for incoming
 * {@code LootReceived} events is delegated to {@link LootBossMatcher}.
 */
@Slf4j
@Singleton
public class LootTracker
{
	@Inject
	private BossLootStore lootStore;

	@Inject
	private BossStatsStore statsStore;

	@Inject
	private GoalManager goalManager;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ItemPriceCache priceCache;

	/*
	 * Every loot map here is written on the client thread (and the all-time ones on the load
	 * executor too) while the side panel reads them on the Swing thread, so they're concurrent
	 * maps: iterating one mid-update can't throw. Nothing relies on their order; the panel sorts
	 * by value.
	 */
	@Getter
	private final Map<Integer, Integer> sessionLoot = new ConcurrentHashMap<>();

	@Getter
	private final Map<Integer, Integer> lifetimeLoot = new ConcurrentHashMap<>();

	@Getter
	private final Set<Integer> ignoredItemIds = ConcurrentHashMap.newKeySet();

	/** Minion drops for the tracked boss, kept apart from its own; see LootBossMatcher. */
	@Getter
	private final Map<Integer, Integer> sessionMinionLoot = new ConcurrentHashMap<>();

	@Getter
	private final Map<Integer, Integer> lifetimeMinionLoot = new ConcurrentHashMap<>();

	@Getter
	private int sessionMinionKills;

	@Getter
	private int lifetimeMinionKills;

	/** Perfect-kill bonus drops for the tracked boss, kept apart from its normal drops. */
	@Getter
	private final Map<Integer, Integer> sessionPerfectBonusLoot = new ConcurrentHashMap<>();

	@Getter
	private final Map<Integer, Integer> lifetimePerfectBonusLoot = new ConcurrentHashMap<>();

	@Getter
	private int sessionPerfectKills;

	/**
	 * What was inside the tracked boss's containers once opened (see
	 * LootBossMatcher#containerOwners), kept apart from its drops like the perfect-kill bonus.
	 */
	@Getter
	private final Map<Integer, Integer> sessionCacheLoot = new ConcurrentHashMap<>();

	@Getter
	private final Map<Integer, Integer> lifetimeCacheLoot = new ConcurrentHashMap<>();

	@Getter
	private int sessionCachesOpened;

	@Getter
	private int lifetimeCachesOpened;

	/** The tracked boss's supply drops (see SupplyDrops), kept apart from its loot like minion drops. */
	@Getter
	private final Map<Integer, Integer> sessionSupplyLoot = new ConcurrentHashMap<>();

	@Getter
	private final Map<Integer, Integer> lifetimeSupplyLoot = new ConcurrentHashMap<>();

	@Getter
	private int sessionSupplyDrops;

	@Getter
	private int lifetimeSupplyDrops;

	/** Supplies that didn't fit in the backpack, matched up with their loot event. */
	private final FloorSupplies floorSupplies = new FloorSupplies();

	/** The game tick a supply drop was last counted, so its floor spawns don't count another. */
	private int supplyDropTick = -1;

	private Map<Integer, Integer> goalLoot = Collections.emptyMap();
	private int goalLootVersion = -1;

	/** Each item's price when it last dropped this session, saved with the session in History. */
	@Getter
	private final Map<Integer, Long> sessionDropPrices = new ConcurrentHashMap<>();

	private final UniqueKillCounts uniqueKillCounts = new UniqueKillCounts();

	private final SessionKills sessionKills = new SessionKills();

	@Getter
	private int lifetimePerfectKills;

	/**
	 * The boss's all-time tracked-kill count, used as the denominator for all-time GP/kill. Loot
	 * is only recorded while a session is tracking that boss, which is exactly when kills are
	 * timed, so this covers the same kills that produced the loot.
	 */
	@Getter
	private int lifetimeKillsTracked;

	@Getter
	private long lifetimeTimeActualSeconds;

	/** Saved total of timed fight durations for the tracked boss, excluding idle time. */
	private long lifetimeKillTimeSeconds;

	/**
	 * Bumped whenever session/lifetime loot or the ignore list changes, so the panel can skip
	 * rebuilding the loot grid (and re-registering item image listeners) on every tick.
	 */
	@Getter
	private int version;

	private Boss trackedBoss;
	private Executor asyncExecutor;

	/**
	 * Must be called once by the plugin during startUp() with an executor that runs off the
	 * client thread; persistence is a no-op until this is set.
	 */
	public void setAsyncExecutor(Executor executor)
	{
		this.asyncExecutor = executor;
	}

	/**
	 * Called by {@link com.camjewell.bosstracker.session.SessionManager} whenever a new session
	 * starts (including switching bosses), clearing this session's loot and (re)loading the
	 * new boss's all-time totals.
	 */
	public void startNewSession(Boss boss)
	{
		sessionLoot.clear();
		sessionMinionLoot.clear();
		sessionMinionKills = 0;
		sessionPerfectBonusLoot.clear();
		sessionPerfectKills = 0;
		sessionCacheLoot.clear();
		sessionCachesOpened = 0;
		sessionSupplyLoot.clear();
		sessionSupplyDrops = 0;
		sessionDropPrices.clear();
		uniqueKillCounts.clearDrops();
		sessionKills.clear();
		trackedBoss = null;
		ensureLoaded(boss);
	}

	/**
	 * Called on the client thread when an ended session is resumed: puts its loot back as this
	 * session's. The all-time totals already include it, so they're only (re)loaded.
	 */
	public void resumeSession(Boss boss, SessionHistoryEntry entry)
	{
		startNewSession(boss);
		sessionLoot.putAll(entry.getLootItemQuantities());
		sessionMinionLoot.putAll(entry.getMinionLootItemQuantities());
		sessionMinionKills = entry.getMinionKills();
		sessionPerfectBonusLoot.putAll(entry.getPerfectBonusItemQuantities());
		sessionPerfectKills = entry.getPerfectKills();
		sessionCacheLoot.putAll(entry.getCacheLootItemQuantities());
		sessionCachesOpened = entry.getCachesOpened();
		sessionSupplyLoot.putAll(entry.getSupplyItemQuantities());
		sessionSupplyDrops = entry.getSupplyDrops();
		sessionDropPrices.putAll(entry.getItemPricesAtDrop());
		uniqueKillCounts.restoreDrops(boss, entry.getUniqueKillCounts());
		for (Map<Integer, Integer> loot : Arrays.asList(sessionLoot, sessionMinionLoot, sessionPerfectBonusLoot, sessionCacheLoot,
			sessionSupplyLoot))
		{
			for (int itemId : loot.keySet())
			{
				priceCache.warmIfAbsent(itemId);
			}
		}
		version++;
	}

	/**
	 * What the tracked boss's goals count: its all-time drops plus its all-time cache loot, which
	 * drops with the kill even though the loot panel shows it apart. Rebuilt only when the loot
	 * changes, since the goal overlay reads it every frame.
	 */
	public synchronized Map<Integer, Integer> getGoalLoot()
	{
		if (goalLootVersion != version)
		{
			Map<Integer, Integer> combined = new HashMap<>(lifetimeLoot);
			lifetimeCacheLoot.forEach((itemId, quantity) -> combined.merge(itemId, quantity, Integer::sum));
			goalLoot = Collections.unmodifiableMap(combined);
			goalLootVersion = version;
		}
		return goalLoot;
	}

	/** Called for every kill-count message, so uniques can record the kill they dropped on. */
	public void onKillCount(Boss boss, int killCount)
	{
		uniqueKillCounts.onKillCount(boss, killCount, Instant.now());
		sessionKills.onKillCount(boss, killCount);
	}

	/**
	 * This session's boss loot one kill at a time, oldest first, for the panel's By Kill view.
	 * Kills from before the session was resumed aren't listed: History keeps only totals.
	 */
	public List<KillLoot> getSessionKills()
	{
		return sessionKills.list();
	}

	/** Each of this session's uniques' kill counts, saved with the session in History. */
	public Map<Integer, List<Integer>> getSessionUniqueKillCounts()
	{
		return uniqueKillCounts.byItem();
	}

	/**
	 * Kicks off an async load of the persisted loot/stats for {@code boss} if it isn't already
	 * loaded or being loaded. Cheap to call repeatedly; a no-op once {@code boss} is tracked.
	 */
	public void ensureLoaded(Boss boss)
	{
		if (boss == null || boss == trackedBoss)
		{
			return;
		}

		trackedBoss = boss;
		lifetimeLoot.clear();
		lifetimeMinionLoot.clear();
		lifetimeMinionKills = 0;
		lifetimePerfectBonusLoot.clear();
		lifetimePerfectKills = 0;
		lifetimeCacheLoot.clear();
		lifetimeCachesOpened = 0;
		lifetimeSupplyLoot.clear();
		lifetimeSupplyDrops = 0;
		ignoredItemIds.clear();
		lifetimeKillsTracked = 0;
		lifetimeTimeActualSeconds = 0;
		lifetimeKillTimeSeconds = 0;
		version++;

		if (asyncExecutor == null)
		{
			return;
		}

		long accountHash = client.getAccountHash();
		asyncExecutor.execute(() ->
		{
			BossLoot loot = lootStore.load(accountHash, boss);
			BossStats stats = statsStore.load(accountHash, boss);

			if (trackedBoss == boss)
			{
				lifetimeLoot.putAll(loot.getItemQuantities());
				lifetimeMinionLoot.putAll(loot.getMinionItemQuantities());
				lifetimeMinionKills = loot.getMinionKills();
				lifetimePerfectBonusLoot.putAll(loot.getPerfectBonusItemQuantities());
				lifetimePerfectKills = loot.getPerfectKills();
				lifetimeCacheLoot.putAll(loot.getCacheItemQuantities());
				lifetimeCachesOpened = loot.getCachesOpened();
				lifetimeSupplyLoot.putAll(loot.getSupplyItemQuantities());
				lifetimeSupplyDrops = loot.getSupplyDrops();
				ignoredItemIds.addAll(loot.getIgnoredItemIds());
				lifetimeKillsTracked = stats.getKillsTracked();
				lifetimeTimeActualSeconds = stats.getTotalTimeActualSeconds();
				lifetimeKillTimeSeconds = stats.getTotalTimeVirtualSeconds();

				// ItemManager.getItemPrice()/getItemComposition() always call
				// client.getItemDefinition() with no caching of their own, so they can only be
				// called from the client thread. We're on a background executor here, so warm
				// our own ItemPriceCache before bumping version, since that triggers a Swing
				// refresh that reads prices on the EDT.
				clientThread.invoke(() ->
				{
					for (int itemId : loot.getItemQuantities().keySet())
					{
						priceCache.warmIfAbsent(itemId);
					}
					for (int itemId : loot.getMinionItemQuantities().keySet())
					{
						priceCache.warmIfAbsent(itemId);
					}
					for (int itemId : loot.getPerfectBonusItemQuantities().keySet())
					{
						priceCache.warmIfAbsent(itemId);
					}
					for (int itemId : loot.getCacheItemQuantities().keySet())
					{
						priceCache.warmIfAbsent(itemId);
					}
					for (int itemId : loot.getSupplyItemQuantities().keySet())
					{
						priceCache.warmIfAbsent(itemId);
					}
					version++;
				});
			}
		});
	}

	/**
	 * Called by the plugin's {@code LootReceived} handler. {@code sessionBoss} is whichever boss
	 * the active session is tracking (loot for any other boss/event is ignored, matching the
	 * original plugin's behavior of only recording loot while actively tracking that boss).
	 *
	 * @return the boss's own drops as recorded, with any perfect-kill bonus and supplies taken
	 * out, or null if this wasn't {@code sessionBoss}'s loot. Minion drops and opened containers
	 * are recorded too but return null: they are kept apart from the boss's loot and belong to
	 * no trip.
	 */
	public List<ItemStack> onLootReceived(Boss sessionBoss, String lootEventName, Collection<ItemStack> items)
	{
		if (items == null || items.isEmpty())
		{
			return null;
		}
		List<Boss> containerOwners = LootBossMatcher.containerOwners(lootEventName);
		if (!containerOwners.isEmpty())
		{
			recordContainerLoot(sessionBoss, containerOwners, lootEventName, items);
			return null;
		}
		if (sessionBoss == null)
		{
			return null;
		}
		if (LootBossMatcher.matchesMinionLootEvent(sessionBoss, lootEventName))
		{
			recordMinionLoot(sessionBoss, items);
			return null;
		}
		if (!LootBossMatcher.matchesLootEvent(sessionBoss, lootEventName))
		{
			return null;
		}

		ensureLoaded(sessionBoss);

		List<ItemStack> bossItems = new ArrayList<>();
		List<ItemStack> bonusItems = new ArrayList<>();
		List<ItemStack> supplyItems = new ArrayList<>();
		for (ItemStack stack : items)
		{
			// Warm the price cache while we're on the client thread (LootReceived is a game
			// event) so the panel's later EDT-side reads don't need ItemManager at all. The
			// cached name is also what identifies a perfect-kill drop.
			priceCache.warm(stack.getId());

			if (SupplyDrops.isSupply(sessionBoss, stack.getId(), stack.getQuantity()))
			{
				supplyItems.add(stack);
				continue;
			}
			int bonus = PerfectKillLoot.bonusQuantity(sessionBoss, priceCache.getName(stack.getId()), stack.getQuantity());
			if (bonus > 0)
			{
				bonusItems.add(new ItemStack(stack.getId(), bonus));
				bossItems.add(new ItemStack(stack.getId(), stack.getQuantity() - bonus));
			}
			else
			{
				bossItems.add(stack);
			}
		}

		if (SupplyDrops.landsInBackpack(sessionBoss))
		{
			int tick = client.getTickCount();
			for (ItemStack stack : floorSupplies.onLoot(sessionBoss, tick))
			{
				priceCache.warm(stack.getId());
				supplyItems.add(stack);
			}
			if (!supplyItems.isEmpty())
			{
				supplyDropTick = tick;
			}
		}

		for (ItemStack stack : items)
		{
			sessionDropPrices.put(stack.getId(), priceCache.getPrice(stack.getId()));
		}
		for (ItemStack stack : supplyItems)
		{
			sessionDropPrices.put(stack.getId(), priceCache.getPrice(stack.getId()));
		}
		Instant now = Instant.now();
		for (ItemStack stack : bossItems)
		{
			sessionLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			lifetimeLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			if (NotableDrops.isNotable(sessionBoss, stack.getId(), sessionDropPrices.get(stack.getId())))
			{
				uniqueKillCounts.onUnique(sessionBoss, stack.getId(), now);
			}
		}
		sessionKills.onBossLoot(sessionBoss, bossItems, bonusItems, client.getTickCount(), now);
		if (!bonusItems.isEmpty())
		{
			recordPerfectBonus(sessionBoss, bonusItems);
		}
		if (!supplyItems.isEmpty())
		{
			recordSupplies(sessionBoss, supplyItems, true);
		}

		version++;

		goalManager.onLootChanged(sessionBoss, getGoalLoot());
		persistLoot(sessionBoss, bossItems);
		return bossItems;
	}

	/**
	 * Records what was inside an opened container, kept out of the boss's normal loot totals like
	 * the perfect-kill bonus. RuneLite reports it whenever the container is opened, so one opened
	 * at the bank after its session still counts toward its boss's all-time cache loot, even while
	 * another boss is being tracked. A container more than one boss drops (the Cache of runes, from
	 * either Tombs of Amascut difficulty) goes to whichever of them was tracked last, or to the
	 * first listed (Normal) if neither has been tracked since the client started.
	 */
	private void recordContainerLoot(Boss sessionBoss, List<Boss> owners, String lootEventName, Collection<ItemStack> items)
	{
		boolean inSession = owners.contains(sessionBoss);
		Boss boss = inSession ? sessionBoss : owners.contains(trackedBoss) ? trackedBoss : owners.get(0);
		log.debug("{} opened for {} ({}): {}", lootEventName, boss, inSession ? "this session" : "all-time only", items);

		if (inSession)
		{
			ensureLoaded(boss);
		}
		for (ItemStack stack : items)
		{
			priceCache.warm(stack.getId());
			if (inSession)
			{
				sessionDropPrices.put(stack.getId(), priceCache.getPrice(stack.getId()));
				sessionCacheLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
			if (boss == trackedBoss)
			{
				lifetimeCacheLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
		}
		if (inSession)
		{
			sessionCachesOpened++;
		}
		if (boss == trackedBoss)
		{
			lifetimeCachesOpened++;
			version++;
			goalManager.onLootChanged(boss, getGoalLoot());
		}

		if (asyncExecutor == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		List<ItemStack> snapshot = new ArrayList<>(items);
		asyncExecutor.execute(() ->
		{
			BossLoot loot = lootStore.load(accountHash, boss);
			for (ItemStack stack : snapshot)
			{
				loot.getCacheItemQuantities().merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
			loot.setCachesOpened(loot.getCachesOpened() + 1);
			lootStore.save(accountHash, boss, loot);
		});
	}

	/**
	 * Records the extra loot from a perfect kill, kept out of the boss's normal loot totals in
	 * the same way as minion drops.
	 */
	private void recordPerfectBonus(Boss boss, List<ItemStack> bonusItems)
	{
		log.debug("Perfect kill of {}: bonus {}", boss, bonusItems);
		for (ItemStack stack : bonusItems)
		{
			sessionPerfectBonusLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			lifetimePerfectBonusLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
		}
		sessionPerfectKills++;
		lifetimePerfectKills++;

		if (asyncExecutor == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		asyncExecutor.execute(() ->
		{
			BossLoot loot = lootStore.load(accountHash, boss);
			for (ItemStack stack : bonusItems)
			{
				loot.getPerfectBonusItemQuantities().merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
			loot.setPerfectKills(loot.getPerfectKills() + 1);
			lootStore.save(accountHash, boss, loot);
		});
	}

	/**
	 * Called on the client thread for each item spawned on the ground. Counts it as one of
	 * {@code sessionBoss}'s supplies if it's one that didn't fit in the backpack (see
	 * {@link SupplyDrops#landsInBackpack}).
	 *
	 * @return whether it was counted
	 */
	public boolean onItemSpawned(Boss sessionBoss, int itemId, int quantity)
	{
		if (!SupplyDrops.landsInBackpack(sessionBoss) || !SupplyDrops.isSupply(sessionBoss, itemId, quantity))
		{
			return false;
		}
		int tick = client.getTickCount();
		ItemStack stack = floorSupplies.onSpawn(sessionBoss, tick, new ItemStack(itemId, quantity));
		if (stack == null)
		{
			// Held until this tick's loot event, if one comes.
			return false;
		}
		priceCache.warm(itemId);
		sessionDropPrices.put(itemId, priceCache.getPrice(itemId));
		boolean newDrop = supplyDropTick != tick;
		supplyDropTick = tick;
		recordSupplies(sessionBoss, Collections.singletonList(stack), newDrop);
		version++;
		return true;
	}

	/**
	 * Records a kill's supply drop, kept out of the boss's loot totals and goals like minion drops.
	 *
	 * @param newDrop false for supplies that landed on the floor after the rest of their drop was
	 * counted, so the drop isn't counted twice
	 */
	private void recordSupplies(Boss boss, List<ItemStack> supplyItems, boolean newDrop)
	{
		log.debug("Supplies from {}: {}{}", boss, supplyItems, newDrop ? "" : " (on the floor)");
		for (ItemStack stack : supplyItems)
		{
			sessionSupplyLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			lifetimeSupplyLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
		}
		if (newDrop)
		{
			sessionSupplyDrops++;
			lifetimeSupplyDrops++;
		}

		if (asyncExecutor == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		asyncExecutor.execute(() ->
		{
			BossLoot loot = lootStore.load(accountHash, boss);
			for (ItemStack stack : supplyItems)
			{
				loot.getSupplyItemQuantities().merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
			if (newDrop)
			{
				loot.setSupplyDrops(loot.getSupplyDrops() + 1);
			}
			lootStore.save(accountHash, boss, loot);
		});
	}

	/**
	 * Records a pet as one of the boss's drops. RuneLite never reports pets as loot (they follow
	 * the player or go straight to the backpack), so the pet message triggers this instead.
	 */
	public void recordPetDrop(Boss boss)
	{
		int petItemId = boss.getPetItemId();
		if (petItemId <= 0)
		{
			return;
		}
		ensureLoaded(boss);
		priceCache.warm(petItemId);
		sessionDropPrices.put(petItemId, priceCache.getPrice(petItemId));
		sessionLoot.merge(petItemId, 1, Integer::sum);
		lifetimeLoot.merge(petItemId, 1, Integer::sum);
		uniqueKillCounts.onUnique(boss, petItemId, Instant.now());
		sessionKills.onPet(petItemId, client.getTickCount());
		version++;
		goalManager.onLootChanged(boss, getGoalLoot());
		persistLoot(boss, Collections.singletonList(new ItemStack(petItemId, 1)));
	}

	/**
	 * @return the average saved fight duration for {@code boss}, or -1 if its stats aren't loaded
	 * (it isn't the boss being tracked, or the async load hasn't landed) or it has no timed kills.
	 */
	public int historicalAverageKillSeconds(Boss boss)
	{
		if (boss != trackedBoss || lifetimeKillsTracked <= 0 || lifetimeKillTimeSeconds <= 0)
		{
			return -1;
		}
		return (int) (lifetimeKillTimeSeconds / lifetimeKillsTracked);
	}

	public void toggleIgnored(int itemId)
	{
		if (trackedBoss == null)
		{
			return;
		}

		if (!ignoredItemIds.remove(itemId))
		{
			ignoredItemIds.add(itemId);
		}
		version++;

		persistIgnoreList(trackedBoss, new HashSet<>(ignoredItemIds));
	}

	/**
	 * Records a minion drop: never a boss kill, and kept out of the boss's loot totals and goal.
	 */
	private void recordMinionLoot(Boss boss, Collection<ItemStack> items)
	{
		ensureLoaded(boss);
		for (ItemStack stack : items)
		{
			sessionMinionLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			lifetimeMinionLoot.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			priceCache.warm(stack.getId());
			sessionDropPrices.put(stack.getId(), priceCache.getPrice(stack.getId()));
		}
		sessionMinionKills++;
		lifetimeMinionKills++;
		version++;

		if (asyncExecutor == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		List<ItemStack> snapshot = new ArrayList<>(items);
		asyncExecutor.execute(() ->
		{
			BossLoot loot = lootStore.load(accountHash, boss);
			for (ItemStack stack : snapshot)
			{
				loot.getMinionItemQuantities().merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
			loot.setMinionKills(loot.getMinionKills() + 1);
			lootStore.save(accountHash, boss, loot);
		});
	}

	private void persistLoot(Boss boss, Collection<ItemStack> items)
	{
		if (asyncExecutor == null)
		{
			return;
		}

		long accountHash = client.getAccountHash();
		List<ItemStack> snapshot = new ArrayList<>(items);

		asyncExecutor.execute(() ->
		{
			BossLoot loot = lootStore.load(accountHash, boss);
			for (ItemStack stack : snapshot)
			{
				loot.getItemQuantities().merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
			lootStore.save(accountHash, boss, loot);
		});
	}

	private void persistIgnoreList(Boss boss, Set<Integer> ignored)
	{
		if (asyncExecutor == null)
		{
			return;
		}

		long accountHash = client.getAccountHash();

		asyncExecutor.execute(() ->
		{
			BossLoot loot = lootStore.load(accountHash, boss);
			loot.setIgnoredItemIds(ignored);
			lootStore.save(accountHash, boss, loot);
		});
	}
}
