package com.camjewell.bosstracker;

import com.camjewell.bosstracker.boss.Boss;
import com.camjewell.bosstracker.capture.UnrecognisedActivityCapture;
import com.camjewell.bosstracker.history.SessionHistoryManager;
import com.camjewell.bosstracker.lookup.BossLookupManager;
import com.camjewell.bosstracker.persistence.TripEndReason;
import com.camjewell.bosstracker.loot.LootTracker;
import com.camjewell.bosstracker.session.BossAreaTracker;
import com.camjewell.bosstracker.session.BossSession;
import com.camjewell.bosstracker.session.GoalManager;
import com.camjewell.bosstracker.session.SessionManager;
import com.camjewell.bosstracker.ui.BossGoalOverlay;
import com.camjewell.bosstracker.ui.BossTrackerPanel;
import com.camjewell.bosstracker.ui.SessionInfobox;
import com.camjewell.bosstracker.ui.SessionOverlay;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.TileItem;
import net.runelite.api.events.ActorDeath;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatCommandManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.plugins.slayer.SlayerPlugin;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import net.runelite.http.api.loottracker.LootRecordType;

@Slf4j
@PluginDescriptor(
	name = "Boss Tracker",
	description = "Tracks kills per hour, session stats, boss goals, loot and historical stats across OSRS bosses",
	tags = {"pvm", "boss", "kph", "kills per hour", "bossing", "kill times", "loot", "goals"}
)
@PluginDependency(SlayerPlugin.class)
public class BossTrackerPlugin extends Plugin
{
	private static final int[] FIGHT_CAVE_REGION = {9551};
	private static final int[] INFERNO_REGION = {9043};
	private static final int STARTUP_GRACE_TICKS = 5;

	@Inject
	private Client client;

	@Inject
	private BossTrackerConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private SessionOverlay overlay;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ChatCommandManager chatCommandManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ClientThread clientThread;

	@Inject
	private SessionManager sessionManager;

	@Inject
	private GoalManager goalManager;

	@Inject
	private LootTracker lootTracker;

	@Inject
	private BossAreaTracker areaTracker;

	@Inject
	private SessionHistoryManager historyManager;

	@Inject
	private BossLookupManager lookupManager;

	@Inject
	private BossTrackerPanel panel;

	@Inject
	private BossGoalOverlay goalOverlay;

	@Inject
	private UnrecognisedActivityCapture unrecognisedCapture;

	private ScheduledExecutorService executor;
	private NavigationButton navButton;
	private BufferedImage icon;
	private SessionInfobox infobox;
	private Boss infoboxBoss;
	private int ticksSinceStart;

	@Provides
	BossTrackerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BossTrackerConfig.class);
	}

	@Override
	protected void startUp()
	{
		executor = Executors.newSingleThreadScheduledExecutor();
		sessionManager.setAsyncExecutor(executor);
		goalManager.setAsyncExecutor(executor);
		lootTracker.setAsyncExecutor(executor);
		areaTracker.setAsyncExecutor(executor);
		historyManager.setAsyncExecutor(executor);
		lookupManager.setAsyncExecutor(executor);
		unrecognisedCapture.setAsyncExecutor(executor);

		// On the client thread, like every other change to the session
		chatCommandManager.registerCommand("!Info", this::infoCommand);
		chatCommandManager.registerCommand("!End", this::endCommand);
		chatCommandManager.registerCommand("!Pause", this::pauseCommand);
		chatCommandManager.registerCommand("!Resume", this::resumeCommand);

		icon = ImageUtil.loadImageResource(getClass(), "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Boss Tracker")
			.icon(icon)
			.priority(config.sidePanelPosition())
			.panel(panel)
			.build();
		if (config.showSidePanel())
		{
			clientToolbar.addNavigation(navButton);
		}

		overlayManager.add(overlay);
		overlayManager.add(goalOverlay);
	}

	@Override
	protected void shutDown()
	{
		chatCommandManager.unregisterCommand("!Info");
		chatCommandManager.unregisterCommand("!End");
		chatCommandManager.unregisterCommand("!Pause");
		chatCommandManager.unregisterCommand("!Resume");

		clientToolbar.removeNavigation(navButton);
		infoBoxManager.removeInfoBox(infobox);
		overlayManager.remove(overlay);
		overlayManager.remove(goalOverlay);

		// An in-progress session that was only paused (e.g. logging out) rather than explicitly
		// ended is otherwise lost for good if the client closes before the user hits "End
		// Session". A normal end() only queues the write onto asyncExecutor, which is not
		// enough here: executor.shutdown() doesn't wait for that queued task, and shutDown()
		// isn't allowed to block on awaitTermination() to wait for it either — so the whole
		// process can exit before the write ever runs. endForClientShutdown() writes it
		// synchronously instead, right here, before shutDown() returns.
		sessionManager.endForClientShutdown();
		executor.shutdownNow();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!"boss-tracker".equals(event.getGroup()))
		{
			return;
		}

		switch (event.getKey())
		{
			case "showSidePanel":
				if (config.showSidePanel())
				{
					clientToolbar.addNavigation(navButton);
				}
				else
				{
					clientToolbar.removeNavigation(navButton);
				}
				break;

			case "sidePanelPosition":
				if (config.showSidePanel())
				{
					clientToolbar.removeNavigation(navButton);
					navButton = NavigationButton.builder()
						.tooltip("Boss Tracker")
						.icon(icon)
						.priority(config.sidePanelPosition())
						.panel(panel)
						.build();
					clientToolbar.addNavigation(navButton);
				}
				break;

			case "renderInfobox":
				if (!config.renderInfobox())
				{
					infoBoxManager.removeInfoBox(infobox);
					infoboxBoss = null;
				}
				else
				{
					syncUi();
				}
				break;

			case "dksSelector":
				BossSession session = sessionManager.getSession();
				if (session != null && session.getBoss().getBossName().startsWith("Dagannoth"))
				{
					sessionManager.end();
					syncUi();
				}
				break;
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.HOPPING || event.getGameState() == GameState.LOGGING_IN)
		{
			ticksSinceStart = 0;
			sessionManager.onWorldHopOrLogin();
		}

		if (event.getGameState() == GameState.LOGGED_IN)
		{
			sessionManager.recoverUnfinishedSession();
		}

		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			sessionManager.pause();
			syncUi();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage chatMessage)
	{
		if (client.getLocalPlayer() == null || ticksSinceStart < STARTUP_GRACE_TICKS)
		{
			return;
		}

		if (chatMessage.getType() != ChatMessageType.GAMEMESSAGE
			&& chatMessage.getType() != ChatMessageType.FRIENDSCHATNOTIFICATION
			&& chatMessage.getType() != ChatMessageType.SPAM)
		{
			return;
		}

		int[] mapRegions = client.getTopLevelWorldView().getMapRegions();
		boolean inFightCavesOrInferno = Arrays.equals(mapRegions, FIGHT_CAVE_REGION)
			|| Arrays.equals(mapRegions, INFERNO_REGION);

		sessionManager.onChatMessage(chatMessage.getMessage(), inFightCavesOrInferno);
		unrecognisedCapture.onChatMessage(chatMessage.getMessage());
		syncUi();
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		if (event.getHitsplat().isMine() && event.getActor() instanceof NPC)
		{
			sessionManager.onHitsplatApplied((NPC) event.getActor());
		}
	}

	@Subscribe
	public void onLootReceived(LootReceived event)
	{
		if (event.getType() != LootRecordType.NPC && event.getType() != LootRecordType.EVENT)
		{
			return;
		}

		log.debug("LootReceived name='{}' type={} items={}", event.getName(), event.getType(), event.getItems());

		BossSession session = sessionManager.getSession();
		Boss trackedBoss = session != null ? session.getBoss() : null;
		List<ItemStack> bossLoot = lootTracker.onLootReceived(trackedBoss, event.getName(), event.getItems());
		if (bossLoot != null)
		{
			sessionManager.onTripLoot(bossLoot);
		}
		unrecognisedCapture.onLootReceived(event.getName(), event.getType().name(), event.getItems());
		panel.requestRefresh();
	}

	/** Catches supplies that didn't fit in the backpack, which the loot event leaves out. */
	@Subscribe
	public void onItemSpawned(ItemSpawned event)
	{
		BossSession session = sessionManager.getSession();
		TileItem item = event.getItem();
		if (session == null || item.getOwnership() == TileItem.OWNERSHIP_OTHER
			|| item.getOwnership() == TileItem.OWNERSHIP_GROUP)
		{
			return;
		}
		if (lootTracker.onItemSpawned(session.getBoss(), item.getId(), item.getQuantity()))
		{
			log.debug("Supply on the floor counted: item={} qty={} ownership={}", item.getId(), item.getQuantity(), item.getOwnership());
			panel.requestRefresh();
		}
	}

	@Subscribe
	public void onActorDeath(ActorDeath event)
	{
		if (event.getActor() == client.getLocalPlayer())
		{
			sessionManager.endTrip(TripEndReason.DEATH);
			panel.requestRefresh();
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		unrecognisedCapture.onWidgetLoaded(event.getGroupId());
		if (event.getGroupId() == InterfaceID.BANKMAIN || event.getGroupId() == InterfaceID.BANK_DEPOSITBOX)
		{
			sessionManager.endTrip(TripEndReason.BANKED);
			panel.requestRefresh();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (ticksSinceStart < STARTUP_GRACE_TICKS)
		{
			ticksSinceStart++;
		}

		sessionManager.onGameTick();
		syncUi();
	}

	/**
	 * Whether the player typed a chat command themselves. RuneLite hands the commands everyone's
	 * public, private, friends and clan chat, so without this anyone nearby saying "!end" would
	 * end the player's session.
	 */
	private boolean isOwnCommand(ChatMessage chatMessage)
	{
		if (chatMessage.getType() == ChatMessageType.PRIVATECHATOUT)
		{
			return true;
		}
		Player local = client.getLocalPlayer();
		return local != null && local.getName() != null && chatMessage.getName() != null
			&& Text.sanitize(chatMessage.getName()).equals(Text.sanitize(local.getName()));
	}

	private void infoCommand(ChatMessage chatMessage, String message)
	{
		if (isOwnCommand(chatMessage))
		{
			sessionManager.announceCurrentInfo();
		}
	}

	private void endCommand(ChatMessage chatMessage, String message)
	{
		if (isOwnCommand(chatMessage))
		{
			sessionManager.end();
			syncUi();
		}
	}

	private void pauseCommand(ChatMessage chatMessage, String message)
	{
		if (isOwnCommand(chatMessage))
		{
			sessionManager.pause();
			syncUi();
		}
	}

	/** Resumes a paused session or, with none running, picks the last ended one back up, like the panel's button. */
	private void resumeCommand(ChatMessage chatMessage, String message)
	{
		if (!isOwnCommand(chatMessage))
		{
			return;
		}
		if (sessionManager.getSession() != null)
		{
			sessionManager.resume();
		}
		else
		{
			sessionManager.resumeLastSession();
		}
		syncUi();
	}

	/**
	 * Rebuilds the infobox when the tracked boss changes and schedules a panel refresh. Cheap
	 * enough to call on every tick and every chat message.
	 */
	private void syncUi()
	{
		BossSession session = sessionManager.getSession();
		Boss currentBoss = session != null ? session.getBoss() : null;
		if (currentBoss != infoboxBoss)
		{
			infoboxBoss = currentBoss;
			infoBoxManager.removeInfoBox(infobox);
			if (config.renderInfobox() && currentBoss != null)
			{
				infobox = new SessionInfobox(itemManager.getImage(currentBoss.getIconItemId()), this, config, sessionManager);
				infoBoxManager.addInfoBox(infobox);
			}
		}

		panel.requestRefresh();
	}
}
