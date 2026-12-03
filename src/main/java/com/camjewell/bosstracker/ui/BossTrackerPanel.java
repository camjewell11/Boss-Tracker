package com.camjewell.bosstracker.ui;

import com.camjewell.bosstracker.BossTrackerConfig;
import com.camjewell.bosstracker.boss.Boss;
import com.camjewell.bosstracker.history.DateQuery;
import com.camjewell.bosstracker.history.DryStreak;
import com.camjewell.bosstracker.history.EarnedValues;
import com.camjewell.bosstracker.history.ItemDropSearch;
import com.camjewell.bosstracker.history.LootSummary;
import com.camjewell.bosstracker.history.SessionHistoryManager;
import com.camjewell.bosstracker.lookup.BossLookupManager;
import com.camjewell.bosstracker.loot.DropTables;
import com.camjewell.bosstracker.loot.LootBossMatcher;
import com.camjewell.bosstracker.loot.NotableDrops;
import com.camjewell.bosstracker.loot.PerfectKillLoot;
import com.camjewell.bosstracker.loot.SupplyDrops;
import com.camjewell.bosstracker.loot.LootTracker;
import com.camjewell.bosstracker.loot.UniqueSplits;
import com.camjewell.bosstracker.persistence.BossLoot;
import com.camjewell.bosstracker.persistence.BossStats;
import com.camjewell.bosstracker.persistence.ItemGoal;
import com.camjewell.bosstracker.persistence.SessionHistoryEntry;
import com.camjewell.bosstracker.persistence.TeammateUnique;
import com.camjewell.bosstracker.persistence.Trip;
import com.camjewell.bosstracker.persistence.TripEndReason;
import com.camjewell.bosstracker.session.BossGoal;
import com.camjewell.bosstracker.session.BossSession;
import com.camjewell.bosstracker.session.CalcMode;
import com.camjewell.bosstracker.session.GoalManager;
import com.camjewell.bosstracker.util.GpValue;
import com.camjewell.bosstracker.util.GpFormat;
import com.camjewell.bosstracker.util.ItemIcons;
import com.camjewell.bosstracker.util.ItemPriceCache;
import com.camjewell.bosstracker.session.SessionManager;
import com.camjewell.bosstracker.util.TimeFormat;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.text.ParseException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntToLongFunction;
import java.util.function.ToDoubleBiFunction;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.AbstractButton;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButton;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.MatteBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicScrollBarUI;
import net.runelite.api.Skill;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.ui.components.PluginErrorPanel;
import net.runelite.client.ui.components.ProgressBar;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.SwingUtil;
import net.runelite.http.api.item.ItemPrice;

/**
 * The side panel: a Session tab (title header, live session stats, pause/resume, the
 * ACTUAL/VIRTUAL calc-mode toggle, boss goals, loot grid, end-session) and a History tab
 * (collapsible, deletable log of past sessions). Boss-name lookup for bosses outside the active
 * session is added in a later phase.
 */
public class BossTrackerPanel extends PluginPanel
{
	private static final String HTML_LABEL_TEMPLATE = "<html><body style='color:%s'>%s<span style='color:white'>%s</span></body></html>";
	private static final String HTML_LABEL_STACKED_TEMPLATE =
		"<html><body style='color:%s; text-align:%s'>%s<br><span style='color:white'>%s</span></body></html>";
	private static final Color ACTIVE_COLOR = new Color(71, 226, 12);
	private static final Color PAUSED_COLOR = new Color(227, 160, 27);
	private static final Color ENDED_COLOR = new Color(187, 187, 187);

	private static final int LOOT_GRID_COLUMNS = 5;
	private static final DateTimeFormatter HISTORY_DATE_FORMAT = DateTimeFormatter.ofPattern("MMM d, HH:mm")
		.withZone(ZoneId.systemDefault());
	private static final DateTimeFormatter HISTORY_DAY_FORMAT = DateTimeFormatter.ofPattern("EEE, MMM d")
		.withZone(ZoneId.systemDefault());
	private static final String ALL_BOSSES = "All bosses";
	private static final String ALL_RAIDS = "All raids";
	private static final String SORT_NEWEST = "Newest first";
	private static final String SORT_VALUE = "Highest value";
	private static final String UNIQUES_ALL = "All sessions";
	private static final String UNIQUES_MINE = "My uniques";
	private static final String UNIQUES_ANY = "Any uniques";
	private static final ImageIcon SEARCH_ICON = new ImageIcon(ImageUtil.loadImageResource(IconTextField.class, "search.png"));

	private final SessionManager sessionManager;
	private final GoalManager goalManager;
	private final LootTracker lootTracker;
	private final SessionHistoryManager historyManager;
	private final BossLookupManager lookupManager;
	private final BossTrackerConfig config;
	private final ItemManager itemManager;
	private final ItemPriceCache priceCache;
	private final DropTables dropTables;
	private final BufferedImage slayerIcon;

	private final JLabel bossIconLabel = new JLabel();
	private final JLabel bossNameLabel = new JLabel("No Session");
	private final JLabel sessionSlayerIconLabel = new JLabel();
	private final JLabel kphLabel = new JLabel(htmlLabel("KPH: ", "N/A"));
	private final JLabel killsLabel = new JLabel(htmlLabel("Kills: ", "N/A"));
	private final JLabel avgKillLabel = new JLabel(htmlLabel("Average Kill: ", "N/A"));
	private final JLabel fastestKillLabel = new JLabel(htmlLabel("Fastest Kill: ", "N/A"));
	private final JLabel idleTimeLabel = new JLabel(htmlLabel("Idle Time: ", "N/A"));
	private final JLabel teamDeathsLabel = new JLabel(htmlLabel("Team Deaths: ", "N/A"));
	private final JPanel sessionInfoSection = new JPanel();
	private final JLabel sessionTimeLabel = new JLabel(htmlLabel("Session Time: ", "N/A"));
	private final JLabel tripLabel = new JLabel(htmlLabel("Trip: ", "N/A"));
	private final JLabel killsPerTripLabel = new JLabel(htmlLabel("Kills/Trip: ", "N/A"));

	private final JButton pauseResumeButton = new JButton("Pause");
	private final JButton calcModeButton = new JButton("Actual");
	private final JButton endSessionButton = new JButton("End Session");
	private final JButton sessionNotesButton = new JButton("Notes");

	private final JPanel goalsPanel = new JPanel(new BorderLayout());
	private final JLabel goalIconLabel = new JLabel();
	private final JLabel goalKphLabel = new JLabel(htmlLabel("KPH: ", "N/A"));
	private final JLabel goalTtgLabel = new JLabel(htmlLabel("TTG: ", "N/A"));
	private final JLabel goalKillsDoneLabel = new JLabel(htmlLabel("Kills Done: ", "N/A"));
	private final JLabel goalKillsLeftLabel = new JLabel(htmlLabel("Kills Left: ", "N/A"));
	private final ProgressBar goalProgressBar = new ProgressBar();
	private final JLabel goalLootLabel = new JLabel(htmlLabel("Loot Goal: ", "N/A"));
	/** One label per item goal, below the loot goal. */
	private final JPanel goalItemsPanel = new JPanel(new GridLayout(0, 1));
	private final SpinnerNumberModel goalStartKcModel = new SpinnerNumberModel(0, 0, 10_000_000, 1);
	private final SpinnerNumberModel goalEndKcModel = new SpinnerNumberModel(0, 0, 10_000_000, 5);

	private final JToggleButton lootCollapseButton = createDarkToggleButton("Loot ▾");
	private final JToggleButton showIgnoredLootButton = createDarkToggleButton("Show Ignored");
	private final JLabel lootGpPerKillLabel = new JLabel(htmlLabelStacked("GP/Kill", "N/A"));
	private final JLabel lootGpPerHourLabel = new JLabel(htmlLabelStacked("GP/Hr", "N/A"));
	private final JLabel lootTotalGpLabel = new JLabel(htmlLabelStacked("Total GP", "N/A", "right"));
	/** Raids only: the same three values once uniques are split with the group. */
	private final JPanel lootSplitRow = new JPanel(new GridLayout(1, 3));
	private final JLabel lootSplitGpPerHourLabel = new JLabel();
	private final JLabel lootSplitGpPerKillLabel = new JLabel();
	private final JLabel lootAfterSplitsLabel = new JLabel();
	/** Raids only: the running session's teammate uniques, rebuilt when that list changes. */
	private final JPanel liveTeammateHolder = new JPanel(new BorderLayout());
	private BossSession lastRenderedTeammateSession;
	private List<TeammateUnique> lastRenderedTeammateUniques;
	private final JPanel lootGridPanel = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));
	private final ExtraLootSection minionSection = new ExtraLootSection();
	private final ExtraLootSection perfectBonusSection = new ExtraLootSection();
	private final ExtraLootSection cacheSection = new ExtraLootSection();
	private final ExtraLootSection supplySection = new ExtraLootSection();
	private int lastRenderedLootVersion = -1;
	private boolean lastRenderedLootAllTime;
	private boolean lastRenderedLootShowIgnored;
	private Boss lastRenderedLootBoss;

	private final JToggleButton sessionTabButton = createDarkToggleButton("Session");
	private final JToggleButton historyTabButton = createDarkToggleButton("History");
	private final JToggleButton searchToggleButton = new JToggleButton(SEARCH_ICON);
	private final CardLayout viewCardLayout = new CardLayout();

	/**
	 * Plain CardLayout reports its preferred size as the max across every card (including
	 * hidden ones), so an expanded History entry would leave the panel stretched out with a
	 * trailing gap after switching back to the compact Session card. Overridden here to size
	 * to only the currently-visible card.
	 */
	private final JPanel viewContainer = new JPanel(viewCardLayout)
	{
		@Override
		public Dimension getPreferredSize()
		{
			for (Component c : getComponents())
			{
				if (c.isVisible())
				{
					return c.getPreferredSize();
				}
			}
			return super.getPreferredSize();
		}

		@Override
		public Dimension getMaximumSize()
		{
			return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
		}
	};
	private final JPanel sessionViewPanel = new JPanel();
	private final JPanel historyViewPanel = new JPanel();
	private final JPanel historyEntriesPanel = new JPanel();
	private final JButton historyCollapseAllButton = new JButton("Collapse All");
	private final JComboBox<String> historyBossFilter = new JComboBox<>(new String[]{ALL_BOSSES});
	private final JComboBox<String> historySortOrder = new JComboBox<>(new String[]{SORT_NEWEST, SORT_VALUE});
	private final JComboBox<String> historyUniquesFilter = new JComboBox<>(new String[]{UNIQUES_ALL, UNIQUES_MINE, UNIQUES_ANY});
	private final JPanel historyLegendPanel = new JPanel(new GridLayout(1, 0, 2, 0));
	/** Set while the boss filter's choices are rebuilt, so that doesn't count as the user picking one. */
	private boolean updatingHistoryFilters;
	private int lastRenderedHistoryFilter;
	/**
	 * Sessions listed before a "Show more" button. Every row is several Swing components, so years
	 * of sessions listed at once would make opening History or changing a filter stutter.
	 */
	private static final int HISTORY_PAGE_SIZE = 200;
	private int historyRowLimit = HISTORY_PAGE_SIZE;
	private int searchRowLimit = HISTORY_PAGE_SIZE;
	private final JPanel searchViewPanel = new JPanel();
	private int lastRenderedHistoryVersion = -1;
	private int lastRenderedHistoryHighlight;
	private int lastRenderedLookupVersion = -1;
	/** Whether a boss search shows its minion, perfect-kill, cache and supply loot in the main grid. */
	private boolean lookupLootGrouped;
	private int lastRenderedSearchHistoryVersion = -1;
	private String lastRenderedSearchQuery;

	/** The last query run from the search bar; matched against bosses and saved sessions' items. */
	private String searchQuery = "";

	/**
	 * Which History entries are expanded, keyed by {@link SessionHistoryEntry#getEndedAtEpochMilli()}.
	 * refreshHistoryPanel() rebuilds every entry's JToggleButton/detail panel from scratch each
	 * time it reloads, so without this the expand state would reset whenever the user switches
	 * away to another tab and back.
	 */
	private final Set<Long> expandedHistoryEntryIds = new HashSet<>();
	/** Which loot summaries are open: History's and the date search's, by their keys below. */
	private final Set<String> expandedLootSummaries = new HashSet<>();
	private static final String HISTORY_LOOT_SUMMARY = "history";
	private static final String SEARCH_LOOT_SUMMARY = "search";

	private final JTextField searchField = new JTextField();
	private final JLabel searchResultLabel = new JLabel();
	private final JPanel searchResultPanel = new JPanel();

	@Inject
	public BossTrackerPanel(SessionManager sessionManager, GoalManager goalManager, LootTracker lootTracker,
		SessionHistoryManager historyManager, BossLookupManager lookupManager, BossTrackerConfig config,
		ItemManager itemManager, ItemPriceCache priceCache, SkillIconManager skillIconManager, DropTables dropTables)
	{
		this.sessionManager = sessionManager;
		this.goalManager = goalManager;
		this.lootTracker = lootTracker;
		this.historyManager = historyManager;
		this.lookupManager = lookupManager;
		this.config = config;
		this.itemManager = itemManager;
		this.priceCache = priceCache;
		this.dropTables = dropTables;
		this.slayerIcon = skillIconManager.getSkillImage(Skill.SLAYER, true);

		setLayout(new BorderLayout());
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		if (getScrollPane() != null)
		{
			getScrollPane().setBorder(new EmptyBorder(0, 0, 0, 0));
			customizeScrollBar();
		}

		sessionViewPanel.setLayout(new BoxLayout(sessionViewPanel, BoxLayout.Y_AXIS));
		sessionViewPanel.setOpaque(false);
		sessionViewPanel.add(buildBossInfoPanel());
		sessionViewPanel.add(Box.createRigidArea(new Dimension(0, 14)));
		sessionViewPanel.add(buildBossGoalsPanel());
		sessionViewPanel.add(Box.createRigidArea(new Dimension(0, 14)));
		sessionViewPanel.add(buildLootPanel());
		sessionViewPanel.add(buildPauseAndResumeButtons());
		sessionViewPanel.add(buildSessionEndButton());

		historyViewPanel.setLayout(new BoxLayout(historyViewPanel, BoxLayout.Y_AXIS));
		historyViewPanel.setOpaque(false);
		historyViewPanel.add(buildHistoryHeaderRow());
		historyEntriesPanel.setLayout(new BoxLayout(historyEntriesPanel, BoxLayout.Y_AXIS));
		historyEntriesPanel.setOpaque(false);
		historyViewPanel.add(historyEntriesPanel);

		searchViewPanel.setLayout(new BoxLayout(searchViewPanel, BoxLayout.Y_AXIS));
		searchViewPanel.setOpaque(false);
		searchViewPanel.add(buildSearchBar());
		searchViewPanel.add(searchResultLabel);
		searchResultPanel.setLayout(new BoxLayout(searchResultPanel, BoxLayout.Y_AXIS));
		searchResultPanel.setOpaque(false);
		searchViewPanel.add(searchResultPanel);

		viewContainer.setOpaque(false);
		viewContainer.add(sessionViewPanel, "session");
		viewContainer.add(historyViewPanel, "history");
		viewContainer.add(searchViewPanel, "search");

		JPanel sidePanel = new JPanel();
		sidePanel.setOpaque(false);
		sidePanel.setLayout(new BoxLayout(sidePanel, BoxLayout.Y_AXIS));
		sidePanel.add(buildTitlePanel());
		sidePanel.add(Box.createRigidArea(new Dimension(0, 5)));
		sidePanel.add(buildViewTabButtons());
		sidePanel.add(viewContainer);

		add(sidePanel, BorderLayout.NORTH);

		refresh();
	}

	/**
	 * The default scrollbar RuneLite's {@code PluginPanel} produces renders with the plain Basic
	 * L&amp;F skin (visible arrow buttons, boxy thumb) rather than the client's own thin dark
	 * style, so it's built here manually to match the rest of the client.
	 */
	private void customizeScrollBar()
	{
		getScrollPane().setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
		styleScrollBar(getScrollPane().getVerticalScrollBar());
	}

	/** The panel's slim grey-on-dark scrollbar, also used by the History dropdowns' lists. */
	private static void styleScrollBar(JScrollBar verticalScrollBar)
	{
		verticalScrollBar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		verticalScrollBar.setPreferredSize(new Dimension(8, 0));
		verticalScrollBar.setUnitIncrement(16);
		verticalScrollBar.setUI(new BasicScrollBarUI()
		{
			@Override
			protected void configureScrollBarColors()
			{
				this.thumbColor = ColorScheme.MEDIUM_GRAY_COLOR;
				this.trackColor = ColorScheme.DARKER_GRAY_COLOR;
			}

			@Override
			protected JButton createDecreaseButton(int orientation)
			{
				return createZeroButton();
			}

			@Override
			protected JButton createIncreaseButton(int orientation)
			{
				return createZeroButton();
			}

			private JButton createZeroButton()
			{
				JButton button = new JButton();
				button.setPreferredSize(new Dimension(0, 0));
				button.setMinimumSize(new Dimension(0, 0));
				button.setMaximumSize(new Dimension(0, 0));
				return button;
			}
		});
	}

	private JPanel buildViewTabButtons()
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		row.setBorder(new EmptyBorder(0, 0, 4, 0));

		JPanel tabRow = new JPanel(new GridLayout(1, 2, 2, 0));
		tabRow.setOpaque(false);

		ButtonGroup group = new ButtonGroup();
		group.add(sessionTabButton);
		group.add(historyTabButton);
		sessionTabButton.setSelected(true);
		styleButton(sessionTabButton);
		styleButton(historyTabButton);

		sessionTabButton.addActionListener(e ->
		{
			searchToggleButton.setSelected(false);
			viewCardLayout.show(viewContainer, "session");
		});
		historyTabButton.addActionListener(e ->
		{
			searchToggleButton.setSelected(false);
			viewCardLayout.show(viewContainer, "history");
			historyManager.reload();
		});

		tabRow.add(sessionTabButton);
		tabRow.add(historyTabButton);

		SwingUtil.removeButtonDecorations(searchToggleButton);
		searchToggleButton.setOpaque(false);
		searchToggleButton.setContentAreaFilled(false);
		searchToggleButton.setPreferredSize(new Dimension(24, 24));
		searchToggleButton.setToolTipText("Look up a boss's all-time stats, or find sessions by item or date");
		searchToggleButton.addActionListener(e ->
		{
			viewCardLayout.show(viewContainer, searchToggleButton.isSelected() ? "search"
				: (sessionTabButton.isSelected() ? "session" : "history"));
			if (searchToggleButton.isSelected())
			{
				// Item search reads saved sessions, which otherwise only load with the History tab.
				historyManager.reload();
			}
		});

		row.add(tabRow, BorderLayout.CENTER);
		row.add(searchToggleButton, BorderLayout.EAST);
		return row;
	}

	private JPanel buildSearchBar()
	{
		JPanel container = new JPanel(new BorderLayout(4, 0))
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		container.setOpaque(false);
		container.setBorder(new EmptyBorder(0, 0, 8, 0));

		searchField.setToolTipText("A boss (\"cox\"), an item to find the sessions that dropped it, or a date (\"Oct 17\", \"October\", \"2026\")");
		searchField.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		searchField.setForeground(Color.WHITE);
		searchField.setCaretColor(Color.WHITE);
		searchField.setBorder(new CompoundBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)), new EmptyBorder(3, 5, 3, 5)));
		JButton searchButton = new JButton("Search");
		styleButton(searchButton);

		Runnable runSearch = this::performSearch;
		searchButton.addActionListener(e -> runSearch.run());
		searchField.addActionListener(e -> runSearch.run());

		JButton clearButton = new JButton("✕");
		clearButton.setToolTipText("Clear the search and return to History");
		styleButton(clearButton, ColorScheme.PROGRESS_ERROR_COLOR);
		// No padding: at this width the default margins squeeze the ✕ into an ellipsis.
		clearButton.setMargin(new Insets(0, 0, 0, 0));
		clearButton.setPreferredSize(new Dimension(28, searchButton.getPreferredSize().height));
		clearButton.addActionListener(e -> clearSearch());

		JPanel buttons = new JPanel(new BorderLayout(4, 0));
		buttons.setOpaque(false);
		buttons.add(searchButton, BorderLayout.CENTER);
		buttons.add(clearButton, BorderLayout.EAST);

		container.add(searchField, BorderLayout.CENTER);
		container.add(buttons, BorderLayout.EAST);
		return container;
	}

	/** Empties the search and its results, then shows History as its tab button would. */
	private void clearSearch()
	{
		searchField.setText("");
		searchQuery = "";
		lookupManager.clear();
		refreshSearchPanel();
		historyTabButton.doClick();
	}

	private void performSearch()
	{
		String query = searchField.getText().trim();
		if (query.isEmpty())
		{
			return;
		}

		Boss match = Boss.byNameOrAlias(query);
		if (match == null)
		{
			String lowerQuery = query.toLowerCase();
			for (Boss candidate : Boss.values())
			{
				if (candidate.getBossName().toLowerCase().contains(lowerQuery))
				{
					match = candidate;
					break;
				}
			}
		}

		if (match == null)
		{
			lookupManager.clear();
		}
		else
		{
			lookupManager.lookup(match);
		}
		searchQuery = query;
		// Pick up any session saved since the History list last loaded.
		historyManager.reload();
		refreshSearchPanel();
	}

	private JPanel buildTitlePanel()
	{
		JPanel titlePanel = new JPanel(new BorderLayout());
		titlePanel.setOpaque(false);
		titlePanel.setBorder(new CompoundBorder(new EmptyBorder(5, 0, 0, 0), new MatteBorder(0, 0, 1, 0, new Color(37, 125, 141))));

		PluginErrorPanel errorPanel = new PluginErrorPanel();
		errorPanel.setBorder(new EmptyBorder(2, 0, 3, 0));
		errorPanel.setContent("Boss Tracker", "Tracks kills per hour and session stats");
		titlePanel.add(errorPanel, BorderLayout.CENTER);
		return titlePanel;
	}

	private JPanel buildBossInfoPanel()
	{
		JPanel bossInfoPanel = new JPanel(new BorderLayout());
		bossInfoPanel.setOpaque(false);
		bossInfoPanel.setBorder(new EmptyBorder(0, 0, 4, 0));

		// One row per label. A grid lays out hidden components too, so Team Deaths is added only
		// while it's shown (see showTeamDeaths) rather than hidden.
		sessionInfoSection.setLayout(new GridLayout(0, 1, 0, 10));
		sessionInfoSection.setBorder(new EmptyBorder(10, 5, 3, 0));
		sessionInfoSection.setOpaque(false);

		bossNameLabel.setFont(FontManager.getRunescapeBoldFont());

		sessionSlayerIconLabel.setIcon(new ImageIcon(slayerIcon));
		sessionSlayerIconLabel.setToolTipText("Kills this session counted toward a Slayer task");
		sessionSlayerIconLabel.setVisible(false);

		JPanel bossNameRow = new JPanel(new BorderLayout(4, 0));
		bossNameRow.setOpaque(false);
		bossNameRow.add(bossNameLabel, BorderLayout.WEST);
		bossNameRow.add(sessionSlayerIconLabel, BorderLayout.CENTER);

		sessionInfoSection.add(bossNameRow);
		sessionInfoSection.add(kphLabel);
		sessionInfoSection.add(killsLabel);
		sessionInfoSection.add(avgKillLabel);
		sessionInfoSection.add(fastestKillLabel);
		sessionInfoSection.add(idleTimeLabel);
		sessionInfoSection.add(sessionTimeLabel);
		sessionInfoSection.add(tripLabel);
		sessionInfoSection.add(killsPerTripLabel);
		teamDeathsLabel.setToolTipText("Deaths across this session's clears; runs that wipe aren't counted");

		bossInfoPanel.add(bossIconLabel, BorderLayout.EAST);
		bossInfoPanel.add(sessionInfoSection, BorderLayout.WEST);
		return bossInfoPanel;
	}

	private JPanel buildPauseAndResumeButtons()
	{
		JPanel container = new JPanel(new BorderLayout());
		container.setOpaque(false);
		container.setBorder(new EmptyBorder(4, 5, 0, 10));

		JPanel buttons = new JPanel(new GridLayout(1, 2, 5, 0));
		buttons.setOpaque(false);
		buttons.setBorder(new EmptyBorder(5, 5, 0, 0));

		calcModeButton.setToolTipText("<html>ACTUAL: real elapsed time, including any idle/travel time between "
			+ "kills.<br>VIRTUAL: only the time spent actually fighting, as if kills happened back-to-back.</html>");
		styleButton(pauseResumeButton);
		styleButton(calcModeButton);

		pauseResumeButton.addActionListener(e ->
		{
			BossSession session = sessionManager.getSession();
			if (session != null && session.isPaused())
			{
				sessionManager.resume();
			}
			else
			{
				sessionManager.pause();
			}
			refresh();
		});

		calcModeButton.addActionListener(e ->
		{
			sessionManager.toggleCalcMode();
			refresh();
		});

		buttons.add(pauseResumeButton);
		buttons.add(calcModeButton);
		container.add(buttons, BorderLayout.CENTER);
		return container;
	}

	private JPanel buildBossGoalsPanel()
	{
		goalsPanel.setBorder(new CompoundBorder(new EmptyBorder(0, 0, 5, 0), new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49))));
		goalsPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);

		JPopupMenu popupMenu = new JPopupMenu();
		JMenuItem setGoalItem = new JMenuItem("Set Boss Goal");
		setGoalItem.addActionListener(e -> openSetGoalDialog());
		JMenuItem resetGoalItem = new JMenuItem("Reset Boss Goal");
		resetGoalItem.addActionListener(e ->
		{
			goalManager.resetGoal();
			refresh();
		});
		popupMenu.add(setGoalItem);
		popupMenu.add(resetGoalItem);
		goalsPanel.setComponentPopupMenu(popupMenu);

		JPanel iconPanel = new JPanel();
		iconPanel.setOpaque(false);
		iconPanel.add(goalIconLabel);

		JPanel kphTtgPanel = new JPanel(new GridLayout(2, 1));
		kphTtgPanel.setOpaque(false);
		kphTtgPanel.setBorder(new EmptyBorder(5, 3, 0, 3));
		kphTtgPanel.add(goalKphLabel);
		kphTtgPanel.add(goalTtgLabel);

		JPanel killsPanel = new JPanel(new GridLayout(2, 1));
		killsPanel.setOpaque(false);
		killsPanel.setBorder(new EmptyBorder(5, 0, 0, 17));
		killsPanel.add(goalKillsDoneLabel);
		killsPanel.add(goalKillsLeftLabel);

		goalProgressBar.setBackground(new Color(61, 56, 49));
		goalProgressBar.setForeground(new Color(91, 154, 47));
		goalProgressBar.setMaximumValue(100);

		JPanel progressBarPanel = new JPanel(new BorderLayout());
		progressBarPanel.setOpaque(false);
		progressBarPanel.setBorder(new EmptyBorder(5, 5, 0, 5));
		progressBarPanel.add(goalProgressBar);

		goalLootLabel.setBorder(new EmptyBorder(4, 5, 7, 5));
		goalLootLabel.setHorizontalAlignment(SwingConstants.LEFT);

		JPanel goalLootLabelWrapper = new JPanel(new BorderLayout());
		goalLootLabelWrapper.setOpaque(false);
		goalLootLabelWrapper.add(goalLootLabel, BorderLayout.WEST);

		JPanel southPanel = new JPanel();
		southPanel.setLayout(new BoxLayout(southPanel, BoxLayout.Y_AXIS));
		southPanel.setOpaque(false);
		southPanel.add(progressBarPanel);
		southPanel.add(goalLootLabelWrapper);
		goalItemsPanel.setOpaque(false);
		southPanel.add(goalItemsPanel);

		goalsPanel.add(iconPanel, BorderLayout.WEST);
		goalsPanel.add(kphTtgPanel, BorderLayout.CENTER);
		goalsPanel.add(killsPanel, BorderLayout.EAST);
		goalsPanel.add(southPanel, BorderLayout.SOUTH);

		return goalsPanel;
	}

	private void openSetGoalDialog()
	{
		BossGoal goal = goalManager.getGoal();
		if (goal == null)
		{
			return;
		}

		BossSession current = sessionManager.getSession();
		int liveKc = current != null ? current.getKillCount() : goal.getStartKc();

		goalStartKcModel.setValue(liveKc);
		goalEndKcModel.setMinimum(liveKc);
		goalEndKcModel.setValue(Math.max(liveKc, goal.getEndKc()));

		JSpinner startSpinner = new JSpinner(goalStartKcModel);
		JSpinner endSpinner = new JSpinner(goalEndKcModel);
		// Text rather than a spinner, so "50m" works: a spinner silently drops anything it can't
		// parse, and also a typed value that was never committed, leaving the goal at 0.
		JTextField lootGpField = new JTextField(goal.isLootGoalSet() ? GpFormat.shorthand(goal.getLootGoalGp()) : "");
		// New loot and item goals count from now; existing ones keep the choice they were set with.
		boolean fromNow = (!goal.isLootGoalSet() && goal.getItemGoals().isEmpty()) || goal.isLootGoalFromNow();
		JRadioButton lootFromNowButton = new JRadioButton("From now", fromNow);
		JRadioButton lootAllTimeButton = new JRadioButton("All time", !fromNow);
		lootFromNowButton.setToolTipText("Count only loot that drops after the goal is set; an item added later counts from then."
			+ " Clicking it restarts every count from zero");
		// Clicking From now, even while it's already chosen, starts the counts again
		AtomicBoolean restartFromNow = new AtomicBoolean();
		lootFromNowButton.addActionListener(e -> restartFromNow.set(true));
		lootAllTimeButton.addActionListener(e -> restartFromNow.set(false));
		lootAllTimeButton.setToolTipText("Count all of this boss's tracked loot, including earlier sessions");
		ButtonGroup lootCountGroup = new ButtonGroup();
		lootCountGroup.add(lootFromNowButton);
		lootCountGroup.add(lootAllTimeButton);
		JPanel lootCountPanel = new JPanel(new GridLayout(1, 2));
		lootCountPanel.add(lootFromNowButton);
		lootCountPanel.add(lootAllTimeButton);

		JPanel inputPanel = new JPanel(new GridLayout(0, 2, 5, 5));
		inputPanel.add(new JLabel("Start KC:"));
		inputPanel.add(startSpinner);
		inputPanel.add(new JLabel("End KC:"));
		inputPanel.add(endSpinner);
		inputPanel.add(new JLabel("Loot Goal, e.g. 50m:"));
		inputPanel.add(lootGpField);
		inputPanel.add(new JLabel("Count drops:"));
		inputPanel.add(lootCountPanel);

		DefaultListModel<ItemGoal> itemGoalsModel = new DefaultListModel<>();
		goal.getItemGoals().forEach(itemGoalsModel::addElement);
		JList<ItemGoal> itemGoalsList = new JList<>(itemGoalsModel);
		itemGoalsList.setVisibleRowCount(4);
		itemGoalsList.setCellRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index,
				boolean isSelected, boolean cellHasFocus)
			{
				ItemGoal item = (ItemGoal) value;
				return super.getListCellRendererComponent(list, item.getQuantity() + " x " + item.getItemName(), index, isSelected, cellHasFocus);
			}
		});

		JPanel dialogPanel = new JPanel(new BorderLayout(0, 10));
		JButton addItemButton = new JButton("Add Item");
		addItemButton.addActionListener(e ->
		{
			ItemGoal added = askItemGoal(dialogPanel, goal.getBoss());
			if (added == null)
			{
				return;
			}
			// Adding an item that's already listed changes its quantity.
			for (int i = 0; i < itemGoalsModel.size(); i++)
			{
				if (itemGoalsModel.get(i).getItemName().equals(added.getItemName()))
				{
					itemGoalsModel.set(i, added);
					return;
				}
			}
			itemGoalsModel.addElement(added);
		});
		JButton removeItemButton = new JButton("Remove");
		removeItemButton.addActionListener(e ->
		{
			int selected = itemGoalsList.getSelectedIndex();
			if (selected >= 0)
			{
				itemGoalsModel.remove(selected);
			}
		});
		JPanel itemButtons = new JPanel(new GridLayout(1, 2, 5, 0));
		itemButtons.add(addItemButton);
		itemButtons.add(removeItemButton);

		// Right-click or double-click a listed item to change how many to get; progress is kept
		Runnable changeSelectedQuantity = () ->
		{
			int selected = itemGoalsList.getSelectedIndex();
			if (selected < 0)
			{
				return;
			}
			ItemGoal item = itemGoalsModel.get(selected);
			Integer quantity = askItemGoalQuantity(dialogPanel, item);
			if (quantity != null)
			{
				itemGoalsModel.set(selected, new ItemGoal(item.getItemName(), item.getItemIds(), quantity));
			}
		};
		JPopupMenu itemMenu = new JPopupMenu();
		JMenuItem changeQuantityItem = new JMenuItem("Change Quantity");
		changeQuantityItem.addActionListener(e -> changeSelectedQuantity.run());
		JMenuItem removeItem = new JMenuItem("Remove");
		removeItem.addActionListener(e -> removeItemButton.doClick());
		itemMenu.add(changeQuantityItem);
		itemMenu.add(removeItem);
		itemGoalsList.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				showMenu(e);
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				showMenu(e);
			}

			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2
					&& itemGoalsList.locationToIndex(e.getPoint()) >= 0)
				{
					changeSelectedQuantity.run();
				}
			}

			private void showMenu(MouseEvent e)
			{
				if (!e.isPopupTrigger())
				{
					return;
				}
				int index = itemGoalsList.locationToIndex(e.getPoint());
				if (index < 0 || !itemGoalsList.getCellBounds(index, index).contains(e.getPoint()))
				{
					return;
				}
				itemGoalsList.setSelectedIndex(index);
				itemMenu.show(itemGoalsList, e.getX(), e.getY());
			}
		});

		JPanel itemGoalsPanel = new JPanel(new BorderLayout(0, 5));
		itemGoalsPanel.add(new JLabel("Item Goals, e.g. 3 x Venator shard:"), BorderLayout.NORTH);
		itemGoalsPanel.add(new JScrollPane(itemGoalsList), BorderLayout.CENTER);
		itemGoalsPanel.add(itemButtons, BorderLayout.SOUTH);

		dialogPanel.add(inputPanel, BorderLayout.NORTH);
		dialogPanel.add(itemGoalsPanel, BorderLayout.CENTER);

		String title = "Set Boss Goal (" + goal.getBoss().getBossName() + ")";
		while (true)
		{
			int option = JOptionPane.showConfirmDialog(null, dialogPanel, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
			if (option != JOptionPane.OK_OPTION)
			{
				return;
			}

			String lootText = lootGpField.getText().trim();
			long lootGoalGp = lootText.isEmpty() ? 0 : GpValue.parse(lootText);
			if (lootGoalGp == GpValue.INVALID)
			{
				JOptionPane.showMessageDialog(null, "\"" + lootText + "\" isn't an amount. Type it like 50m, 1.2b or 50,000,000, or leave it blank for no loot goal.",
					title, JOptionPane.WARNING_MESSAGE);
				continue;
			}

			commitSpinner(startSpinner);
			commitSpinner(endSpinner);
			goalManager.setGoal((int) goalStartKcModel.getValue(), (int) goalEndKcModel.getValue());
			goalManager.setDropGoals(lootGoalGp, Collections.list(itemGoalsModel.elements()), lootFromNowButton.isSelected(),
				restartFromNow.get(), lootTracker.getGoalLoot());
			refresh();
			return;
		}
	}

	/**
	 * Asks for one of the boss's drops and how many of it to get, or null if cancelled. Typing
	 * filters the list to matching names.
	 */
	private ItemGoal askItemGoal(Component parent, Boss boss)
	{
		Map<String, List<Integer>> options = itemGoalOptions(boss);
		List<String> names = new ArrayList<>(options.keySet());
		names.sort(String.CASE_INSENSITIVE_ORDER);

		DefaultListModel<String> shown = new DefaultListModel<>();
		names.forEach(shown::addElement);
		JList<String> list = new JList<>(shown);
		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setVisibleRowCount(10);

		JTextField filterField = new JTextField(18);
		filterField.getDocument().addDocumentListener(new DocumentListener()
		{
			private void filter()
			{
				String query = filterField.getText().trim().toLowerCase();
				shown.clear();
				for (String name : names)
				{
					if (name.toLowerCase().contains(query))
					{
						shown.addElement(name);
					}
				}
				if (!shown.isEmpty())
				{
					list.setSelectedIndex(0);
				}
			}

			@Override
			public void insertUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				filter();
			}
		});

		SpinnerNumberModel quantityModel = new SpinnerNumberModel(1, 1, 1_000_000, 1);
		JSpinner quantitySpinner = new JSpinner(quantityModel);

		JPanel searchPanel = new JPanel(new GridLayout(0, 1, 0, 4));
		searchPanel.add(new JLabel("Search " + boss.getBossName() + "'s drops, e.g. Venator shard"));
		searchPanel.add(filterField);
		JPanel quantityPanel = new JPanel(new GridLayout(0, 1, 0, 4));
		quantityPanel.add(new JLabel("How many to get"));
		quantityPanel.add(quantitySpinner);
		JPanel panel = new JPanel(new BorderLayout(0, 5));
		panel.add(searchPanel, BorderLayout.NORTH);
		panel.add(new JScrollPane(list), BorderLayout.CENTER);
		panel.add(quantityPanel, BorderLayout.SOUTH);

		String title = "Add Item Goal (" + boss.getBossName() + ")";
		while (true)
		{
			SwingUtilities.invokeLater(filterField::requestFocusInWindow);
			int option = JOptionPane.showConfirmDialog(parent, panel, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
			if (option != JOptionPane.OK_OPTION)
			{
				return null;
			}

			String selected = list.getSelectedValue();
			if (selected == null)
			{
				JOptionPane.showMessageDialog(parent, "Pick an item from the list.", title, JOptionPane.WARNING_MESSAGE);
				continue;
			}
			commitSpinner(quantitySpinner);
			return new ItemGoal(selected, options.get(selected), quantityModel.getNumber().intValue());
		}
	}

	/** Asks for a new quantity for an item goal, or null if cancelled. */
	private Integer askItemGoalQuantity(Component parent, ItemGoal item)
	{
		SpinnerNumberModel quantityModel = new SpinnerNumberModel(item.getQuantity(), 1, 1_000_000, 1);
		JSpinner quantitySpinner = new JSpinner(quantityModel);
		JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
		panel.add(new JLabel("How many " + item.getItemName() + " to get"));
		panel.add(quantitySpinner);

		int option = JOptionPane.showConfirmDialog(parent, panel, "Change Item Goal", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		if (option != JOptionPane.OK_OPTION)
		{
			return null;
		}
		commitSpinner(quantitySpinner);
		return quantityModel.getNumber().intValue();
	}

	/**
	 * What an item goal can name for the boss: its drop table, untradeables included, plus anything
	 * else it has dropped for the player. An item already had also counts the IDs it was had as,
	 * such as its noted version.
	 */
	private Map<String, List<Integer>> itemGoalOptions(Boss boss)
	{
		Map<String, List<Integer>> options = new LinkedHashMap<>();
		dropTables.drops(boss).forEach((name, ids) -> options.put(name, new ArrayList<>(ids)));
		for (int itemId : lootTracker.getGoalLoot().keySet())
		{
			if (!priceCache.hasName(itemId))
			{
				continue;
			}
			String name = priceCache.getName(itemId);
			List<Integer> ids = options.computeIfAbsent(name, n -> new ArrayList<>());
			if (!ids.contains(itemId))
			{
				ids.add(itemId);
			}
		}
		return options;
	}

	/** Takes a number typed into the spinner but not yet entered, rather than its last value. */
	private static void commitSpinner(JSpinner spinner)
	{
		try
		{
			spinner.commitEdit();
		}
		catch (ParseException e)
		{
			// Not a number: the spinner keeps its last value.
		}
	}

	private void refreshGoalsPanel(BossSession display)
	{
		goalsPanel.setVisible(config.displayBossGoalsPanel());
		if (!config.displayBossGoalsPanel())
		{
			return;
		}

		BossGoal goal = goalManager.getGoal();
		boolean goalForDisplayedBoss = display != null && goal != null && goal.getBoss() == display.getBoss();
		boolean hasGoal = goalForDisplayedBoss && goal.isSet();

		refreshLootGoalLabel(goalForDisplayedBoss ? goal : null);
		refreshItemGoalLabels(goalForDisplayedBoss ? goal : null);

		if (!hasGoal)
		{
			goalIconLabel.setIcon(null);
			goalKphLabel.setText(htmlLabel("KPH: ", "N/A"));
			goalTtgLabel.setText(htmlLabel("TTG: ", "N/A"));
			goalKillsDoneLabel.setText(htmlLabel("Kills Done: ", "N/A"));
			goalKillsLeftLabel.setText(htmlLabel("Kills Left: ", "N/A"));
			goalProgressBar.setLeftLabel("");
			goalProgressBar.setRightLabel("");
			goalProgressBar.setCenterLabel("Set a goal");
			goalProgressBar.setValue(0);
			return;
		}

		itemManager.getImage(display.getBoss().getIconItemId()).addTo(goalIconLabel);

		int currentKc = display.getKillCount();
		int killsDone = goal.killsDone(currentKc);
		int totalToGet = goal.totalKillsToGet();
		int killsLeft = Math.max(0, totalToGet - killsDone);
		boolean complete = goal.isComplete(currentKc);
		double percentDone = totalToGet > 0 ? 100.0 * killsDone / totalToGet : 0;
		double ttgHours = display.getKillsPerHour() > 0 ? killsLeft / display.getKillsPerHour() : 0;

		goalKphLabel.setText(htmlLabel("KPH: ", TimeFormat.kph(display.getKillsPerHour(), config.kphMethod())));
		goalTtgLabel.setText(htmlLabel("TTG: ", complete ? "00:00:00" : TimeFormat.minutesSeconds((int) (ttgHours * 3600))));
		goalKillsDoneLabel.setText(htmlLabel("Kills Done: ", String.valueOf(complete ? totalToGet : killsDone)));
		goalKillsLeftLabel.setText(htmlLabel("Kills Left: ", String.valueOf(complete ? 0 : killsLeft)));

		if (config.displayRelativeKills())
		{
			goalProgressBar.setLeftLabel("0");
			goalProgressBar.setRightLabel(String.valueOf(totalToGet));
		}
		else
		{
			goalProgressBar.setLeftLabel(String.valueOf(goal.getStartKc()));
			goalProgressBar.setRightLabel(String.valueOf(goal.getEndKc()));
		}

		if (complete)
		{
			goalProgressBar.setCenterLabel("Completed");
			goalProgressBar.setValue(100);
		}
		else
		{
			goalProgressBar.setCenterLabel((int) percentDone + "%");
			goalProgressBar.setValue((int) percentDone);
		}
	}

	/** One line per item goal, such as "Venator shard: 1 / 3", reusing the labels already there. */
	private void refreshItemGoalLabels(BossGoal goal)
	{
		List<ItemGoal> items = goal != null ? goal.getItemGoals() : Collections.emptyList();
		int shown = goalItemsPanel.getComponentCount();
		while (goalItemsPanel.getComponentCount() > items.size())
		{
			goalItemsPanel.remove(goalItemsPanel.getComponentCount() - 1);
		}
		while (goalItemsPanel.getComponentCount() < items.size())
		{
			JLabel label = new JLabel();
			label.setBorder(new EmptyBorder(0, 5, 7, 5));
			label.setComponentPopupMenu(itemGoalLabelMenu(label));
			goalItemsPanel.add(label);
		}
		if (goalItemsPanel.getComponentCount() != shown)
		{
			goalItemsPanel.revalidate();
		}

		Map<Integer, Integer> goalLoot = lootTracker.getGoalLoot();
		for (int i = 0; i < items.size(); i++)
		{
			ItemGoal item = items.get(i);
			boolean complete = item.isComplete(goalLoot);
			JLabel label = (JLabel) goalItemsPanel.getComponent(i);
			label.setText(htmlLabel(item.getItemName() + ": ", Math.min(item.obtained(goalLoot), item.getQuantity())
				+ " / " + item.getQuantity() + (complete ? " (done)" : "")));
			label.setToolTipText(goal.isLootGoalFromNow() ? "Counting drops since this item was added to the goal" : "Counting all-time drops");
		}
	}

	/**
	 * The right-click menu of one item goal's line: change its quantity, keeping its progress, plus
	 * the goals panel's own options, which the line would otherwise hide.
	 */
	private JPopupMenu itemGoalLabelMenu(JLabel label)
	{
		JPopupMenu menu = new JPopupMenu();
		JMenuItem changeQuantity = new JMenuItem("Change Quantity");
		changeQuantity.addActionListener(e ->
		{
			BossGoal goal = goalManager.getGoal();
			int index = Arrays.asList(goalItemsPanel.getComponents()).indexOf(label);
			if (goal == null || index < 0 || index >= goal.getItemGoals().size())
			{
				return;
			}
			ItemGoal item = goal.getItemGoals().get(index);
			Integer quantity = askItemGoalQuantity(this, item);
			if (quantity != null)
			{
				goalManager.setItemGoalQuantity(item.getItemName(), quantity, lootTracker.getGoalLoot());
				refresh();
			}
		});
		JMenuItem setGoal = new JMenuItem("Set Boss Goal");
		setGoal.addActionListener(e -> openSetGoalDialog());
		JMenuItem resetGoal = new JMenuItem("Reset Boss Goal");
		resetGoal.addActionListener(e ->
		{
			goalManager.resetGoal();
			refresh();
		});
		menu.add(changeQuantity);
		menu.addSeparator();
		menu.add(setGoal);
		menu.add(resetGoal);
		return menu;
	}

	private void refreshLootGoalLabel(BossGoal goal)
	{
		if (goal == null || !goal.isLootGoalSet())
		{
			goalLootLabel.setText(htmlLabel("Loot Goal: ", "N/A"));
			goalLootLabel.setToolTipText(null);
			return;
		}

		long currentGp = goal.lootProgressGp(lootTracker.getGoalLoot(), priceCache::getPrice);
		long goalGp = goal.getLootGoalGp();
		goalLootLabel.setText(htmlLabel("Loot Goal: ", GpFormat.paired(currentGp, goalGp) + " / " + GpFormat.paired(goalGp, currentGp) + " gp"));
		goalLootLabel.setToolTipText(GpFormat.exact(currentGp) + " / " + GpFormat.exact(goalGp) + " gp, counting "
			+ (goal.isLootGoalFromNow() ? "loot since the goal was set" : "all-time loot"));
	}

	private JPanel buildLootPanel()
	{
		JPanel wrapper = new JPanel(new BorderLayout());
		wrapper.setOpaque(false);
		wrapper.setBorder(new MatteBorder(0, 0, 1, 0, new Color(37, 125, 141)));

		JPanel headerPanel = new JPanel(new BorderLayout(0, 8));
		headerPanel.setBackground(new Color(30, 30, 30));

		JPanel toggleRow = new JPanel(new GridLayout(1, 2, 4, 0));
		toggleRow.setOpaque(false);
		styleButton(lootCollapseButton);
		styleButton(showIgnoredLootButton);
		lootCollapseButton.setFont(FontManager.getRunescapeSmallFont());
		showIgnoredLootButton.setFont(FontManager.getRunescapeSmallFont());
		showIgnoredLootButton.setToolTipText("Show loot items you've marked as ignored");
		lootCollapseButton.addActionListener(e ->
		{
			lootGridPanel.setVisible(!lootCollapseButton.isSelected());
			minionSection.grid.setVisible(!lootCollapseButton.isSelected());
			perfectBonusSection.grid.setVisible(!lootCollapseButton.isSelected());
			cacheSection.grid.setVisible(!lootCollapseButton.isSelected());
			supplySection.grid.setVisible(!lootCollapseButton.isSelected());
			sessionViewPanel.revalidate();
			sessionViewPanel.repaint();
		});
		showIgnoredLootButton.addActionListener(e -> refresh());
		toggleRow.add(lootCollapseButton);
		toggleRow.add(showIgnoredLootButton);

		JPanel statsRow = new JPanel(new GridLayout(1, 3));
		statsRow.setOpaque(false);
		statsRow.setBorder(new EmptyBorder(0, 5, 3, 5));
		lootGpPerKillLabel.setFont(FontManager.getRunescapeSmallFont());
		lootGpPerHourLabel.setFont(FontManager.getRunescapeSmallFont());
		lootTotalGpLabel.setFont(FontManager.getRunescapeSmallFont());
		lootGpPerHourLabel.setHorizontalAlignment(SwingConstants.LEFT);
		lootGpPerKillLabel.setHorizontalAlignment(SwingConstants.CENTER);
		lootTotalGpLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		statsRow.add(lootGpPerHourLabel);
		statsRow.add(lootGpPerKillLabel);
		statsRow.add(lootTotalGpLabel);

		lootSplitRow.setOpaque(false);
		lootSplitRow.setBorder(new EmptyBorder(0, 5, 3, 5));
		lootSplitRow.setToolTipText("After your uniques' splits (less GE tax on split items) and your shares of teammates' uniques");
		for (JLabel label : new JLabel[]{lootSplitGpPerHourLabel, lootSplitGpPerKillLabel, lootAfterSplitsLabel})
		{
			label.setFont(FontManager.getRunescapeSmallFont());
			lootSplitRow.add(label);
		}
		lootSplitGpPerHourLabel.setHorizontalAlignment(SwingConstants.LEFT);
		lootSplitGpPerKillLabel.setHorizontalAlignment(SwingConstants.CENTER);
		lootAfterSplitsLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		lootSplitRow.setVisible(false);

		JPanel statsRows = new JPanel(new BorderLayout());
		statsRows.setOpaque(false);
		statsRows.add(statsRow, BorderLayout.NORTH);
		statsRows.add(lootSplitRow, BorderLayout.SOUTH);

		headerPanel.add(toggleRow, BorderLayout.NORTH);
		headerPanel.add(statsRows, BorderLayout.SOUTH);

		lootGridPanel.setOpaque(false);
		lootGridPanel.setBorder(new EmptyBorder(10, 2, 8, 2));

		// Minion drops (God Wars bodyguards), perfect-kill bonus loot (Desert Treasure II bosses)
		// and opened caches (a Frozen cache) sit under the boss's own loot, each hidden for
		// bosses it doesn't apply to.
		JPanel extraSections = new JPanel(new BorderLayout());
		extraSections.setOpaque(false);
		JPanel extraLootSections = new JPanel();
		extraLootSections.setLayout(new BoxLayout(extraLootSections, BoxLayout.Y_AXIS));
		extraLootSections.setOpaque(false);
		extraLootSections.add(minionSection.panel);
		extraLootSections.add(perfectBonusSection.panel);
		extraLootSections.add(cacheSection.panel);
		extraLootSections.add(supplySection.panel);
		extraSections.add(extraLootSections, BorderLayout.NORTH);
		liveTeammateHolder.setOpaque(false);
		liveTeammateHolder.setBorder(new EmptyBorder(0, 5, 8, 2));
		liveTeammateHolder.setVisible(false);
		extraSections.add(liveTeammateHolder, BorderLayout.SOUTH);

		wrapper.add(headerPanel, BorderLayout.NORTH);
		wrapper.add(lootGridPanel, BorderLayout.CENTER);
		wrapper.add(extraSections, BorderLayout.SOUTH);
		return wrapper;
	}

	private void refreshLootPanel(BossSession display)
	{
		if (display == null)
		{
			lootGpPerHourLabel.setText(htmlLabelStacked("GP/Hr", "N/A", "left"));
			lootGpPerKillLabel.setText(htmlLabelStacked("GP/Kill", "N/A"));
			lootTotalGpLabel.setText(htmlLabelStacked("Total GP", "N/A", "right"));
			lootSplitRow.setVisible(false);
			refreshLiveTeammateSection(null);
			if (lastRenderedLootBoss != null)
			{
				lootGridPanel.removeAll();
				lootGridPanel.revalidate();
				lootGridPanel.repaint();
				minionSection.panel.setVisible(false);
				perfectBonusSection.panel.setVisible(false);
				cacheSection.panel.setVisible(false);
				supplySection.panel.setVisible(false);
				lastRenderedLootBoss = null;
				lastRenderedLootVersion = -1;
			}
			return;
		}

		boolean allTime = config.lootDisplayMode() == BossTrackerConfig.LootDisplayMode.ALL_TIME;
		Map<Integer, Integer> lootMap = allTime ? lootTracker.getLifetimeLoot() : lootTracker.getSessionLoot();

		double totalGp = 0;
		Map<Integer, Double> valueByItem = new LinkedHashMap<>();
		for (Map.Entry<Integer, Integer> entry : lootMap.entrySet())
		{
			double value = (double) priceCache.getPrice(entry.getKey()) * entry.getValue();
			valueByItem.put(entry.getKey(), value);
			totalGp += value;
		}

		int kills = allTime ? lootTracker.getLifetimeKillsTracked() : display.getKillsThisSession();
		double hours = allTime
			? lootTracker.getLifetimeTimeActualSeconds() / 3600.0
			: sessionManager.computeActualElapsedSeconds() / 3600.0;

		lootGpPerHourLabel.setText(htmlLabelStacked("GP/Hr", hours > 0 ? GpFormat.abbreviated(totalGp / hours) : "N/A", "left"));
		lootGpPerKillLabel.setText(htmlLabelStacked("GP/Kill", kills > 0 ? GpFormat.compact(totalGp / kills) : "N/A"));
		lootTotalGpLabel.setText(htmlLabelStacked("Total GP", GpFormat.compact(totalGp), "right"));

		boolean raid = display.getBoss().isRaid();
		boolean showSplits = raid && hasUniques(display.getBoss(), lootMap, priceCache::getPrice,
			allTime ? lifetimeTeammateUniques(display.getBoss()) : display.getTeammateUniques());
		lootSplitRow.setVisible(showSplits);
		if (showSplits)
		{
			double afterSplits = allTime
				? totalGp + lifetimeSplitAdjustment(display.getBoss(), false)
				: UniqueSplits.afterSplits(totalGp, lootMap, display.getUniqueSplits(), display.getTeammateUniques(), priceCache::getPrice);
			lootSplitGpPerHourLabel.setText(htmlLabelStacked("Split GP/Hr", hours > 0 ? GpFormat.abbreviated(afterSplits / hours) : "N/A", "left"));
			lootSplitGpPerKillLabel.setText(htmlLabelStacked("Split GP/Kill", kills > 0 ? GpFormat.compact(afterSplits / kills) : "N/A"));
			lootAfterSplitsLabel.setText(htmlLabelStacked("After Splits", GpFormat.compact(afterSplits), "right"));
		}
		refreshLiveTeammateSection(display);

		boolean showIgnored = showIgnoredLootButton.isSelected();
		int version = lootTracker.getVersion();
		if (version == lastRenderedLootVersion && allTime == lastRenderedLootAllTime
			&& showIgnored == lastRenderedLootShowIgnored && display.getBoss() == lastRenderedLootBoss)
		{
			return;
		}
		lastRenderedLootVersion = version;
		lastRenderedLootAllTime = allTime;
		lastRenderedLootShowIgnored = showIgnored;
		lastRenderedLootBoss = display.getBoss();

		// Splits are set on the running session's own drops, not the all-time totals.
		BossSession splitSession = !allTime && raid && display == sessionManager.getSession() ? display : null;
		populateLootGrid(lootGridPanel, lootMap, showIgnored, splitSession);

		Boss boss = display.getBoss();
		refreshExtraSection(minionSection, LootBossMatcher.hasMinions(boss), "Minion Loot", "Minion Kills",
			allTime ? lootTracker.getLifetimeMinionLoot() : lootTracker.getSessionMinionLoot(),
			allTime ? lootTracker.getLifetimeMinionKills() : lootTracker.getSessionMinionKills(), showIgnored);
		refreshExtraSection(perfectBonusSection, PerfectKillLoot.hasPerfectKillBonus(boss), "Perfect Kill Bonus", "Perfect Kills",
			allTime ? lootTracker.getLifetimePerfectBonusLoot() : lootTracker.getSessionPerfectBonusLoot(),
			allTime ? lootTracker.getLifetimePerfectKills() : lootTracker.getSessionPerfectKills(), showIgnored);
		refreshExtraSection(cacheSection, LootBossMatcher.hasContainers(boss), "Cache Loot", "Caches Opened",
			allTime ? lootTracker.getLifetimeCacheLoot() : lootTracker.getSessionCacheLoot(),
			allTime ? lootTracker.getLifetimeCachesOpened() : lootTracker.getSessionCachesOpened(), showIgnored);
		refreshExtraSection(supplySection, SupplyDrops.hasSupplies(boss), "Supplies", "Supply Drops",
			allTime ? lootTracker.getLifetimeSupplyLoot() : lootTracker.getSessionSupplyLoot(),
			allTime ? lootTracker.getLifetimeSupplyDrops() : lootTracker.getSessionSupplyDrops(), showIgnored);
	}

	/**
	 * A loot section under the boss's own (minion drops, perfect-kill bonus, cache loot, supplies): a title, then its
	 * kill count and total value laid out like the main loot stats, then its grid. Follows the
	 * same session/all-time toggle, and is hidden for bosses it doesn't apply to and until its
	 * first drop.
	 */
	private static final class ExtraLootSection
	{
		final JPanel panel = new JPanel(new BorderLayout(0, 6));
		final JLabel title = new JLabel();
		final JLabel killsLabel = new JLabel();
		final JLabel totalGpLabel = new JLabel();
		final JPanel grid = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));

		ExtraLootSection()
		{
			title.setFont(FontManager.getRunescapeSmallFont());
			title.setForeground(Color.WHITE);
			killsLabel.setFont(FontManager.getRunescapeSmallFont());
			totalGpLabel.setFont(FontManager.getRunescapeSmallFont());
			killsLabel.setHorizontalAlignment(SwingConstants.LEFT);
			totalGpLabel.setHorizontalAlignment(SwingConstants.RIGHT);

			JPanel statsRow = new JPanel(new GridLayout(1, 2));
			statsRow.setOpaque(false);
			statsRow.setBorder(new EmptyBorder(4, 0, 0, 3));
			statsRow.add(killsLabel);
			statsRow.add(totalGpLabel);

			JPanel top = new JPanel(new BorderLayout());
			top.setOpaque(false);
			top.add(title, BorderLayout.NORTH);
			top.add(statsRow, BorderLayout.SOUTH);

			grid.setOpaque(false);
			panel.setOpaque(false);
			panel.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, new Color(49, 49, 49)),
				new EmptyBorder(6, 5, 8, 2)));
			panel.add(top, BorderLayout.NORTH);
			panel.add(grid, BorderLayout.CENTER);
			panel.setVisible(false);
		}
	}

	/**
	 * @param killsKey names what the count counts ("Minion Kills"), so it never reads as boss kills.
	 */
	private void refreshExtraSection(ExtraLootSection section, boolean applies, String title, String killsKey,
		Map<Integer, Integer> loot, int kills, boolean showIgnored)
	{
		if (!applies || loot.isEmpty())
		{
			section.panel.setVisible(false);
			return;
		}

		double totalGp = 0;
		for (Map.Entry<Integer, Integer> item : loot.entrySet())
		{
			totalGp += (double) priceCache.getPrice(item.getKey()) * item.getValue();
		}
		section.title.setText(title);
		section.killsLabel.setText(htmlLabelStacked(killsKey, String.valueOf(kills), "left"));
		section.totalGpLabel.setText(htmlLabelStacked("Total GP", GpFormat.compact(totalGp), "right"));

		populateLootGrid(section.grid, loot, showIgnored, null);
		section.grid.setVisible(!lootCollapseButton.isSelected());
		section.panel.setVisible(true);
	}

	/**
	 * Fills a loot grid, highest value first. Ignored items are hidden unless {@code showIgnored},
	 * then shown faded; right-click toggles an item's ignored state for the tracked boss.
	 *
	 * @param splitSession the running raid session whose uniques can be given a split by
	 * right-click, or null
	 */
	private void populateLootGrid(JPanel grid, Map<Integer, Integer> lootMap, boolean showIgnored, BossSession splitSession)
	{
		grid.removeAll();

		Map<Integer, Double> valueByItem = new LinkedHashMap<>();
		for (Map.Entry<Integer, Integer> entry : lootMap.entrySet())
		{
			valueByItem.put(entry.getKey(), (double) priceCache.getPrice(entry.getKey()) * entry.getValue());
		}
		List<Integer> sortedIds = new ArrayList<>(valueByItem.keySet());
		sortedIds.sort((a, b) -> Double.compare(valueByItem.get(b), valueByItem.get(a)));
		for (int itemId : sortedIds)
		{
			boolean ignored = lootTracker.getIgnoredItemIds().contains(itemId);
			if (ignored && !showIgnored)
			{
				continue;
			}

			int quantity = lootMap.get(itemId);
			JLabel itemLabel = new JLabel();
			itemLabel.setHorizontalAlignment(SwingConstants.CENTER);
			itemLabel.setToolTipText(buildLootTooltip(itemId, quantity, valueByItem.get(itemId)));

			AsyncBufferedImage image = itemManager.getImage(itemId, quantity, quantity > 1);
			if (ignored)
			{
				Runnable applyAlpha = () -> itemLabel.setIcon(new ImageIcon(ImageUtil.alphaOffset(image, 0.3f)));
				image.onLoaded(applyAlpha);
				applyAlpha.run();
			}
			else
			{
				image.addTo(itemLabel);
			}

			JPopupMenu popupMenu = new JPopupMenu();
			JMenuItem toggleIgnore = new JMenuItem(ignored ? "Unignore Item" : "Ignore Item");
			toggleIgnore.addActionListener(e ->
			{
				lootTracker.toggleIgnored(itemId);
				refresh();
			});
			popupMenu.add(toggleIgnore);
			long unitPrice = priceCache.getPrice(itemId);
			if (splitSession != null && NotableDrops.isNotable(splitSession.getBoss(), itemId, unitPrice))
			{
				addSplitControls(itemLabel, popupMenu, itemId, quantity, unitPrice, splitSession.getUniqueSplits(), splits ->
				{
					splitSession.setUniqueSplits(splits);
					refreshAfterLiveSplitChange();
				});
			}
			itemLabel.setComponentPopupMenu(popupMenu);

			JPanel slot = new JPanel(new BorderLayout());
			slot.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			slot.setPreferredSize(new Dimension(40, 40));
			slot.add(itemLabel, BorderLayout.CENTER);
			grid.add(slot);
		}

		grid.revalidate();
		grid.repaint();
	}

	private String buildLootTooltip(int itemId, int quantity, double totalValue)
	{
		return buildLootTooltip(itemId, quantity, priceCache.getPrice(itemId), totalValue);
	}

	/**
	 * @param unitPrice what one is worth here: today's price, or for a saved session, its price
	 * when it dropped
	 */
	private String buildLootTooltip(int itemId, int quantity, long unitPrice, double totalValue)
	{
		return buildLootTooltip(itemId, quantity, unitPrice, totalValue, false);
	}

	/**
	 * The hover for a total taken from its loot's prices when it dropped, giving its worth at
	 * today's prices too.
	 *
	 * @param description a line to lead with, or null
	 */
	private static String earnedTooltip(String description, double worthNow)
	{
		return "<html>" + (description != null ? description + "<br>" : "")
			+ "Valued at what each drop was worth when it dropped"
			+ "<br>Worth now: " + GpFormat.exact(worthNow) + "</html>";
	}

	/**
	 * @param showWorthNow whether to add what it's worth at today's price, beside a value taken
	 * from its prices when it dropped
	 */
	private String buildLootTooltip(int itemId, int quantity, long unitPrice, double totalValue, boolean showWorthNow)
	{
		StringBuilder tooltip = new StringBuilder("<html>")
			.append(priceCache.getName(itemId)).append(" x ").append(quantity)
			.append("<br>GP/Item: ").append(GpFormat.exact(unitPrice))
			.append("<br>Value: ").append(GpFormat.exact(totalValue));
		if (showWorthNow)
		{
			long nowPrice = priceCache.getPrice(itemId);
			tooltip.append("<br>Worth now: ").append(GpFormat.exact((double) nowPrice * quantity))
				.append(" (").append(GpFormat.exact(nowPrice)).append(" ea)");
		}

		long haPrice = priceCache.getHaPrice(itemId);
		if (haPrice > 0)
		{
			tooltip.append("<br>High Alch: ").append(GpFormat.exact(haPrice))
				.append(" ea (").append(GpFormat.exact((double) haPrice * quantity)).append(')');
		}
		return tooltip.append("</html>").toString();
	}

	private static final Color BUTTON_SELECTED_COLOR = new Color(77, 77, 77);

	/**
	 * Dark dropdowns to match {@link #styleButton}: left to the look and feel, the closed box and
	 * its popup list render light against the panel.
	 */
	private static void styleComboBox(JComboBox<String> combo)
	{
		combo.setFont(FontManager.getRunescapeSmallFont());
		combo.setFocusable(false);
		combo.setBackground(ColorScheme.DARK_GRAY_COLOR);
		combo.setForeground(Color.WHITE);
		combo.putClientProperty("FlatLaf.style",
			"background: #282828; foreground: #ffffff; buttonBackground: #282828; buttonArrowColor: #c6c6c6; "
				+ "buttonHoverArrowColor: #ffffff; borderColor: #282828; focusedBorderColor: #282828; "
				+ "popupBackground: #1e1e1e; selectionBackground: #4d4d4d; selectionForeground: #ffffff; "
				+ "focusWidth: 0; innerFocusWidth: 0;");
		combo.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index,
				boolean isSelected, boolean cellHasFocus)
			{
				super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
				setFont(FontManager.getRunescapeSmallFont());
				setBackground(isSelected ? BUTTON_SELECTED_COLOR : ColorScheme.DARKER_GRAY_COLOR);
				setForeground(Color.WHITE);
				setBorder(new EmptyBorder(2, 4, 2, 4));
				return this;
			}
		});

		// The open list and its scrollbar otherwise keep light look-and-feel defaults.
		Object popup = combo.getUI().getAccessibleChild(combo, 0);
		if (popup instanceof BasicComboPopup)
		{
			JList<?> list = ((BasicComboPopup) popup).getList();
			list.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			list.setForeground(Color.WHITE);
			list.setSelectionBackground(BUTTON_SELECTED_COLOR);
			list.setSelectionForeground(Color.WHITE);
			((BasicComboPopup) popup).setBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)));

			JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, list);
			if (scrollPane != null)
			{
				scrollPane.setBorder(null);
				scrollPane.getViewport().setBackground(ColorScheme.DARKER_GRAY_COLOR);
				styleScrollBar(scrollPane.getVerticalScrollBar());
			}
		}
	}

	private static void styleButton(AbstractButton button)
	{
		styleButton(button, Color.WHITE);
	}

	/**
	 * {@code selectedForeground} has to be restated in the FlatLaf style, or the button reverts to
	 * white text the moment it is toggled on, dropping any per-row color while the row is expanded.
	 */
	private static void styleButton(AbstractButton button, Color foreground)
	{
		button.setBackground(ColorScheme.DARK_GRAY_COLOR);
		button.setForeground(foreground);
		button.setFocusPainted(false);
		button.putClientProperty("FlatLaf.style",
			"borderColor: #282828; focusedBorderColor: #282828; hoverBackground: #333333; "
				+ "selectedBackground: #4d4d4d; selectedForeground: " + toHexColor(foreground) + "; "
				+ "focusWidth: 0; innerFocusWidth: 0;");
	}

	private static String toHexColor(Color color)
	{
		return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
	}

	/**
	 * FlatLaf's toggle-button selected-state color didn't come through correctly via the
	 * "FlatLaf.style" client property in testing, so these paint their own flat background
	 * directly instead of relying on FlatLaf's per-state color resolution.
	 */
	private static JToggleButton createDarkToggleButton(String text)
	{
		JToggleButton button = new JToggleButton(text)
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				g.setColor(isSelected() ? BUTTON_SELECTED_COLOR : ColorScheme.DARK_GRAY_COLOR);
				g.fillRect(0, 0, getWidth(), getHeight());
				super.paintComponent(g);
			}
		};
		button.setContentAreaFilled(false);
		return button;
	}

	/**
	 * GridLayout stretches each label to the panel's full width, so JLabel's default left-leading
	 * text alignment reliably puts stat rows flush against the left edge; a plain BoxLayout with
	 * alignmentX set on each label did not render as left-aligned in testing. The maximumSize
	 * override caps the panel's height at its own preferred height so it doesn't get stretched to
	 * fill leftover space when nested in a BoxLayout.Y_AXIS list.
	 */
	private static JPanel createStatsPanel(JLabel... labels)
	{
		JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4))
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		panel.setOpaque(false);
		for (JLabel label : labels)
		{
			panel.add(label);
		}
		return panel;
	}

	private JPanel buildSessionEndButton()
	{
		JPanel container = new JPanel(new BorderLayout());
		container.setOpaque(false);
		container.setBorder(new MatteBorder(0, 0, 1, 0, new Color(37, 125, 141)));

		// One per row: side by side, "End Session" didn't fit its half of the panel
		JPanel buttonWrapper = new JPanel(new GridLayout(2, 1, 0, 6));
		buttonWrapper.setOpaque(false);
		buttonWrapper.setBorder(new EmptyBorder(6, 10, 8, 10));

		styleButton(sessionNotesButton);
		sessionNotesButton.addActionListener(e ->
		{
			BossSession session = sessionManager.getSession();
			if (session == null)
			{
				return;
			}
			String notes = editNotes(session.getBoss().getBossName(), session.getNotes());
			if (notes != null)
			{
				session.setNotes(notes);
				refresh();
			}
		});

		styleButton(endSessionButton);
		endSessionButton.addActionListener(e ->
		{
			if (sessionManager.getSession() != null)
			{
				sessionManager.end();
			}
			else
			{
				// Lands a moment later, once the saved session is read back; the tick refresh shows it
				sessionManager.resumeLastSession();
			}
			refresh();
		});

		buttonWrapper.add(sessionNotesButton);
		buttonWrapper.add(endSessionButton);
		container.add(buttonWrapper, BorderLayout.CENTER);
		return container;
	}

	/** With no session running, the button picks the last one back up instead. */
	private void refreshEndSessionButton(BossSession session)
	{
		if (session != null)
		{
			endSessionButton.setText("End Session");
			endSessionButton.setToolTipText("Save this session to History");
		}
		else
		{
			endSessionButton.setText("Resume Session");
			endSessionButton.setToolTipText("<html>Carry on the last session you ended, as if it had only been paused."
				+ "<br>The time since it ended doesn't count. Works while logged in.</html>");
		}
	}

	/** Notes go on the running session; an ended one is edited from its History row instead. */
	private void refreshSessionNotesButton(BossSession session)
	{
		sessionNotesButton.setEnabled(session != null);
		if (session == null)
		{
			sessionNotesButton.setText("Notes");
			sessionNotesButton.setToolTipText("Add notes while a session is running, or to a saved session from History");
		}
		else if (session.getNotes().isEmpty())
		{
			sessionNotesButton.setText("Add Notes");
			sessionNotesButton.setToolTipText("Notes are saved with this session when it ends");
		}
		else
		{
			sessionNotesButton.setText("Edit Notes");
			sessionNotesButton.setToolTipText("<html>" + notesHtml(session.getNotes()) + "</html>");
		}
	}

	/** Opens an editor on a session's notes. Returns the new notes, or null if cancelled. */
	private String editNotes(String bossName, String notes)
	{
		JTextArea area = new JTextArea(notes, 6, 22);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		SwingUtilities.invokeLater(area::requestFocusInWindow);
		int option = JOptionPane.showConfirmDialog(this, new JScrollPane(area), "Session Notes (" + bossName + ")",
			JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		return option == JOptionPane.OK_OPTION ? area.getText().trim() : null;
	}

	/** Wide enough to fill a search card or History row without pushing the panel wider. */
	private static final int NOTES_TEXT_WIDTH = 165;

	/** Notes as wrapping text, keeping the player's line breaks. */
	private static JLabel notesLabel(String notes)
	{
		JLabel label = new JLabel("<html><body style='width: " + NOTES_TEXT_WIDTH + "px'>" + notesHtml(notes) + "</body></html>");
		label.setAlignmentX(Component.LEFT_ALIGNMENT);
		return label;
	}

	private static String notesHtml(String notes)
	{
		return notes.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
	}

	/** The live grid and search only rebuild on new loot or saved sessions, so force both. */
	private void refreshAfterLiveSplitChange()
	{
		lastRenderedLootVersion = -1;
		lastRenderedLookupVersion = -1;
		refresh();
	}

	/** Shown while a raid session runs, so a teammate's unique can be added straight away. */
	private void refreshLiveTeammateSection(BossSession display)
	{
		BossSession live = display != null && display == sessionManager.getSession() && display.getBoss().isRaid() ? display : null;
		List<TeammateUnique> uniques = live != null ? live.getTeammateUniques() : null;
		if (live == lastRenderedTeammateSession && uniques == lastRenderedTeammateUniques)
		{
			return;
		}
		lastRenderedTeammateSession = live;
		lastRenderedTeammateUniques = uniques;

		liveTeammateHolder.removeAll();
		if (live != null)
		{
			liveTeammateHolder.add(buildTeammateUniquesSection(live.getBoss(), uniques, false, updated ->
			{
				live.setTeammateUniques(updated);
				refreshAfterLiveSplitChange();
			}), BorderLayout.CENTER);
		}
		liveTeammateHolder.setVisible(live != null);
		liveTeammateHolder.revalidate();
		liveTeammateHolder.repaint();
	}

	/**
	 * How splits change a raid's all-time loot value: less what went to the group or to tax,
	 * plus the player's shares of teammates' uniques. Counts the running session, whose loot is
	 * already in that total.
	 *
	 * @param atDrop whether own splits are valued at their prices when they dropped, like the boss
	 * search's total, or today's, like the Session tab's all-time total
	 */
	private double lifetimeSplitAdjustment(Boss boss, boolean atDrop)
	{
		double adjustment = 0;
		for (double givenAway : lifetimeGivenAwayByItem(boss, atDrop).values())
		{
			adjustment -= givenAway;
		}
		for (SessionHistoryEntry entry : historyForBoss(boss))
		{
			adjustment += UniqueSplits.teammateShares(entry.getTeammateUniques());
		}
		BossSession live = sessionManager.getSession();
		if (live != null && live.getBoss() == boss)
		{
			adjustment += UniqueSplits.teammateShares(live.getTeammateUniques());
		}
		return adjustment;
	}

	/** Every unique teammates split with the player at a raid, the running session's included. */
	private List<TeammateUnique> lifetimeTeammateUniques(Boss boss)
	{
		List<TeammateUnique> uniques = new ArrayList<>();
		for (SessionHistoryEntry entry : historyForBoss(boss))
		{
			uniques.addAll(entry.getTeammateUniques());
		}
		BossSession live = sessionManager.getSession();
		if (live != null && live.getBoss() == boss)
		{
			uniques.addAll(live.getTeammateUniques());
		}
		return uniques;
	}

	/**
	 * Whether a raid's split stats are worth showing: without a unique of the player's own or a
	 * teammate's, they'd only repeat the raw totals.
	 */
	private static boolean hasUniques(Boss boss, Map<Integer, Integer> loot, IntToLongFunction price,
		List<TeammateUnique> teammateUniques)
	{
		if (!teammateUniques.isEmpty())
		{
			return true;
		}
		for (int itemId : loot.keySet())
		{
			if (NotableDrops.isNotable(boss, itemId, price.applyAsLong(itemId)))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * What each of a raid's uniques lost to splits across every session, with an entry for every
	 * unique ever given a split.
	 *
	 * @param atDrop whether to value them at their prices when they dropped, or today's
	 */
	private Map<Integer, Double> lifetimeGivenAwayByItem(Boss boss, boolean atDrop)
	{
		Map<Integer, Double> givenAway = new LinkedHashMap<>();
		for (SessionHistoryEntry entry : historyForBoss(boss))
		{
			IntToLongFunction price = atDrop ? itemId -> historyPrice(entry, itemId) : priceCache::getPrice;
			UniqueSplits.givenAwayByItem(entry.getLootItemQuantities(), entry.getUniqueSplits(), price)
				.forEach((itemId, value) -> givenAway.merge(itemId, value, Double::sum));
		}
		BossSession live = sessionManager.getSession();
		if (live != null && live.getBoss() == boss)
		{
			Map<Integer, Long> dropPrices = lootTracker.getSessionDropPrices();
			IntToLongFunction price = atDrop
				? itemId -> dropPrices.getOrDefault(itemId, priceCache.getPrice(itemId))
				: priceCache::getPrice;
			UniqueSplits.givenAwayByItem(lootTracker.getSessionLoot(), live.getUniqueSplits(), price)
				.forEach((itemId, value) -> givenAway.merge(itemId, value, Double::sum));
		}
		return givenAway;
	}

	/** Adds a raid unique's split to its tooltip, and a right-click option to set it. */
	private void addSplitControls(JLabel itemLabel, JPopupMenu menu, int itemId, int quantity, long unitPrice,
		Map<Integer, Integer> splits, Consumer<Map<Integer, Integer>> save)
	{
		Integer split = splits.get(itemId);
		if (split != null)
		{
			itemLabel.setToolTipText(itemLabel.getToolTipText().replace("</html>",
				"<br>" + splitDescription(split, UniqueSplits.share(unitPrice, quantity, split)) + "</html>"));
		}

		JMenuItem setSplit = new JMenuItem(split == null ? "Set Split..." : "Change Split...");
		setSplit.addActionListener(e ->
		{
			Integer chosen = askSplit(priceCache.getName(itemId), split);
			if (chosen == null)
			{
				return;
			}
			Map<Integer, Integer> updated = new LinkedHashMap<>(splits);
			if (chosen == 0)
			{
				updated.remove(itemId);
			}
			else
			{
				updated.put(itemId, chosen);
			}
			save.accept(Collections.unmodifiableMap(updated));
		});
		menu.add(setSplit);
	}

	/** The tooltip line giving what the player made from a split unique. */
	private static String splitDescription(int splitSize, double share)
	{
		return "Split GP: " + GpFormat.exact(share) + (splitSize <= UniqueSplits.FREE_FOR_ALL ? " (free for all)"
			: " (" + splitSize + "-way split, after tax)");
	}

	/**
	 * Asks how one of the player's raid uniques was shared. Returns the players it was split
	 * between, {@link UniqueSplits#FREE_FOR_ALL}, 0 to clear it, or null if cancelled.
	 */
	private Integer askSplit(String itemName, Integer current)
	{
		JRadioButton freeForAll = new JRadioButton("Free for all (kept it all)");
		JRadioButton split = new JRadioButton("Split between");
		JRadioButton notSet = new JRadioButton("Not set");
		ButtonGroup group = new ButtonGroup();
		group.add(freeForAll);
		group.add(split);
		group.add(notSet);

		SpinnerNumberModel players = new SpinnerNumberModel(current != null && current > 1 ? current : 2, 2, 100, 1);
		JSpinner playersSpinner = new JSpinner(players);
		playersSpinner.addChangeListener(e -> split.setSelected(true));

		JPanel splitRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		splitRow.add(split);
		splitRow.add(playersSpinner);
		splitRow.add(new JLabel(" players"));

		if (current == null)
		{
			notSet.setSelected(true);
		}
		else if (current <= UniqueSplits.FREE_FOR_ALL)
		{
			freeForAll.setSelected(true);
		}
		else
		{
			split.setSelected(true);
		}

		JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
		panel.add(new JLabel(itemName));
		panel.add(freeForAll);
		panel.add(splitRow);
		panel.add(new JLabel("Count yourself, and leave out anyone who went free for all."));
		panel.add(notSet);

		int option = JOptionPane.showConfirmDialog(this, panel, "Unique Split", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		if (option != JOptionPane.OK_OPTION)
		{
			return null;
		}
		if (freeForAll.isSelected())
		{
			return UniqueSplits.FREE_FOR_ALL;
		}
		return split.isSelected() ? players.getNumber().intValue() : 0;
	}

	/**
	 * Asks which unique a teammate received and how many players split it. Returns null if
	 * cancelled. Only tradeable items can be found, as a split shares out the sale.
	 *
	 * @param askValue whether to ask what it sold for, for a past session where today's price may
	 * be well off; left blank, or for the running session, today's price is used
	 */
	private TeammateUnique askTeammateUnique(Boss boss, boolean askValue)
	{
		JTextField nameField = new JTextField(18);
		SpinnerNumberModel players = new SpinnerNumberModel(2, 2, 100, 1);
		JTextField valueField = new JTextField(18);

		JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
		panel.add(new JLabel("Item name"));
		panel.add(nameField);
		panel.add(new JLabel("Split between (players, you included)"));
		panel.add(new JSpinner(players));
		if (askValue)
		{
			panel.add(new JLabel("Value when received, e.g. 405m (blank for today's price)"));
			panel.add(valueField);
		}

		String title = "Add Teammate's Unique (" + boss.getBossName() + ")";
		while (true)
		{
			SwingUtilities.invokeLater(nameField::requestFocusInWindow);
			int option = JOptionPane.showConfirmDialog(this, panel, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
			String query = nameField.getText().trim();
			if (option != JOptionPane.OK_OPTION || query.isEmpty())
			{
				return null;
			}

			String valueText = valueField.getText().trim();
			long value = valueText.isEmpty() ? GpValue.INVALID : GpValue.parse(valueText);
			if (!valueText.isEmpty() && value == GpValue.INVALID)
			{
				JOptionPane.showMessageDialog(this, "\"" + valueText + "\" isn't an amount. Type it like 405m, 1.2b or 405,000,000.",
					title, JOptionPane.WARNING_MESSAGE);
				continue;
			}

			List<ItemPrice> matches = itemManager.search(query);
			ItemPrice match = matches.stream().filter(item -> item.getName().equalsIgnoreCase(query)).findFirst()
				.orElse(matches.size() == 1 ? matches.get(0) : null);
			if (match != null)
			{
				return new TeammateUnique(match.getId(), match.getName(), players.getNumber().intValue(),
					value == GpValue.INVALID ? match.getPrice() : value);
			}

			String message = matches.isEmpty() ? "No tradeable item is called \"" + query + "\"."
				: "Several items match \"" + query + "\": " + matches.stream().limit(5).map(ItemPrice::getName)
					.collect(Collectors.joining(", ")) + (matches.size() > 5 ? "..." : "") + "\nType the full name.";
			JOptionPane.showMessageDialog(this, message, title, JOptionPane.WARNING_MESSAGE);
		}
	}

	/** Asks for a new split size for a teammate's unique, or null if cancelled. */
	private Integer askTeammateSplit(TeammateUnique unique)
	{
		SpinnerNumberModel players = new SpinnerNumberModel(Math.max(2, unique.getSplitSize()), 2, 100, 1);
		JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
		panel.add(new JLabel(unique.getItemName() + ": split between (players, you included)"));
		panel.add(new JSpinner(players));
		int option = JOptionPane.showConfirmDialog(this, panel, "Unique Split", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
		return option == JOptionPane.OK_OPTION ? players.getNumber().intValue() : null;
	}

	/** Asks what a teammate's unique was worth when received, or null if cancelled. */
	private Long askTeammateValue(TeammateUnique unique)
	{
		JTextField valueField = new JTextField(GpFormat.shorthand(unique.getPrice()), 18);
		JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
		panel.add(new JLabel(unique.getItemName() + ": value when received, e.g. 405m"));
		panel.add(valueField);
		while (true)
		{
			SwingUtilities.invokeLater(valueField::requestFocusInWindow);
			int option = JOptionPane.showConfirmDialog(this, panel, "Unique Value", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
			if (option != JOptionPane.OK_OPTION)
			{
				return null;
			}
			long value = GpValue.parse(valueField.getText());
			if (value != GpValue.INVALID)
			{
				return value;
			}
			JOptionPane.showMessageDialog(this, "\"" + valueField.getText().trim() + "\" isn't an amount. Type it like 405m, 1.2b or 405,000,000.",
				"Unique Value", JOptionPane.WARNING_MESSAGE);
		}
	}

	/**
	 * Raids only: uniques teammates received and split with the player, each showing the
	 * player's share, and the button that adds one. {@code save} gets the whole new list.
	 *
	 * @param askValue whether the player sets what each was worth: for a saved session, where
	 * today's price may be well off
	 */
	private JPanel buildTeammateUniquesSection(Boss boss, List<TeammateUnique> uniques, boolean askValue,
		Consumer<List<TeammateUnique>> save)
	{
		JPanel section = new JPanel(new BorderLayout(0, 6));
		section.setOpaque(false);
		section.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, new Color(49, 49, 49)), new EmptyBorder(6, 0, 0, 0)));

		JLabel title = new JLabel("Teammate Uniques");
		title.setFont(FontManager.getRunescapeSmallFont());
		title.setForeground(Color.WHITE);
		title.setToolTipText("Uniques a teammate received and split with you; your share counts toward After Splits");
		section.add(title, BorderLayout.NORTH);

		if (!uniques.isEmpty())
		{
			JPanel grid = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));
			grid.setOpaque(false);
			for (int i = 0; i < uniques.size(); i++)
			{
				int index = i;
				TeammateUnique unique = uniques.get(i);

				JLabel itemLabel = new JLabel();
				itemLabel.setHorizontalAlignment(SwingConstants.CENTER);
				itemLabel.setToolTipText("<html>" + notesHtml(unique.getItemName()) + " (a teammate's drop)"
					+ "<br>GP/Item: " + GpFormat.exact(unique.getPrice())
					+ "<br>" + splitDescription(unique.getSplitSize(), UniqueSplits.share(unique.getPrice(), 1, unique.getSplitSize()))
					+ "</html>");
				addCentredIcon(itemManager.getImage(unique.getItemId()), itemLabel);

				JPopupMenu menu = new JPopupMenu();
				JMenuItem changeSplit = new JMenuItem("Change Split...");
				changeSplit.addActionListener(e ->
				{
					Integer splitSize = askTeammateSplit(unique);
					if (splitSize != null)
					{
						List<TeammateUnique> updated = new ArrayList<>(uniques);
						updated.set(index, new TeammateUnique(unique.getItemId(), unique.getItemName(), splitSize, unique.getPrice(),
							unique.getKillCount()));
						save.accept(Collections.unmodifiableList(updated));
					}
				});
				JMenuItem remove = new JMenuItem("Remove");
				remove.addActionListener(e ->
				{
					List<TeammateUnique> updated = new ArrayList<>(uniques);
					updated.remove(index);
					save.accept(Collections.unmodifiableList(updated));
				});
				menu.add(changeSplit);
				if (askValue)
				{
					JMenuItem changeValue = new JMenuItem("Change Value...");
					changeValue.addActionListener(e ->
					{
						Long value = askTeammateValue(unique);
						if (value != null)
						{
							List<TeammateUnique> updated = new ArrayList<>(uniques);
							updated.set(index, new TeammateUnique(unique.getItemId(), unique.getItemName(), unique.getSplitSize(), value,
								unique.getKillCount()));
							save.accept(Collections.unmodifiableList(updated));
						}
					});
					menu.add(changeValue);
				}
				menu.add(remove);
				itemLabel.setComponentPopupMenu(menu);

				JPanel slot = new JPanel(new BorderLayout());
				slot.setBackground(ColorScheme.DARKER_GRAY_COLOR);
				slot.setBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)));
				slot.setPreferredSize(new Dimension(40, 40));
				slot.add(itemLabel, BorderLayout.CENTER);
				grid.add(slot);
			}
			section.add(grid, BorderLayout.CENTER);
		}

		JButton addButton = new JButton("Add Teammate's Unique");
		styleButton(addButton);
		// Drawn outright: built after the panel, it came out with no visible outline, unlike the panel's other buttons
		addButton.setBorder(new CompoundBorder(new LineBorder(new Color(122, 138, 153)), new EmptyBorder(addButton.getMargin())));
		addButton.addActionListener(e ->
		{
			TeammateUnique added = askTeammateUnique(boss, askValue);
			if (added != null)
			{
				BossSession live = sessionManager.getSession();
				if (!askValue && live != null)
				{
					// Added during the session, so taken as the raid just done: its purple streak restarts here.
					added.setKillCount(live.getKillCount());
				}
				List<TeammateUnique> updated = new ArrayList<>(uniques);
				updated.add(added);
				save.accept(Collections.unmodifiableList(updated));
			}
		});
		JPanel buttonWrapper = new JPanel(new GridLayout(1, 1));
		buttonWrapper.setOpaque(false);
		buttonWrapper.add(addButton);
		section.add(buttonWrapper, BorderLayout.SOUTH);
		return section;
	}

	/** Shows an item alone in its tile, centred by what's drawn rather than by its canvas. */
	private static void addCentredIcon(AsyncBufferedImage image, JLabel label)
	{
		Runnable apply = () -> label.setIcon(new ImageIcon(ItemIcons.centred(image)));
		image.onLoaded(apply);
		apply.run();
	}

	/**
	 * Every unique teammates split with the player at a raid, one slot per item, valued as they
	 * were when added rather than at today's prices.
	 */
	private JPanel buildLookupTeammateSection(List<TeammateUnique> uniques)
	{
		Map<Integer, List<TeammateUnique>> byItem = new LinkedHashMap<>();
		for (TeammateUnique unique : uniques)
		{
			byItem.computeIfAbsent(unique.getItemId(), itemId -> new ArrayList<>()).add(unique);
		}

		JPanel section = new JPanel(new BorderLayout(0, 4))
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		section.setOpaque(false);

		JLabel title = new JLabel("Teammate Uniques");
		title.setForeground(Color.WHITE);
		title.setToolTipText("Uniques a teammate received and split with you; your shares count toward After Splits");
		section.add(title, BorderLayout.NORTH);

		JPanel grid = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));
		grid.setOpaque(false);
		for (List<TeammateUnique> items : byItem.values())
		{
			double value = 0;
			double share = 0;
			for (TeammateUnique unique : items)
			{
				value += unique.getPrice();
				share += UniqueSplits.share(unique.getPrice(), 1, unique.getSplitSize());
			}
			TeammateUnique first = items.get(0);
			int quantity = items.size();

			JLabel itemLabel = new JLabel();
			itemLabel.setHorizontalAlignment(SwingConstants.CENTER);
			itemLabel.setToolTipText("<html>" + notesHtml(first.getItemName()) + " x " + quantity + " (teammates' drops)"
				+ "<br>Value: " + GpFormat.exact(value)
				+ "<br>Split GP: " + GpFormat.exact(share) + " (your shares, after tax)</html>");
			if (quantity > 1)
			{
				itemManager.getImage(first.getItemId(), quantity, true).addTo(itemLabel);
			}
			else
			{
				addCentredIcon(itemManager.getImage(first.getItemId()), itemLabel);
			}

			JPanel slot = new JPanel(new BorderLayout());
			slot.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			slot.setBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)));
			slot.setPreferredSize(new Dimension(40, 40));
			slot.add(itemLabel, BorderLayout.CENTER);
			grid.add(slot);
		}
		section.add(grid, BorderLayout.CENTER);
		return section;
	}

	/** A boss's session notes, newest first, each under the session's date and kills. */
	private JPanel buildNotesSection(List<SessionHistoryEntry> sessions)
	{
		JPanel section = new JPanel()
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		// Each row stretched across the card and its text set left, in line with the stats above;
		// in a BoxLayout the rows landed off-centre.
		section.setLayout(new GridBagLayout());
		section.setOpaque(false);
		GridBagConstraints row = new GridBagConstraints();
		row.gridx = 0;
		row.weightx = 1;
		row.fill = GridBagConstraints.HORIZONTAL;
		row.anchor = GridBagConstraints.WEST;

		JLabel title = new JLabel("Notes");
		title.setForeground(Color.WHITE);
		section.add(title, row);

		for (SessionHistoryEntry entry : sessions)
		{
			int kills = entry.getKillsThisSession();
			JLabel dateLabel = new JLabel(HISTORY_DATE_FORMAT.format(Instant.ofEpochMilli(entry.getEndedAtEpochMilli()))
				+ " · " + kills + (kills == 1 ? " kill" : " kills"));
			dateLabel.setFont(FontManager.getRunescapeSmallFont());
			dateLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			dateLabel.setBorder(new EmptyBorder(6, 0, 1, 0));
			section.add(dateLabel, row);
			section.add(notesLabel(entry.getNotes()), row);
		}
		return section;
	}

	/**
	 * Refreshes all labels, the icon, and button text from current session state. Must be
	 * called on the EDT.
	 */
	/** Set while a refresh is queued on the Swing thread, so bursts of events queue only one. */
	private final AtomicBoolean refreshQueued = new AtomicBoolean();

	/**
	 * Asks for a refresh from any thread. The plugin calls this every game tick and after chat
	 * and loot events; queuing at most one at a time keeps a burst of chat messages from piling
	 * up refreshes, and none run while the panel is closed. {@link #onActivate} catches up when
	 * it opens.
	 */
	public void requestRefresh()
	{
		if (refreshQueued.compareAndSet(false, true))
		{
			SwingUtilities.invokeLater(() ->
			{
				refreshQueued.set(false);
				if (isShowing())
				{
					refresh();
				}
			});
		}
	}

	@Override
	public void onActivate()
	{
		refresh();
	}

	public void refresh()
	{
		BossSession session = sessionManager.getSession();
		BossSession display = session != null ? session : sessionManager.getLastCompletedSession();

		if (display == null)
		{
			bossNameLabel.setText("No Session");
			bossNameLabel.setForeground(ENDED_COLOR);
			bossIconLabel.setIcon(null);
			sessionSlayerIconLabel.setVisible(false);
			kphLabel.setText(htmlLabel("KPH: ", "N/A"));
			killsLabel.setText(htmlLabel("Kills: ", "N/A"));
			avgKillLabel.setText(htmlLabel("Average Kill: ", "N/A"));
			fastestKillLabel.setText(htmlLabel("Fastest Kill: ", "N/A"));
			idleTimeLabel.setText(htmlLabel("Idle Time: ", "N/A"));
			sessionTimeLabel.setText(htmlLabel("Session Time: ", "N/A"));
			tripLabel.setText(htmlLabel("Trip: ", "N/A"));
			killsPerTripLabel.setText(htmlLabel("Kills/Trip: ", "N/A"));
			showTeamDeaths(false);
			pauseResumeButton.setText("Pause");
			calcModeButton.setText("Actual");
			refreshSessionNotesButton(null);
			refreshEndSessionButton(null);
			refreshGoalsPanel(null);
			refreshLootPanel(null);
			refreshHistoryPanel();
			refreshSearchPanel();
			return;
		}

		bossNameLabel.setText(display.getBoss().getBossName());
		bossNameLabel.setForeground(session == null ? ENDED_COLOR : (session.isPaused() ? PAUSED_COLOR : ACTIVE_COLOR));
		sessionSlayerIconLabel.setVisible(display.isOnSlayerTask());
		itemManager.getImage(display.getBoss().getIconItemId()).addTo(bossIconLabel);

		kphLabel.setText(htmlLabel("KPH: ", TimeFormat.kph(display.getKillsPerHour(), config.kphMethod())));
		killsLabel.setText(htmlLabel("Kills: ", String.valueOf(display.getKillsThisSession())));
		avgKillLabel.setText(htmlLabel("Average Kill: ", TimeFormat.minutesSeconds(display.getAverageKillTimeSeconds())));
		fastestKillLabel.setText(htmlLabel("Fastest Kill: ", TimeFormat.minutesSeconds(display.getFastestKillSeconds())));
		idleTimeLabel.setText(htmlLabel("Idle Time: ", TimeFormat.minutesSeconds(display.getIdleSeconds())));
		sessionTimeLabel.setText(htmlLabel("Session Time: ",
			TimeFormat.minutesSeconds(session != null ? sessionManager.computeActualElapsedSeconds() : 0)));

		tripLabel.setText(htmlLabel("Trip: ", formatCurrentTrip(display)));
		killsPerTripLabel.setText(htmlLabel("Kills/Trip: ", formatKillsPerTrip(display)));
		showTeamDeaths(display.getBoss().tracksTeamDeaths());
		teamDeathsLabel.setText(htmlLabel("Team Deaths: ", formatTeamDeaths(display.getTeamDeaths(), display.getOwnDeaths())));

		pauseResumeButton.setText(session != null && session.isPaused() ? "Resume" : "Pause");
		calcModeButton.setText(display.getCalcMode() == CalcMode.VIRTUAL ? "Virtual" : "Actual");
		refreshSessionNotesButton(session);
		refreshEndSessionButton(session);

		refreshGoalsPanel(display);
		refreshLootPanel(display);
		refreshHistoryPanel();
		refreshSearchPanel();
	}

	/**
	 * "#2 · 4 kills" while a trip is open, "Between trips" after a death or bank until the next
	 * kill opens one, and N/A for encounters that don't have trips.
	 */
	private static String formatCurrentTrip(BossSession display)
	{
		List<Trip> trips = display.getTrips();
		if (!display.getBoss().tracksTrips() || trips.isEmpty())
		{
			return "N/A";
		}
		Trip open = display.getOpenTrip();
		if (open == null)
		{
			return "Between trips";
		}
		return "#" + trips.size() + " · " + open.getKills() + (open.getKills() == 1 ? " kill" : " kills");
	}

	/**
	 * Averaged over finished trips only: the open trip is still accumulating kills, and counting
	 * it would drag the average down every time a new one starts.
	 */
	private static String formatKillsPerTrip(BossSession display)
	{
		int finished = 0;
		int kills = 0;
		for (Trip trip : display.getTrips())
		{
			if (!trip.isOpen())
			{
				finished++;
				kills += trip.getKills();
			}
		}
		if (!display.getBoss().tracksTrips() || finished == 0)
		{
			return "N/A";
		}
		return String.format("%.1f (%d %s)", (double) kills / finished, finished, finished == 1 ? "trip" : "trips");
	}

	/** Adds the Team Deaths row to the session section, or takes it away. */
	private void showTeamDeaths(boolean show)
	{
		boolean shown = teamDeathsLabel.getParent() == sessionInfoSection;
		if (show == shown)
		{
			return;
		}
		if (show)
		{
			sessionInfoSection.add(teamDeathsLabel);
		}
		else
		{
			sessionInfoSection.remove(teamDeathsLabel);
		}
		sessionInfoSection.revalidate();
		sessionInfoSection.repaint();
	}

	/** "5 (you 2)": the team's deaths, then the player's own share of them. */
	private static String formatTeamDeaths(int teamDeaths, int ownDeaths)
	{
		return teamDeaths + " (you " + ownDeaths + ")";
	}

	private void refreshSearchPanel()
	{
		if (lookupManager.getVersion() == lastRenderedLookupVersion
			&& historyManager.getVersion() == lastRenderedSearchHistoryVersion
			&& Objects.equals(searchQuery, lastRenderedSearchQuery))
		{
			return;
		}
		if (!Objects.equals(searchQuery, lastRenderedSearchQuery))
		{
			searchRowLimit = HISTORY_PAGE_SIZE;
		}
		lastRenderedLookupVersion = lookupManager.getVersion();
		lastRenderedSearchHistoryVersion = historyManager.getVersion();
		lastRenderedSearchQuery = searchQuery;

		searchResultPanel.removeAll();

		// A day, month or year shows its sessions as History rows, grouped by day; a longer range
		// adds an overall header first.
		DateQuery.Range searchRange = DateQuery.parse(searchQuery, LocalDate.now());
		List<SessionHistoryEntry> rangeSessions = new ArrayList<>();
		if (searchRange != null)
		{
			for (SessionHistoryEntry entry : historyManager.getEntries())
			{
				if (searchRange.contains(sessionDay(entry)))
				{
					rangeSessions.add(entry);
				}
			}
			if (!rangeSessions.isEmpty())
			{
				if (!searchRange.isSingleDay())
				{
					searchResultPanel.add(buildDateRangeHeader(searchRange, rangeSessions));
				}
				searchResultPanel.add(buildLootSummary(SEARCH_LOOT_SUMMARY, rangeSessions));
				int hidden = addSessionsByDay(searchResultPanel, rangeSessions, searchRowLimit);
				addShowMoreButton(searchResultPanel, hidden, () ->
				{
					searchRowLimit += HISTORY_PAGE_SIZE;
					lastRenderedLookupVersion = -1;
					refreshSearchPanel();
				});
			}
		}

		// A raid shows each of its modes with anything saved, and the one searched for regardless.
		Boss boss = lookupManager.getBoss();
		for (BossLookupManager.Result result : lookupManager.getResults())
		{
			if (result.getBoss() == boss || result.hasData())
			{
				searchResultPanel.add(buildLookupResultPanel(result));
			}
		}

		List<ItemDropSearch.ItemMatch> itemMatches =
			ItemDropSearch.search(historyManager.getEntries(), priceCache::getName, searchQuery);
		if (!itemMatches.isEmpty())
		{
			searchResultPanel.add(buildItemSearchResults(itemMatches));
		}

		if (searchQuery.isEmpty() || boss != null || !itemMatches.isEmpty() || !rangeSessions.isEmpty())
		{
			searchResultLabel.setText("");
		}
		else if (searchRange != null)
		{
			searchResultLabel.setText((searchRange.isSingleDay() ? "No saved sessions on " : "No saved sessions in ")
				+ searchRange.getLabel() + ".");
		}
		else
		{
			searchResultLabel.setText("No boss, saved drop or date matches \"" + searchQuery + "\".");
		}

		searchResultPanel.revalidate();
		searchResultPanel.repaint();
	}

	private static final int MAX_ITEM_MATCHES = 10;
	private static final int MAX_DROPS_PER_ITEM = 25;

	/**
	 * One block per matching item: its icon, name and totals, then each saved session that
	 * dropped it, newest first, with the boss, when the session ended, and how many.
	 */
	private JPanel buildItemSearchResults(List<ItemDropSearch.ItemMatch> matches)
	{
		JPanel results = new JPanel()
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
		results.setOpaque(false);

		for (ItemDropSearch.ItemMatch match : matches.subList(0, Math.min(matches.size(), MAX_ITEM_MATCHES)))
		{
			JPanel block = new JPanel(new BorderLayout(0, 4));
			block.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			block.setBorder(new CompoundBorder(new CompoundBorder(new EmptyBorder(0, 0, 4, 0),
				new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49))), new EmptyBorder(4, 6, 6, 6)));

			JPanel header = new JPanel(new BorderLayout(6, 0));
			header.setOpaque(false);
			JLabel iconLabel = new JLabel();
			itemManager.getImage(match.getItemId()).addTo(iconLabel);
			int sessions = match.getDrops().size();
			JLabel nameLabel = new JLabel("<html>" + match.getItemName() + "<br><span style='color:"
				+ ColorUtil.toHexColor(ColorScheme.LIGHT_GRAY_COLOR) + "'>" + sessions
				+ (sessions == 1 ? " session · " : " sessions · ") + String.format("%,d", match.getTotalQuantity())
				+ " total</span></html>");
			nameLabel.setFont(FontManager.getRunescapeSmallFont());
			header.add(iconLabel, BorderLayout.WEST);
			header.add(nameLabel, BorderLayout.CENTER);

			JPanel rows = new JPanel(new GridLayout(0, 1, 0, 2));
			rows.setOpaque(false);
			List<ItemDropSearch.Drop> drops = match.getDrops();
			for (ItemDropSearch.Drop drop : drops.subList(0, Math.min(drops.size(), MAX_DROPS_PER_ITEM)))
			{
				SessionHistoryEntry entry = drop.getEntry();
				JPanel row = new JPanel(new BorderLayout(4, 0));
				row.setOpaque(false);
				JLabel where = new JLabel(htmlLabel(HISTORY_DATE_FORMAT.format(Instant.ofEpochMilli(entry.getEndedAtEpochMilli())) + "  ",
					entry.getBossName()));
				JLabel quantity = new JLabel("x" + String.format("%,d", drop.getQuantity()));
				where.setFont(FontManager.getRunescapeSmallFont());
				quantity.setFont(FontManager.getRunescapeSmallFont());
				row.add(where, BorderLayout.CENTER);
				row.add(quantity, BorderLayout.EAST);
				rows.add(row);
			}
			if (drops.size() > MAX_DROPS_PER_ITEM)
			{
				JLabel more = new JLabel("+" + (drops.size() - MAX_DROPS_PER_ITEM) + " older sessions");
				more.setFont(FontManager.getRunescapeSmallFont());
				more.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
				rows.add(more);
			}

			block.add(header, BorderLayout.NORTH);
			block.add(rows, BorderLayout.CENTER);
			results.add(block);
		}

		if (matches.size() > MAX_ITEM_MATCHES)
		{
			JLabel more = new JLabel((matches.size() - MAX_ITEM_MATCHES) + " more items match; narrow the search to see them.");
			more.setFont(FontManager.getRunescapeSmallFont());
			more.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			results.add(more);
		}
		return results;
	}

	private JPanel buildLookupResultPanel(BossLookupManager.Result result)
	{
		Boss boss = result.getBoss();
		BossStats stats = result.getStats();
		BossLoot loot = result.getLoot();
		Map<Integer, Integer> lootMap = loot.getItemQuantities();
		List<LookupExtraLoot> extras = lookupExtraLoot(boss, loot);
		boolean grouped = lookupLootGrouped && !extras.isEmpty();
		Map<Integer, Integer> shownLoot = new HashMap<>(lootMap);
		// What each item shown earned, at its prices when it dropped
		Map<Integer, Double> earnedByItem = new HashMap<>();
		EarnedValues earned = earnedValues(boss, SessionHistoryEntry::getLootItemQuantities, lootTracker.getSessionLoot());
		lootMap.forEach((itemId, quantity) -> earnedByItem.put(itemId, earned.value(itemId, quantity, priceCache.getPrice(itemId))));
		if (grouped)
		{
			for (LookupExtraLoot extra : extras)
			{
				extra.loot.forEach((itemId, quantity) ->
				{
					shownLoot.merge(itemId, quantity, Integer::sum);
					earnedByItem.merge(itemId, extra.earned.value(itemId, quantity, priceCache.getPrice(itemId)), Double::sum);
				});
			}
		}

		JPanel resultPanel = new JPanel(new BorderLayout())
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		resultPanel.setBorder(new CompoundBorder(new EmptyBorder(0, 0, 4, 0), new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49))));
		resultPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);

		JPanel headerRow = new JPanel(new BorderLayout());
		headerRow.setOpaque(false);
		headerRow.setBorder(new EmptyBorder(4, 6, 4, 6));

		JLabel nameLabel = new JLabel(boss.getBossName());
		nameLabel.setFont(FontManager.getRunescapeBoldFont());
		JLabel iconLabel = new JLabel();
		itemManager.getImage(boss.getIconItemId()).addTo(iconLabel);

		JButton deleteButton = new JButton("Delete Data");
		styleButton(deleteButton);
		deleteButton.setEnabled(stats.getKillsTracked() > 0 || !lootMap.isEmpty() || !extras.isEmpty());
		deleteButton.addActionListener(e ->
		{
			int confirm = JOptionPane.showConfirmDialog(this,
				"Delete all saved stats and loot for " + boss.getBossName() + "? This cannot be undone.",
				"Delete Boss Data", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
			if (confirm == JOptionPane.YES_OPTION)
			{
				lookupManager.deleteData(boss);
				refreshSearchPanel();
			}
		});

		headerRow.add(iconLabel, BorderLayout.WEST);
		headerRow.add(nameLabel, BorderLayout.CENTER);

		JPanel detailPanel = new JPanel();
		detailPanel.setLayout(new BoxLayout(detailPanel, BoxLayout.Y_AXIS));
		detailPanel.setOpaque(false);
		detailPanel.setBorder(new EmptyBorder(0, 8, 6, 8));

		if (stats.getKillsTracked() == 0)
		{
			JLabel noDataLabel = new JLabel("No data recorded for this boss yet.");
			noDataLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
			detailPanel.add(noDataLabel);
		}
		else
		{
			int fastestKill = stats.getFastestKillSeconds() == Integer.MAX_VALUE ? 0 : stats.getFastestKillSeconds();
			double avgKillSeconds = (double) stats.getTotalTimeActualSeconds() / stats.getKillsTracked();
			double kph = avgKillSeconds > 0 ? 3600.0 / avgKillSeconds : 0;

			JLabel totalKcLabel = new JLabel(htmlLabel("Total KC: ", String.valueOf(stats.getTotalKc())));
			JLabel killsTrackedLabel = new JLabel(htmlLabel("Kills Tracked: ", String.valueOf(stats.getKillsTracked())));
			JLabel avgKphLabel = new JLabel(htmlLabel("Average KPH: ", TimeFormat.kph(kph, config.kphMethod())));
			JLabel fastestKillLabel = new JLabel(htmlLabel("Fastest Kill: ", TimeFormat.minutesSeconds(fastestKill)));
			JLabel totalTrackedTimeLabel = new JLabel(htmlLabel("Total Tracked Time: ", TimeFormat.minutesSeconds((int) stats.getTotalTimeActualSeconds())));
			detailPanel.add(createStatsPanel(totalKcLabel, killsTrackedLabel, avgKphLabel, fastestKillLabel, totalTrackedTimeLabel));
		}

		List<SessionHistoryEntry> bossHistory = historyForBoss(boss);
		BossSession liveSession = sessionManager.getSession();
		if (!bossHistory.isEmpty() || (liveSession != null && liveSession.getBoss() == boss))
		{
			detailPanel.add(Box.createRigidArea(new Dimension(0, 4)));
			detailPanel.add(buildDryStreakPanel(boss, bossHistory, liveSession, stats.getTotalKc()));
		}

		List<TeammateUnique> teammateUniques = boss.isRaid() ? lifetimeTeammateUniques(boss) : Collections.emptyList();
		if (!extras.isEmpty())
		{
			detailPanel.add(buildLookupGroupToggle());
		}
		if (!shownLoot.isEmpty())
		{
			// Valued at what each drop was worth when it dropped, with today's worth on hover
			double totalGp = 0;
			double totalGpNow = 0;
			for (Map.Entry<Integer, Integer> entry : shownLoot.entrySet())
			{
				totalGp += earnedByItem.get(entry.getKey());
				totalGpNow += (double) priceCache.getPrice(entry.getKey()) * entry.getValue();
			}

			// Was Math.max(lootKillsTracked, 1), which silently relabelled the total as a
			// per-kill figure whenever that counter was unset - which was always, as nothing
			// ever wrote it. killsTracked is the real count and is already on disk.
			int kills = stats.getKillsTracked();
			JLabel gpPerKillLabel = new JLabel(htmlLabel("GP/Kill: ",
				kills > 0 ? GpFormat.compact(totalGp / kills) : "N/A"));
			JLabel totalGpLabel = new JLabel(htmlLabel("Total GP: ", GpFormat.compact(totalGp)));
			totalGpLabel.setToolTipText(earnedTooltip(null, totalGpNow));
			if (kills > 0)
			{
				gpPerKillLabel.setToolTipText(earnedTooltip(null, totalGpNow / kills));
			}
			if (boss.isRaid() && hasUniques(boss, lootMap, priceCache::getPrice, teammateUniques))
			{
				double afterSplits = totalGp + lifetimeSplitAdjustment(boss, true);
				double afterSplitsNow = totalGpNow + lifetimeSplitAdjustment(boss, false);
				JLabel splitGpPerKillLabel = new JLabel(htmlLabel("Split GP/Kill: ",
					kills > 0 ? GpFormat.compact(afterSplits / kills) : "N/A"));
				JLabel afterSplitsLabel = new JLabel(htmlLabel("After Splits: ", GpFormat.compact(afterSplits)));
				afterSplitsLabel.setToolTipText(earnedTooltip(
					"After your uniques' splits (less GE tax on split items) and your shares of teammates' uniques", afterSplitsNow));
				if (kills > 0)
				{
					splitGpPerKillLabel.setToolTipText(earnedTooltip(null, afterSplitsNow / kills));
				}
				detailPanel.add(createStatsPanel(gpPerKillLabel, totalGpLabel, splitGpPerKillLabel, afterSplitsLabel));
			}
			else
			{
				detailPanel.add(createStatsPanel(gpPerKillLabel, totalGpLabel));
			}
			detailPanel.add(sectionDivider());

			// Highest value first, like the session and History grids.
			List<Map.Entry<Integer, Integer>> items = new ArrayList<>(shownLoot.entrySet());
			items.sort(Comparator.comparingDouble((Map.Entry<Integer, Integer> item) -> earnedByItem.get(item.getKey())).reversed());

			Map<Integer, Double> givenAwayByItem = boss.isRaid() ? lifetimeGivenAwayByItem(boss, true) : Collections.emptyMap();
			JPanel lootGrid = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));
			lootGrid.setOpaque(false);
			for (Map.Entry<Integer, Integer> item : items)
			{
				JLabel itemLabel = new JLabel();
				itemLabel.setHorizontalAlignment(SwingConstants.CENTER);
				double value = earnedByItem.get(item.getKey());
				String tooltip = buildLootTooltip(item.getKey(), item.getValue(), Math.round(value / item.getValue()), value, true);
				Double givenAway = givenAwayByItem.get(item.getKey());
				if (givenAway != null)
				{
					tooltip = tooltip.replace("</html>", "<br>Split GP: " + GpFormat.exact(value - givenAway) + " (after your splits)</html>");
				}
				itemLabel.setToolTipText(tooltip);
				itemManager.getImage(item.getKey(), item.getValue(), item.getValue() > 1).addTo(itemLabel);

				JPanel slot = new JPanel(new BorderLayout());
				slot.setBackground(ColorScheme.DARKER_GRAY_COLOR);
				slot.setBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)));
				slot.setPreferredSize(new Dimension(40, 40));
				slot.add(itemLabel, BorderLayout.CENTER);
				lootGrid.add(slot);
			}
			detailPanel.add(lootGrid);
		}
		if (!grouped)
		{
			for (LookupExtraLoot extra : extras)
			{
				detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
				detailPanel.add(buildExtraLootSection(extra.title, extra.loot, extra.countKey, extra.count, "Total GP",
					(itemId, quantity) -> extra.earned.value(itemId, quantity, priceCache.getPrice(itemId)), true));
			}
		}

		if (!teammateUniques.isEmpty())
		{
			detailPanel.add(sectionDivider());
			detailPanel.add(buildLookupTeammateSection(teammateUniques));
		}

		List<SessionHistoryEntry> withNotes = bossHistory.stream()
			.filter(entry -> entry.getNotes() != null && !entry.getNotes().isEmpty())
			.collect(Collectors.toList());
		if (!withNotes.isEmpty())
		{
			detailPanel.add(sectionDivider());
			detailPanel.add(buildNotesSection(withNotes));
		}

		JPanel deleteButtonPanel = new JPanel(new GridLayout(1, 1, 5, 5));
		deleteButtonPanel.setOpaque(false);
		deleteButtonPanel.setBorder(new EmptyBorder(0, 8, 8, 8));
		deleteButtonPanel.add(deleteButton);

		resultPanel.add(headerRow, BorderLayout.NORTH);
		resultPanel.add(detailPanel, BorderLayout.CENTER);
		resultPanel.add(deleteButtonPanel, BorderLayout.SOUTH);
		return resultPanel;
	}

	/** One of a boss's loot sections beside its own drops, for the boss search. */
	private static final class LookupExtraLoot
	{
		final String title;
		final String countKey;
		final int count;
		final Map<Integer, Integer> loot;
		final EarnedValues earned;

		LookupExtraLoot(String title, String countKey, int count, Map<Integer, Integer> loot, EarnedValues earned)
		{
			this.title = title;
			this.countKey = countKey;
			this.count = count;
			this.loot = loot;
			this.earned = earned;
		}
	}

	/** The sections a boss has loot in, titled as on the Session tab, in the same order. */
	private List<LookupExtraLoot> lookupExtraLoot(Boss boss, BossLoot loot)
	{
		List<LookupExtraLoot> extras = new ArrayList<>();
		addLookupExtra(extras, boss, "Minion Loot", "Minion Kills", loot.getMinionKills(), loot.getMinionItemQuantities(),
			SessionHistoryEntry::getMinionLootItemQuantities, lootTracker.getSessionMinionLoot());
		addLookupExtra(extras, boss, "Perfect Kill Bonus", "Perfect Kills", loot.getPerfectKills(), loot.getPerfectBonusItemQuantities(),
			SessionHistoryEntry::getPerfectBonusItemQuantities, lootTracker.getSessionPerfectBonusLoot());
		addLookupExtra(extras, boss, "Cache Loot", "Caches Opened", loot.getCachesOpened(), loot.getCacheItemQuantities(),
			SessionHistoryEntry::getCacheLootItemQuantities, lootTracker.getSessionCacheLoot());
		addLookupExtra(extras, boss, "Supplies", "Supply Drops", loot.getSupplyDrops(), loot.getSupplyItemQuantities(),
			SessionHistoryEntry::getSupplyItemQuantities, lootTracker.getSessionSupplyLoot());
		return extras;
	}

	private void addLookupExtra(List<LookupExtraLoot> extras, Boss boss, String title, String countKey, int count,
		Map<Integer, Integer> loot, Function<SessionHistoryEntry, Map<Integer, Integer>> sessionLoot, Map<Integer, Integer> liveLoot)
	{
		if (loot != null && !loot.isEmpty())
		{
			extras.add(new LookupExtraLoot(title, countKey, count, loot, earnedValues(boss, sessionLoot, liveLoot)));
		}
	}

	/**
	 * The prices one kind of a boss's all-time loot dropped at, from its saved sessions and the
	 * running one, whose loot is already in the all-time total.
	 */
	private EarnedValues earnedValues(Boss boss, Function<SessionHistoryEntry, Map<Integer, Integer>> sessionLoot,
		Map<Integer, Integer> liveLoot)
	{
		EarnedValues earned = new EarnedValues();
		for (SessionHistoryEntry entry : historyForBoss(boss))
		{
			earned.add(sessionLoot.apply(entry), entry.getItemPricesAtDrop());
		}
		BossSession live = sessionManager.getSession();
		if (live != null && live.getBoss() == boss)
		{
			earned.add(liveLoot, lootTracker.getSessionDropPrices());
		}
		return earned;
	}

	/** Switches the boss search between one grid of all its loot and a grid per section. */
	private JPanel buildLookupGroupToggle()
	{
		JToggleButton button = createDarkToggleButton("Group Loot");
		button.setSelected(lookupLootGrouped);
		button.setFocusPainted(false);
		button.setToolTipText("Show minion, perfect-kill, cache and supply loot in the main grid and totals");
		button.addActionListener(e ->
		{
			lookupLootGrouped = button.isSelected();
			lastRenderedLookupVersion = -1;
			refreshSearchPanel();
		});

		JPanel row = new JPanel(new GridLayout(1, 1))
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		row.setOpaque(false);
		row.setBorder(new EmptyBorder(6, 0, 4, 0));
		row.add(button);
		return row;
	}

	/** A thin full-width line between two sections of a panel. */
	private static JPanel sectionDivider()
	{
		JPanel divider = new JPanel()
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		// Left at the default centre alignment, like the panels around it: BoxLayout
		// squeezes a left-aligned child into half the width when its siblings are centred.
		divider.setOpaque(false);
		divider.setBorder(new CompoundBorder(new EmptyBorder(6, 0, 6, 0), new MatteBorder(1, 0, 0, 0, new Color(49, 49, 49))));
		return divider;
	}

	private static final int HISTORY_VALUE_TIERS = 5;

	/** A boss's saved sessions, including any saved under a name it was merged from. */
	private List<SessionHistoryEntry> historyForBoss(Boss boss)
	{
		List<SessionHistoryEntry> sessions = new ArrayList<>();
		for (SessionHistoryEntry entry : historyManager.getEntries())
		{
			String name = entry.getBossName();
			if (boss.getBossName().equalsIgnoreCase(name) || boss.getLegacyNames().stream().anyMatch(name::equalsIgnoreCase))
			{
				sessions.add(entry);
			}
		}
		return sessions;
	}

	/** Marks the live session among saved ones for the purple streaks: it ends after all of them. */
	private static final long LIVE_SESSION_ENDED_AT = Long.MAX_VALUE;

	/**
	 * Kills since the boss's last unique, counting the live session when it's on this boss. A
	 * session's kills after its unique aren't known, so the streak restarts at that session. With
	 * {@link BossTrackerConfig#raidPurpleStreaks}, a raid shows its two purple streaks instead.
	 */
	private JPanel buildDryStreakPanel(Boss boss, List<SessionHistoryEntry> bossHistory, BossSession liveSession, int totalKc)
	{
		boolean liveOnBoss = liveSession != null && liveSession.getBoss() == boss;
		if (boss.isRaid() && config.raidPurpleStreaks())
		{
			return buildPurpleStreaksPanel(boss, bossHistory, liveOnBoss ? liveSession : null, totalKc);
		}

		DryStreak streak = DryStreak.compute(bossHistory,
			(entry, itemId) -> NotableDrops.isNotable(boss, itemId, historyPrice(entry, itemId)));
		String dryText;
		if (liveOnBoss)
		{
			boolean uniqueThisSession = lootTracker.getSessionLoot().keySet().stream()
				.anyMatch(itemId -> NotableDrops.isNotable(boss, itemId, priceCache.getPrice(itemId)));
			dryText = uniqueThisSession ? "Unique this session"
				: (streak.getKills() + liveSession.getKillsThisSession()) + " kills";
		}
		else
		{
			dryText = streak.getKills() + " kills";
		}
		List<JLabel> labels = dryStreakLabels("Dry Streak: ", dryText, "Last Unique: ", streak);
		labels.get(0).setToolTipText("Kills since a pet, a raid cosmetic or similar rare drop, or a drop worth 1m+ each, from saved sessions");
		return createStatsPanel(labels.toArray(new JLabel[0]));
	}

	/**
	 * Kills since a purple (a tradeable unique) in the player's name, and since one in anyone's,
	 * counting the teammates' uniques the player added. A teammate's added during a session counts
	 * from the kill count it was added on; so does the player's own, from the one it dropped on.
	 */
	private JPanel buildPurpleStreaksPanel(Boss boss, List<SessionHistoryEntry> bossHistory, BossSession liveSession, int totalKc)
	{
		List<SessionHistoryEntry> sessions = new ArrayList<>(bossHistory);
		if (liveSession != null)
		{
			sessions.add(liveHistoryEntry(liveSession));
		}
		int currentKc = liveSession != null ? liveSession.getKillCount() : totalKc;
		BiPredicate<SessionHistoryEntry, Integer> isPurple = (entry, itemId) ->
			priceCache.isTradeable(itemId) && NotableDrops.isNotable(boss, itemId, historyPrice(entry, itemId));

		DryStreak yours = DryStreak.compute(sessions, isPurple);
		List<JLabel> labels = new ArrayList<>(dryStreakLabels("Your Purple Streak: ", yours.killsSince(currentKc) + " kills",
			"Your Last Purple: ", yours));
		labels.get(0).setToolTipText("Kills since a tradeable unique in your name. Teammates' uniques don't count.");

		DryStreak team = DryStreak.compute(sessions, isPurple, true);
		List<JLabel> teamLabels = dryStreakLabels("Team Purple Streak: ", team.killsSince(currentKc) + " kills",
			"Team's Last Purple: ", team);
		teamLabels.get(0).setToolTipText("Kills since anyone got a tradeable unique: yours, or a teammate's you added");
		// When your purple was the team's last one, its item and date are already shown above.
		boolean sameLast = !team.isLastUniqueTeammates() && team.getLastUniqueAtEpochMilli() == yours.getLastUniqueAtEpochMilli();
		labels.addAll(sameLast ? teamLabels.subList(0, 1) : teamLabels);
		return createStatsPanel(labels.toArray(new JLabel[0]));
	}

	/** The live session's loot and teammates' uniques, as if it were saved now, for the streaks to count. */
	private SessionHistoryEntry liveHistoryEntry(BossSession liveSession)
	{
		SessionHistoryEntry entry = new SessionHistoryEntry();
		entry.setEndedAtEpochMilli(LIVE_SESSION_ENDED_AT);
		entry.setKillsThisSession(liveSession.getKillsThisSession());
		entry.setLootItemQuantities(new LinkedHashMap<>(lootTracker.getSessionLoot()));
		entry.setMinionLootItemQuantities(new LinkedHashMap<>(lootTracker.getSessionMinionLoot()));
		entry.setItemPricesAtDrop(new LinkedHashMap<>(lootTracker.getSessionDropPrices()));
		entry.setUniqueKillCounts(lootTracker.getSessionUniqueKillCounts());
		entry.setTeammateUniques(new ArrayList<>(liveSession.getTeammateUniques()));
		return entry;
	}

	/** A streak's line, then its last unique and when it dropped. */
	private List<JLabel> dryStreakLabels(String streakName, String dryText, String lastName, DryStreak streak)
	{
		JLabel dryLabel = new JLabel(htmlLabel(streakName, dryText));
		if (!streak.hasUnique())
		{
			return Arrays.asList(dryLabel, new JLabel(htmlLabel(lastName, "None in saved sessions")));
		}
		// The date gets its own line: beside a long item name it wraps.
		String lastText = streak.isLastUniqueTeammates() ? streak.getTeammateItemName() + " (teammate's)"
			: priceCache.getName(streak.getLastUniqueItemId());
		JLabel lastLabel = new JLabel(htmlLabel(lastName, lastText));
		String dropped = streak.getLastUniqueAtEpochMilli() == LIVE_SESSION_ENDED_AT ? "This session"
			: HISTORY_DAY_FORMAT.format(Instant.ofEpochMilli(streak.getLastUniqueAtEpochMilli()));
		if (streak.getLastUniqueKillCount() > 0)
		{
			dropped += " · KC " + streak.getLastUniqueKillCount();
		}
		JLabel dateLabel = new JLabel(htmlLabel("Dropped: ", dropped));
		return Arrays.asList(dryLabel, lastLabel, dateLabel);
	}

	/**
	 * A saved session's price for an item: what it was worth when it dropped, or today's price for
	 * sessions saved before drop prices were recorded.
	 */
	private long historyPrice(SessionHistoryEntry entry, int itemId)
	{
		Long atDrop = entry.getItemPricesAtDrop() != null ? entry.getItemPricesAtDrop().get(itemId) : null;
		return atDrop != null ? atDrop : priceCache.getPrice(itemId);
	}

	/** A saved session's regular loot value, used for sorting and as the base of {@link #historySplitValue}. */
	private double historyLootValue(SessionHistoryEntry entry)
	{
		double total = 0;
		for (Map.Entry<Integer, Integer> item : entry.getLootItemQuantities().entrySet())
		{
			total += (double) historyPrice(entry, item.getKey()) * item.getValue();
		}
		return total;
	}

	/** What a saved session made the player: its loot value once uniques' splits and teammates' shares are counted. */
	private double historySplitValue(SessionHistoryEntry entry)
	{
		return UniqueSplits.afterSplits(historyLootValue(entry), entry.getLootItemQuantities(), entry.getUniqueSplits(),
			entry.getTeammateUniques(), itemId -> historyPrice(entry, itemId));
	}

	/** The session's regular and minion loot combined, which is where uniques can come from. */
	private static Map<Integer, Integer> uniqueCandidates(SessionHistoryEntry entry)
	{
		Map<Integer, Integer> loot = new LinkedHashMap<>();
		entry.getLootItemQuantities().forEach((id, qty) -> loot.merge(id, qty, Integer::sum));
		if (entry.getMinionLootItemQuantities() != null)
		{
			entry.getMinionLootItemQuantities().forEach((id, qty) -> loot.merge(id, qty, Integer::sum));
		}
		return loot;
	}

	private boolean hasNotableDrop(SessionHistoryEntry entry)
	{
		if (entry.isPetObtained())
		{
			return true;
		}
		Boss boss = Boss.byNameOrAlias(entry.getBossName());
		for (int itemId : uniqueCandidates(entry).keySet())
		{
			if (NotableDrops.isNotable(boss, itemId, historyPrice(entry, itemId)))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Hover text for a History row naming its pets and high-value drops, so a session's uniques
	 * can be spotted without expanding it. Null when there are none, which means no tooltip.
	 */
	private String buildNotableDropsTooltip(SessionHistoryEntry entry)
	{
		Boss boss = Boss.byNameOrAlias(entry.getBossName());
		Map<Integer, Integer> loot = uniqueCandidates(entry);

		List<String> pets = new ArrayList<>();
		List<Integer> valuable = new ArrayList<>();
		for (Map.Entry<Integer, Integer> item : loot.entrySet())
		{
			int itemId = item.getKey();
			if (NotableDrops.isPet(boss, itemId))
			{
				int count = item.getValue();
				pets.add(priceCache.getName(itemId) + (count > 1 ? " x" + count : "") + " (pet)" + killCountSuffix(entry, itemId));
			}
			else if (NotableDrops.isNotable(boss, itemId, historyPrice(entry, itemId)))
			{
				valuable.add(itemId);
			}
		}
		if (pets.isEmpty() && entry.isPetObtained())
		{
			// Recorded before pets were added to the loot, or a boss without a single pet item.
			pets.add("Pet");
		}
		if (pets.isEmpty() && valuable.isEmpty())
		{
			return null;
		}

		valuable.sort(Comparator.comparingLong((Integer id) -> historyPrice(entry, id) * loot.get(id)).reversed());
		StringBuilder tooltip = new StringBuilder("<html>Notable drops:");
		for (String pet : pets)
		{
			tooltip.append("<br>").append(pet);
		}
		for (int itemId : valuable)
		{
			int quantity = loot.get(itemId);
			long value = historyPrice(entry, itemId) * quantity;
			tooltip.append("<br>").append(priceCache.getName(itemId)).append(quantity > 1 ? " x" + quantity : "");
			if (value > 0)
			{
				// Untradeable cosmetics have no price to show.
				tooltip.append(" (").append(GpFormat.abbreviated(value)).append(')');
			}
			tooltip.append(killCountSuffix(entry, itemId));
		}
		return tooltip.append("</html>").toString();
	}

	/** " · KC 34", or " · KC 12, 40" for two drops, or nothing when the kill count wasn't recorded. */
	private static String killCountSuffix(SessionHistoryEntry entry, int itemId)
	{
		List<Integer> killCounts = entry.getUniqueKillCounts() != null ? entry.getUniqueKillCounts().get(itemId) : null;
		if (killCounts == null || killCounts.isEmpty())
		{
			return "";
		}
		return " · KC " + killCounts.stream().map(String::valueOf).collect(Collectors.joining(", "));
	}

	private static final Color PET_GOLD = new Color(0xFFD700);

	/**
	 * Colours {@code text} letter by letter, fading from {@code from} to {@code to}. Swing labels
	 * and buttons take one foreground colour, but render per-character colours in HTML.
	 */
	private static String gradientHtml(String text, Color from, Color to)
	{
		StringBuilder html = new StringBuilder("<html>");
		int last = Math.max(text.length() - 1, 1);
		for (int i = 0; i < text.length(); i++)
		{
			float t = (float) i / last;
			Color color = new Color(
				Math.round(from.getRed() + (to.getRed() - from.getRed()) * t),
				Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t),
				Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t));
			char c = text.charAt(i);
			String escaped = c == '<' ? "&lt;" : c == '>' ? "&gt;" : c == '&' ? "&amp;" : String.valueOf(c);
			html.append("<span style='color:").append(ColorUtil.toHexColor(color)).append("'>").append(escaped).append("</span>");
		}
		return html.append("</html>").toString();
	}

	/**
	 * @return the color of the highest-value tier this session's loot total reaches, or null when
	 * highlighting is off or the total falls short of every tier. Tiers are compared by threshold
	 * rather than by index, so out-of-order thresholds still resolve to the highest one met.
	 */
	private Color historyValueColor(double totalGp)
	{
		int tier = historyTierMet(totalGp);
		return tier == 0 ? null : historyTierColor(tier);
	}

	/** The highest-value tier {@code totalGp} reaches, or 0 for none or when highlighting is off. */
	private int historyTierMet(double totalGp)
	{
		if (!config.highlightHistoryByValue())
		{
			return 0;
		}

		int met = 0;
		long highestMet = Long.MIN_VALUE;
		for (int tier = 1; tier <= HISTORY_VALUE_TIERS; tier++)
		{
			long threshold = GpValue.parse(historyTierValue(tier));
			if (threshold != GpValue.INVALID && totalGp >= threshold && threshold > highestMet)
			{
				highestMet = threshold;
				met = tier;
			}
		}
		return met;
	}

	/** A tier's GP threshold, or the lowest possible for tier 0, which every tier is above. */
	private long historyTierThreshold(int tier)
	{
		return tier == 0 ? Long.MIN_VALUE : GpValue.parse(historyTierValue(tier));
	}

	private String historyTierValue(int tier)
	{
		switch (tier)
		{
			case 1:
				return config.historyTier1Value();
			case 2:
				return config.historyTier2Value();
			case 3:
				return config.historyTier3Value();
			case 4:
				return config.historyTier4Value();
			default:
				return config.historyTier5Value();
		}
	}

	private Color historyTierColor(int tier)
	{
		switch (tier)
		{
			case 1:
				return config.historyTier1Color();
			case 2:
				return config.historyTier2Color();
			case 3:
				return config.historyTier3Color();
			case 4:
				return config.historyTier4Color();
			default:
				return config.historyTier5Color();
		}
	}

	/**
	 * Cheap change-detector for the highlight settings, so the history rows rebuild when any of
	 * them is edited without rebuilding on every tick.
	 */
	private int historyHighlightSignature()
	{
		if (!config.highlightHistoryByValue())
		{
			return 0;
		}

		int signature = 1;
		for (int tier = 1; tier <= HISTORY_VALUE_TIERS; tier++)
		{
			signature = 31 * signature + historyTierValue(tier).hashCode();
			signature = 31 * signature + historyTierColor(tier).getRGB();
		}
		return signature;
	}

	private void refreshHistoryPanel()
	{
		// The entry list itself is unchanged when only the highlight settings or filters change,
		// so the version check alone would leave the rows showing stale colours or sessions.
		int highlightSignature = historyHighlightSignature();
		int filterSignature = Objects.hash(historyBossFilter.getSelectedItem(), historySortOrder.getSelectedItem(),
			historyUniquesFilter.getSelectedItem());
		boolean entriesChanged = historyManager.getVersion() != lastRenderedHistoryVersion;
		if (!entriesChanged && highlightSignature == lastRenderedHistoryHighlight
			&& filterSignature == lastRenderedHistoryFilter)
		{
			return;
		}
		if (filterSignature != lastRenderedHistoryFilter)
		{
			historyRowLimit = HISTORY_PAGE_SIZE;
		}
		lastRenderedHistoryVersion = historyManager.getVersion();
		lastRenderedHistoryHighlight = highlightSignature;
		lastRenderedHistoryFilter = filterSignature;

		List<SessionHistoryEntry> entries = historyManager.getEntries();
		if (entriesChanged)
		{
			updateHistoryBossFilter(entries);
		}
		refreshHistoryLegend();

		historyEntriesPanel.removeAll();
		List<SessionHistoryEntry> shown = filterHistory(entries);
		if (entries.isEmpty() || shown.isEmpty())
		{
			JLabel emptyLabel = new JLabel(entries.isEmpty() ? "No session history yet." : "No sessions match these filters.");
			emptyLabel.setHorizontalAlignment(SwingConstants.CENTER);
			emptyLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
			emptyLabel.setBorder(new EmptyBorder(10, 10, 10, 10));
			historyEntriesPanel.add(emptyLabel);
		}
		else
		{
			// Totals what the filters show, so it covers one boss, or every raid, as chosen.
			historyEntriesPanel.add(buildLootSummary(HISTORY_LOOT_SUMMARY, shown));
			int hidden;
			if (SORT_VALUE.equals(historySortOrder.getSelectedItem()))
			{
				shown.sort(Comparator.comparingDouble(this::historyLootValue).reversed());
				List<SessionHistoryEntry> page = shown.subList(0, Math.min(shown.size(), historyRowLimit));
				for (SessionHistoryEntry entry : page)
				{
					historyEntriesPanel.add(buildHistoryEntryPanel(entry));
				}
				hidden = shown.size() - page.size();
			}
			else
			{
				hidden = addSessionsByDay(historyEntriesPanel, shown, historyRowLimit);
			}
			addShowMoreButton(historyEntriesPanel, hidden, () ->
			{
				historyRowLimit += HISTORY_PAGE_SIZE;
				lastRenderedHistoryVersion = -1;
				refreshHistoryPanel();
			});
		}

		historyEntriesPanel.revalidate();
		historyEntriesPanel.repaint();
	}

	private static LocalDate sessionDay(SessionHistoryEntry entry)
	{
		return Instant.ofEpochMilli(entry.getEndedAtEpochMilli()).atZone(ZoneId.systemDefault()).toLocalDate();
	}

	/**
	 * Adds sessions newest first, each day under a header with its session count and total. Stops
	 * at the first day that starts at or past {@code limit} sessions, so a day is never split and
	 * its header always matches its rows.
	 *
	 * @return how many sessions were left out
	 */
	private int addSessionsByDay(JPanel target, List<SessionHistoryEntry> sessions, int limit)
	{
		List<SessionHistoryEntry> newestFirst = new ArrayList<>(sessions);
		newestFirst.sort(Comparator.comparingLong(SessionHistoryEntry::getEndedAtEpochMilli).reversed());
		Map<LocalDate, List<SessionHistoryEntry>> days = new LinkedHashMap<>();
		for (SessionHistoryEntry entry : newestFirst)
		{
			days.computeIfAbsent(sessionDay(entry), d -> new ArrayList<>()).add(entry);
		}
		int added = 0;
		for (List<SessionHistoryEntry> day : days.values())
		{
			if (added >= limit)
			{
				break;
			}
			target.add(buildHistoryDayHeader(day));
			for (SessionHistoryEntry entry : day)
			{
				target.add(buildHistoryEntryPanel(entry));
			}
			added += day.size();
		}
		return sessions.size() - added;
	}

	/** A full-width "Show more" button under a list that left {@code hidden} sessions out. */
	private void addShowMoreButton(JPanel target, int hidden, Runnable showMore)
	{
		if (hidden <= 0)
		{
			return;
		}
		JButton button = new JButton("Show more (" + hidden + (hidden == 1 ? " session hidden)" : " sessions hidden)"));
		styleButton(button);
		button.setFont(FontManager.getRunescapeSmallFont());
		button.addActionListener(e -> showMore.run());

		JPanel row = new JPanel(new BorderLayout())
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		row.setOpaque(false);
		row.setBorder(new EmptyBorder(4, 0, 4, 0));
		row.add(button, BorderLayout.CENTER);
		target.add(row);
	}

	private List<SessionHistoryEntry> filterHistory(List<SessionHistoryEntry> entries)
	{
		Object boss = historyBossFilter.getSelectedItem();
		Object uniques = historyUniquesFilter.getSelectedItem();
		List<SessionHistoryEntry> shown = new ArrayList<>();
		for (SessionHistoryEntry entry : entries)
		{
			if (ALL_RAIDS.equals(boss) ? !isRaid(entry)
				: boss != null && !ALL_BOSSES.equals(boss) && !boss.equals(entry.getBossName()))
			{
				continue;
			}
			if (UNIQUES_MINE.equals(uniques) && !hasNotableDrop(entry)
				|| UNIQUES_ANY.equals(uniques) && !hasNotableDrop(entry) && entry.getTeammateUniques().isEmpty())
			{
				continue;
			}
			shown.add(entry);
		}
		return shown;
	}

	private static boolean isRaid(SessionHistoryEntry entry)
	{
		Boss boss = Boss.byName(entry.getBossName());
		return boss != null && boss.isRaid();
	}

	/**
	 * Offers every boss with a saved session, and all raids together once there's a raid,
	 * keeping the current choice where it still exists.
	 */
	private void updateHistoryBossFilter(List<SessionHistoryEntry> entries)
	{
		Set<String> bossNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		boolean anyRaid = false;
		for (SessionHistoryEntry entry : entries)
		{
			bossNames.add(entry.getBossName());
			anyRaid |= isRaid(entry);
		}

		Object selected = historyBossFilter.getSelectedItem();
		updatingHistoryFilters = true;
		historyBossFilter.removeAllItems();
		historyBossFilter.addItem(ALL_BOSSES);
		if (anyRaid)
		{
			historyBossFilter.addItem(ALL_RAIDS);
		}
		for (String name : bossNames)
		{
			historyBossFilter.addItem(name);
		}
		boolean stillOffered = selected != null
			&& (bossNames.contains(selected.toString()) || (anyRaid && ALL_RAIDS.equals(selected)));
		historyBossFilter.setSelectedItem(stillOffered ? selected : ALL_BOSSES);
		updatingHistoryFilters = false;
		lastRenderedHistoryFilter = Objects.hash(historyBossFilter.getSelectedItem(), historySortOrder.getSelectedItem(),
			historyUniquesFilter.getSelectedItem());
	}

	/** "October 2026  12 sessions · 48.2m" above a month's or year's sessions. */
	private JPanel buildDateRangeHeader(DateQuery.Range range, List<SessionHistoryEntry> sessions)
	{
		double total = 0;
		for (SessionHistoryEntry entry : sessions)
		{
			total += historySplitValue(entry);
		}
		JLabel label = new JLabel(htmlLabel(range.getLabel() + "  ",
			sessions.size() + (sessions.size() == 1 ? " session · " : " sessions · ") + GpFormat.abbreviated(total)));
		label.setFont(FontManager.getRunescapeBoldFont());

		JPanel header = new JPanel(new BorderLayout())
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		header.setOpaque(false);
		header.setBorder(new EmptyBorder(2, 2, 4, 2));
		header.add(label, BorderLayout.CENTER);
		return header;
	}

	private JPanel buildHistoryDayHeader(List<SessionHistoryEntry> day)
	{
		double total = 0;
		for (SessionHistoryEntry entry : day)
		{
			total += historySplitValue(entry);
		}
		JLabel label = new JLabel(htmlLabel(HISTORY_DAY_FORMAT.format(Instant.ofEpochMilli(day.get(0).getEndedAtEpochMilli())) + "  ",
			day.size() + (day.size() == 1 ? " session · " : " sessions · ") + GpFormat.abbreviated(total)));
		label.setFont(FontManager.getRunescapeSmallFont());

		JPanel header = new JPanel(new BorderLayout())
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		header.setOpaque(false);
		header.setBorder(new EmptyBorder(6, 2, 3, 2));
		header.add(label, BorderLayout.CENTER);
		return header;
	}

	/**
	 * A collapsible block totalling these sessions' loot: their kills, time and value, then one
	 * grid of everything they dropped, and their minion, perfect-kill, cache and supply loot
	 * apart, as each session shows them. Built on first expand, like History's rows.
	 *
	 * @param key which summary this is, so each list remembers whether it's open
	 */
	private JPanel buildLootSummary(String key, List<SessionHistoryEntry> sessions)
	{
		LootSummary summary = LootSummary.of(sessions, this::historyPrice);
		LootSummary.Section loot = summary.getLoot();

		JPanel block = new JPanel(new BorderLayout())
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		block.setBorder(new CompoundBorder(new EmptyBorder(0, 0, 4, 0), new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49))));
		block.setBackground(ColorScheme.DARKER_GRAY_COLOR);

		JToggleButton expandButton = new JToggleButton("Loot Summary");
		expandButton.setHorizontalAlignment(SwingConstants.LEFT);
		expandButton.setSelected(expandedLootSummaries.contains(key));
		styleButton(expandButton);
		expandButton.setToolTipText("Everything these sessions dropped, valued at each session's prices");

		JLabel overview = new JLabel(summary.getSessions() + (summary.getSessions() == 1 ? " session · " : " sessions · ")
			+ summary.getKills() + (summary.getKills() == 1 ? " kill · " : " kills · ") + GpFormat.abbreviated(loot.getTotalValue()));
		overview.setFont(FontManager.getRunescapeSmallFont());
		overview.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		overview.setBorder(new EmptyBorder(2, 8, 2, 8));

		JPanel header = new JPanel(new BorderLayout());
		header.setOpaque(false);
		header.add(expandButton, BorderLayout.NORTH);
		header.add(overview, BorderLayout.SOUTH);

		JPanel detailHolder = new JPanel(new BorderLayout());
		detailHolder.setOpaque(false);
		Runnable buildDetails = () ->
		{
			if (detailHolder.getComponentCount() == 0)
			{
				detailHolder.add(buildLootSummaryDetail(summary, sessions), BorderLayout.CENTER);
			}
		};
		if (expandButton.isSelected())
		{
			buildDetails.run();
		}
		detailHolder.setVisible(expandButton.isSelected());
		expandButton.addActionListener(e ->
		{
			boolean expanded = expandButton.isSelected();
			if (expanded)
			{
				buildDetails.run();
				expandedLootSummaries.add(key);
			}
			else
			{
				expandedLootSummaries.remove(key);
			}
			detailHolder.setVisible(expanded);
			block.revalidate();
			block.repaint();
		});

		block.add(header, BorderLayout.NORTH);
		block.add(detailHolder, BorderLayout.CENTER);
		return block;
	}

	private JPanel buildLootSummaryDetail(LootSummary summary, List<SessionHistoryEntry> sessions)
	{
		LootSummary.Section loot = summary.getLoot();
		JPanel detailPanel = new JPanel();
		detailPanel.setLayout(new BoxLayout(detailPanel, BoxLayout.Y_AXIS));
		detailPanel.setOpaque(false);
		detailPanel.setBorder(new EmptyBorder(6, 8, 6, 8));

		int kills = summary.getKills();
		double totalGp = loot.getTotalValue();
		List<JLabel> stats = new ArrayList<>(Arrays.asList(
			new JLabel(htmlLabel("Kills: ", String.format("%,d", kills))),
			new JLabel(htmlLabel("Time: ", TimeFormat.minutesSeconds((int) Math.min(summary.getSeconds(), Integer.MAX_VALUE)))),
			new JLabel(htmlLabel("GP/Kill: ", kills > 0 ? GpFormat.compact(totalGp / kills) : "N/A")),
			new JLabel(htmlLabel("Total GP: ", GpFormat.compact(totalGp)))));
		double afterSplits = 0;
		for (SessionHistoryEntry entry : sessions)
		{
			afterSplits += historySplitValue(entry);
		}
		if (Math.abs(afterSplits - totalGp) >= 1)
		{
			JLabel afterSplitsLabel = new JLabel(htmlLabel("After Splits: ", GpFormat.compact(afterSplits)));
			afterSplitsLabel.setToolTipText("After your uniques' splits (less GE tax on split items) and your shares of teammates' uniques");
			stats.add(afterSplitsLabel);
		}
		detailPanel.add(createStatsPanel(stats.toArray(new JLabel[0])));

		if (!loot.isEmpty())
		{
			detailPanel.add(sectionDivider());
			List<Integer> itemIds = new ArrayList<>(loot.getQuantities().keySet());
			itemIds.sort((a, b) -> Double.compare(loot.getValues().get(b), loot.getValues().get(a)));
			JPanel lootGrid = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));
			lootGrid.setOpaque(false);
			for (int itemId : itemIds)
			{
				int quantity = loot.getQuantities().get(itemId);
				JLabel itemLabel = new JLabel();
				itemLabel.setHorizontalAlignment(SwingConstants.CENTER);
				itemLabel.setToolTipText(buildLootTooltip(itemId, quantity, loot.averagePrice(itemId), loot.getValues().get(itemId)));
				itemManager.getImage(itemId, quantity, quantity > 1).addTo(itemLabel);

				JPanel slot = new JPanel(new BorderLayout());
				slot.setBackground(ColorScheme.DARKER_GRAY_COLOR);
				slot.setBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)));
				slot.setPreferredSize(new Dimension(40, 40));
				slot.add(itemLabel, BorderLayout.CENTER);
				lootGrid.add(slot);
			}
			detailPanel.add(lootGrid);
		}

		addLootSummarySection(detailPanel, "Minion Loot", "Minion Kills", summary.getMinionLoot());
		addLootSummarySection(detailPanel, "Perfect Kill Bonus", "Perfect Kills", summary.getPerfectBonus());
		addLootSummarySection(detailPanel, "Cache Loot", "Caches Opened", summary.getCacheLoot());
		addLootSummarySection(detailPanel, "Supplies", "Supply Drops", summary.getSupplies());
		return detailPanel;
	}

	private void addLootSummarySection(JPanel detailPanel, String title, String countKey, LootSummary.Section section)
	{
		if (section.isEmpty())
		{
			return;
		}
		detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
		detailPanel.add(buildExtraLootSection(title, section.getQuantities(), countKey, section.getCount(), "Total GP",
			section::averagePrice));
	}

	/** One label per value tier in its own colour, then "Pet" in gold, when highlighting is on. */
	private void refreshHistoryLegend()
	{
		historyLegendPanel.removeAll();
		if (!config.highlightHistoryByValue())
		{
			historyLegendPanel.setVisible(false);
			return;
		}

		List<Integer> tiers = new ArrayList<>();
		for (int tier = 1; tier <= HISTORY_VALUE_TIERS; tier++)
		{
			if (GpValue.parse(historyTierValue(tier)) != GpValue.INVALID)
			{
				tiers.add(tier);
			}
		}
		tiers.sort(Comparator.comparingLong(tier -> GpValue.parse(historyTierValue(tier))));
		for (int tier : tiers)
		{
			// Values can be typed in full ("3000000"), which wouldn't fit the key.
			String value = GpFormat.shorthand(GpValue.parse(historyTierValue(tier)));
			historyLegendPanel.add(legendLabel(value + "+", historyTierColor(tier)));
		}
		historyLegendPanel.add(legendLabel("Pet", PET_GOLD));
		historyLegendPanel.setToolTipText("<html>Row colours: the highest tier a session's loot reaches, counting only your share of any unique you split. A fade into gold means a pet dropped."
			+ "<br>A fade into a tier's colour means your share of a teammate's unique reached it.</html>");
		historyLegendPanel.setVisible(true);
		historyLegendPanel.revalidate();
	}

	private static JLabel legendLabel(String text, Color color)
	{
		JLabel label = new JLabel(text, SwingConstants.CENTER);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		return label;
	}

	private JPanel buildHistoryHeaderRow()
	{
		JPanel header = new JPanel()
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
		header.setOpaque(false);
		header.setBorder(new EmptyBorder(0, 0, 4, 0));

		for (JComboBox<String> combo : Arrays.asList(historyBossFilter, historySortOrder, historyUniquesFilter))
		{
			styleComboBox(combo);
		}
		historyBossFilter.setToolTipText("Show one boss's sessions, or every raid's");
		historySortOrder.setToolTipText("Newest first groups sessions by day");
		historyUniquesFilter.setToolTipText("<html>My uniques: sessions where you got a pet, a raid cosmetic or similar rare drop, or a drop worth 1m+ each"
			+ "<br>Any uniques: those, and sessions where a teammate's unique was split with you</html>");
		historyBossFilter.addActionListener(e ->
		{
			if (!updatingHistoryFilters)
			{
				refreshHistoryPanel();
			}
		});
		historySortOrder.addActionListener(e -> refreshHistoryPanel());
		historyUniquesFilter.addActionListener(e -> refreshHistoryPanel());

		JPanel filterRow = new JPanel(new GridLayout(1, 2, 4, 0));
		filterRow.setOpaque(false);
		filterRow.add(historyBossFilter);
		filterRow.add(historySortOrder);

		styleButton(historyCollapseAllButton);
		historyCollapseAllButton.setFont(FontManager.getRunescapeSmallFont());
		historyCollapseAllButton.setToolTipText("Collapse all expanded sessions");
		historyCollapseAllButton.addActionListener(e ->
		{
			expandedHistoryEntryIds.clear();
			lastRenderedHistoryVersion = -1;
			refreshHistoryPanel();
		});

		JPanel buttonRow = new JPanel(new GridLayout(1, 2, 4, 0));
		buttonRow.setOpaque(false);
		buttonRow.add(historyUniquesFilter);
		buttonRow.add(historyCollapseAllButton);

		historyLegendPanel.setOpaque(false);
		historyLegendPanel.setBorder(new EmptyBorder(4, 0, 0, 0));

		header.add(filterRow);
		header.add(Box.createRigidArea(new Dimension(0, 4)));
		header.add(buttonRow);
		header.add(historyLegendPanel);
		return header;
	}

	/** A boss's icon shrunk to fit a History row. */
	private JLabel smallBossIcon(Boss boss)
	{
		JLabel label = new JLabel();
		label.setBorder(new EmptyBorder(0, 4, 0, 2));
		AsyncBufferedImage image = itemManager.getImage(boss.getIconItemId());
		Runnable apply = () -> label.setIcon(new ImageIcon(ImageUtil.resizeImage(image, 18, 16)));
		image.onLoaded(apply);
		apply.run();
		return label;
	}

	private JPanel buildHistoryEntryPanel(SessionHistoryEntry entry)
	{
		JPanel entryPanel = new JPanel(new BorderLayout())
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		entryPanel.setBorder(new CompoundBorder(new EmptyBorder(0, 0, 4, 0), new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49))));
		entryPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);

		JPanel headerContainer = new JPanel(new BorderLayout());
		headerContainer.setOpaque(false);

		JPanel headerRow = new JPanel(new BorderLayout());
		headerRow.setOpaque(false);

		Map<Integer, Double> valueByItem = new LinkedHashMap<>();
		double totalGp = 0;
		for (Map.Entry<Integer, Integer> item : entry.getLootItemQuantities().entrySet())
		{
			double value = (double) historyPrice(entry, item.getKey()) * item.getValue();
			valueByItem.put(item.getKey(), value);
			totalGp += value;
		}

		// The kill count sits on the date line so longer boss names fit; the tooltip has both.
		String killsText = entry.getKillsThisSession() + (entry.getKillsThisSession() == 1 ? " kill" : " kills");
		JToggleButton expandButton = new JToggleButton(entry.getBossName());
		expandButton.setHorizontalAlignment(SwingConstants.LEFT);
		expandButton.setSelected(expandedHistoryEntryIds.contains(entry.getEndedAtEpochMilli()));

		// Coloured by what the player kept: a split unique counts only their share of it
		int valueTier = historyTierMet(totalGp - UniqueSplits.givenAway(entry.getLootItemQuantities(), entry.getUniqueSplits(),
			itemId -> historyPrice(entry, itemId)));
		Color valueColor = valueTier == 0 ? null : historyTierColor(valueTier);
		styleButton(expandButton, valueColor != null ? valueColor : Color.WHITE);
		// A teammate's unique isn't in the loot total, so the player's share of it fades in
		// separately, when it reaches a higher tier than the session's own loot.
		int splitTier = historyTierMet(UniqueSplits.teammateShares(entry.getTeammateUniques()));
		if (entry.isPetObtained())
		{
			expandButton.setText(gradientHtml(expandButton.getText(), valueColor != null ? valueColor : Color.WHITE, PET_GOLD));
		}
		else if (historyTierThreshold(splitTier) > historyTierThreshold(valueTier))
		{
			expandButton.setText(gradientHtml(expandButton.getText(), valueColor != null ? valueColor : Color.WHITE, historyTierColor(splitTier)));
		}
		String title = entry.getBossName() + " - " + killsText;
		String notableDrops = buildNotableDropsTooltip(entry);
		expandButton.setToolTipText(notableDrops == null ? title
			: notableDrops.replaceFirst("<html>", "<html>" + title + "<br><br>"));

		JButton deleteButton = new JButton("✕");
		deleteButton.setToolTipText("Delete this session");
		styleButton(deleteButton);
		deleteButton.setPreferredSize(new Dimension(28, deleteButton.getPreferredSize().height));
		deleteButton.addActionListener(e ->
		{
			int confirm = JOptionPane.showConfirmDialog(this,
				"Delete this session (" + entry.getBossName() + " - " + entry.getKillsThisSession() + " kills)? "
					+ "This cannot be undone.",
				"Delete Session", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
			if (confirm == JOptionPane.YES_OPTION)
			{
				historyManager.delete(entry);
				expandedHistoryEntryIds.remove(entry.getEndedAtEpochMilli());
				refreshHistoryPanel();
			}
		});

		JPanel eastControls = new JPanel(new BorderLayout(4, 0));
		eastControls.setOpaque(true);
		eastControls.setBackground(ColorScheme.DARK_GRAY_COLOR);
		if (entry.isOnSlayerTask())
		{
			JLabel slayerIconLabel = new JLabel(new ImageIcon(slayerIcon));
			slayerIconLabel.setToolTipText("This session was on a Slayer task");
			eastControls.add(slayerIconLabel, BorderLayout.WEST);
		}
		eastControls.add(deleteButton, BorderLayout.EAST);

		Boss rowBoss = Boss.byNameOrAlias(entry.getBossName());
		if (rowBoss != null)
		{
			headerRow.add(smallBossIcon(rowBoss), BorderLayout.WEST);
		}
		headerRow.add(expandButton, BorderLayout.CENTER);
		headerRow.add(eastControls, BorderLayout.EAST);

		String dateText = HISTORY_DATE_FORMAT.format(Instant.ofEpochMilli(entry.getEndedAtEpochMilli()));
		JLabel dateLabel = new JLabel(dateText + " · " + killsText);
		dateLabel.setFont(FontManager.getRunescapeSmallFont());
		dateLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		dateLabel.setBorder(new EmptyBorder(2, 8, 2, 8));

		headerContainer.add(headerRow, BorderLayout.NORTH);
		headerContainer.add(dateLabel, BorderLayout.SOUTH);

		// Built on first expand: most rows are never opened, and building every row's loot grid,
		// trips and sections up front made each History rebuild cost hundreds of components.
		JPanel detailHolder = new JPanel(new BorderLayout());
		detailHolder.setOpaque(false);
		double sessionGp = totalGp;
		Runnable buildDetails = () ->
		{
			if (detailHolder.getComponentCount() == 0)
			{
				detailHolder.add(buildHistoryDetailPanel(entry, valueByItem, sessionGp), BorderLayout.CENTER);
			}
		};
		if (expandButton.isSelected())
		{
			buildDetails.run();
		}
		detailHolder.setVisible(expandButton.isSelected());
		expandButton.addActionListener(e ->
		{
			boolean expanded = expandButton.isSelected();
			if (expanded)
			{
				buildDetails.run();
			}
			detailHolder.setVisible(expanded);
			if (expanded)
			{
				expandedHistoryEntryIds.add(entry.getEndedAtEpochMilli());
			}
			else
			{
				expandedHistoryEntryIds.remove(entry.getEndedAtEpochMilli());
			}
			historyViewPanel.revalidate();
			historyViewPanel.repaint();
		});

		entryPanel.add(headerContainer, BorderLayout.NORTH);
		entryPanel.add(detailHolder, BorderLayout.CENTER);
		return entryPanel;
	}

	/** An expanded History row: the session's stats, trips, loot and extra loot sections. */
	private JPanel buildHistoryDetailPanel(SessionHistoryEntry entry, Map<Integer, Double> valueByItem, double totalGp)
	{
		JPanel detailPanel = new JPanel();
		detailPanel.setLayout(new BoxLayout(detailPanel, BoxLayout.Y_AXIS));
		detailPanel.setOpaque(false);
		detailPanel.setBorder(new EmptyBorder(10, 8, 6, 8));

		JLabel kphStatLabel = new JLabel(htmlLabel("KPH: ", TimeFormat.kph(entry.getKillsPerHour(), config.kphMethod())));
		JLabel sessionTimeStatLabel = new JLabel(htmlLabel("Session Time: ", TimeFormat.minutesSeconds(entry.getSessionDurationSeconds())));
		JLabel avgKillStatLabel = new JLabel(htmlLabel("Average Kill: ", TimeFormat.minutesSeconds(entry.getAverageKillTimeSeconds())));
		JLabel fastestKillStatLabel = new JLabel(htmlLabel("Fastest Kill: ", TimeFormat.minutesSeconds(entry.getFastestKillSeconds())));
		JLabel idleTimeStatLabel = new JLabel(htmlLabel("Idle Time: ", TimeFormat.minutesSeconds(entry.getIdleSeconds())));
		Boss entryBoss = Boss.byName(entry.getBossName());
		boolean raid = entryBoss != null && entryBoss.isRaid();
		if (entryBoss != null && entryBoss.tracksTeamDeaths())
		{
			JLabel teamDeathsStatLabel = new JLabel(htmlLabel("Team Deaths: ", formatTeamDeaths(entry.getTeamDeaths(), entry.getOwnDeaths())));
			teamDeathsStatLabel.setToolTipText("Deaths across this session's clears; runs that wipe aren't counted");
			detailPanel.add(createStatsPanel(kphStatLabel, sessionTimeStatLabel, avgKillStatLabel, fastestKillStatLabel, idleTimeStatLabel,
				teamDeathsStatLabel));
		}
		else
		{
			detailPanel.add(createStatsPanel(kphStatLabel, sessionTimeStatLabel, avgKillStatLabel, fastestKillStatLabel, idleTimeStatLabel));
		}
		detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));

		if (entry.getTrips() != null && !entry.getTrips().isEmpty())
		{
			detailPanel.add(buildTripsSection(entry, entry.getTrips()));
			detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
		}

		if (!entry.getLootItemQuantities().isEmpty())
		{
			List<Integer> sortedItemIds = new ArrayList<>(valueByItem.keySet());
			sortedItemIds.sort((a, b) -> Double.compare(valueByItem.get(b), valueByItem.get(a)));
			int kills = entry.getKillsThisSession();

			JPanel lootSection = new JPanel();
			lootSection.setLayout(new BoxLayout(lootSection, BoxLayout.Y_AXIS));
			lootSection.setOpaque(false);
			lootSection.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, new Color(49, 49, 49)), new EmptyBorder(8, 0, 0, 0)));

			JPanel lootStatsRow = new JPanel(new GridLayout(1, 2));
			lootStatsRow.setOpaque(false);
			JLabel gpPerKillLabel = new JLabel(htmlLabelStacked("GP/Kill", kills > 0 ? GpFormat.exact(totalGp / kills) : "N/A", "left"));
			JLabel totalGpLabel = new JLabel(htmlLabelStacked("Total GP", GpFormat.exact(totalGp), "right"));
			gpPerKillLabel.setFont(FontManager.getRunescapeSmallFont());
			totalGpLabel.setFont(FontManager.getRunescapeSmallFont());
			gpPerKillLabel.setHorizontalAlignment(SwingConstants.LEFT);
			totalGpLabel.setHorizontalAlignment(SwingConstants.RIGHT);
			lootStatsRow.add(gpPerKillLabel);
			lootStatsRow.add(totalGpLabel);
			lootSection.add(lootStatsRow);
			if (raid && hasUniques(entryBoss, entry.getLootItemQuantities(), itemId -> historyPrice(entry, itemId), entry.getTeammateUniques()))
			{
				double afterSplits = UniqueSplits.afterSplits(totalGp, entry.getLootItemQuantities(), entry.getUniqueSplits(),
					entry.getTeammateUniques(), itemId -> historyPrice(entry, itemId));
				JPanel splitStatsRow = new JPanel(new GridLayout(1, 2));
				splitStatsRow.setOpaque(false);
				splitStatsRow.setBorder(new EmptyBorder(4, 0, 0, 0));
				splitStatsRow.setToolTipText("After your uniques' splits (less GE tax on split items) and your shares of teammates' uniques");
				JLabel splitGpPerKillLabel = new JLabel(htmlLabelStacked("Split GP/Kill", kills > 0 ? GpFormat.exact(afterSplits / kills) : "N/A", "left"));
				JLabel afterSplitsLabel = new JLabel(htmlLabelStacked("After Splits", GpFormat.exact(afterSplits), "right"));
				splitGpPerKillLabel.setFont(FontManager.getRunescapeSmallFont());
				afterSplitsLabel.setFont(FontManager.getRunescapeSmallFont());
				splitGpPerKillLabel.setHorizontalAlignment(SwingConstants.LEFT);
				afterSplitsLabel.setHorizontalAlignment(SwingConstants.RIGHT);
				splitStatsRow.add(splitGpPerKillLabel);
				splitStatsRow.add(afterSplitsLabel);
				lootSection.add(splitStatsRow);
			}
			lootSection.add(Box.createRigidArea(new Dimension(0, 10)));

			JPanel lootGrid = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));
			lootGrid.setOpaque(false);
			for (int itemId : sortedItemIds)
			{
				int quantity = entry.getLootItemQuantities().get(itemId);
				JLabel itemLabel = new JLabel();
				itemLabel.setHorizontalAlignment(SwingConstants.CENTER);
				long unitPrice = historyPrice(entry, itemId);
				itemLabel.setToolTipText(buildLootTooltip(itemId, quantity, unitPrice, valueByItem.get(itemId)));
				itemManager.getImage(itemId, quantity, quantity > 1).addTo(itemLabel);
				if (raid && NotableDrops.isNotable(entryBoss, itemId, unitPrice))
				{
					JPopupMenu menu = new JPopupMenu();
					addSplitControls(itemLabel, menu, itemId, quantity, unitPrice, entry.getUniqueSplits(), splits ->
						saveHistoryEdit(entry, saved -> saved.setUniqueSplits(splits)));
					itemLabel.setComponentPopupMenu(menu);
				}

				JPanel slot = new JPanel(new BorderLayout());
				slot.setBackground(ColorScheme.DARKER_GRAY_COLOR);
				slot.setBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)));
				slot.setPreferredSize(new Dimension(40, 40));
				slot.add(itemLabel, BorderLayout.CENTER);
				lootGrid.add(slot);
			}
			lootSection.add(lootGrid);
			detailPanel.add(lootSection);
		}

		if (entry.getMinionLootItemQuantities() != null && !entry.getMinionLootItemQuantities().isEmpty())
		{
			detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
			detailPanel.add(buildHistoryExtraSection(entry, entry.getMinionLootItemQuantities(),
				"Minion Kills", entry.getMinionKills(), "Minion GP"));
		}
		if (entry.getPerfectBonusItemQuantities() != null && !entry.getPerfectBonusItemQuantities().isEmpty())
		{
			detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
			detailPanel.add(buildHistoryExtraSection(entry, entry.getPerfectBonusItemQuantities(),
				"Perfect Kills", entry.getPerfectKills(), "Bonus GP"));
		}
		if (entry.getCacheLootItemQuantities() != null && !entry.getCacheLootItemQuantities().isEmpty())
		{
			detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
			detailPanel.add(buildHistoryExtraSection(entry, entry.getCacheLootItemQuantities(),
				"Caches Opened", entry.getCachesOpened(), "Cache GP"));
		}
		if (entry.getSupplyItemQuantities() != null && !entry.getSupplyItemQuantities().isEmpty())
		{
			detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
			detailPanel.add(buildHistoryExtraSection(entry, entry.getSupplyItemQuantities(),
				"Supply Drops", entry.getSupplyDrops(), "Supplies GP"));
		}
		if (raid)
		{
			detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
			detailPanel.add(buildTeammateUniquesSection(entryBoss, entry.getTeammateUniques(), true, uniques ->
				saveHistoryEdit(entry, saved -> saved.setTeammateUniques(uniques))));
		}

		detailPanel.add(Box.createRigidArea(new Dimension(0, 8)));
		detailPanel.add(buildHistoryNotesSection(entry));

		return detailPanel;
	}

	/** Saves a change to a saved session and redraws the rows and search that show it. */
	private void saveHistoryEdit(SessionHistoryEntry entry, Consumer<SessionHistoryEntry> change)
	{
		historyManager.edit(entry, change);
		refreshHistoryPanel();
		refreshSearchPanel();
	}

	/** A saved session's notes, if any, and the button that adds or edits them. */
	private JPanel buildHistoryNotesSection(SessionHistoryEntry entry)
	{
		String notes = entry.getNotes() == null ? "" : entry.getNotes();

		JPanel section = new JPanel(new BorderLayout(0, 6));
		section.setOpaque(false);
		section.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, new Color(49, 49, 49)), new EmptyBorder(8, 0, 0, 0)));

		if (!notes.isEmpty())
		{
			section.add(notesLabel(notes), BorderLayout.CENTER);
		}

		JButton editButton = new JButton(notes.isEmpty() ? "Add Notes" : "Edit Notes");
		styleButton(editButton);
		editButton.addActionListener(e ->
		{
			String edited = editNotes(entry.getBossName(), notes);
			if (edited != null && !edited.equals(notes))
			{
				saveHistoryEdit(entry, saved -> saved.setNotes(edited));
			}
		});
		JPanel buttonWrapper = new JPanel(new GridLayout(1, 1));
		buttonWrapper.setOpaque(false);
		buttonWrapper.add(editButton);
		section.add(buttonWrapper, BorderLayout.SOUTH);
		return section;
	}

	/**
	 * A saved session's minion drops or perfect-kill bonus, laid out like its loot section: kills
	 * and total value, then the items, highest value first.
	 */
	private JPanel buildHistoryExtraSection(SessionHistoryEntry entry, Map<Integer, Integer> extraLoot, String killsKey,
		int kills, String gpKey)
	{
		return buildExtraLootSection(null, extraLoot, killsKey, kills, gpKey, itemId -> historyPrice(entry, itemId));
	}

	/**
	 * A loot section under a boss's own grid, for History and the boss search: an optional title,
	 * then its count and value, then its grid.
	 *
	 * @param price what one of an item is worth here: a saved session's price, or today's
	 */
	private JPanel buildExtraLootSection(String title, Map<Integer, Integer> extraLoot, String killsKey, int kills,
		String gpKey, IntToLongFunction price)
	{
		return buildExtraLootSection(title, extraLoot, killsKey, kills, gpKey,
			(itemId, quantity) -> (double) price.applyAsLong(itemId) * quantity, false);
	}

	/**
	 * @param itemValue what an item's quantity here is worth, given its ID and quantity
	 * @param showWorthNow whether those are values from when they dropped, so today's worth is
	 * added on hover
	 */
	private JPanel buildExtraLootSection(String title, Map<Integer, Integer> extraLoot, String killsKey, int kills,
		String gpKey, ToDoubleBiFunction<Integer, Integer> itemValue, boolean showWorthNow)
	{
		Map<Integer, Double> valueByItem = new LinkedHashMap<>();
		double totalGp = 0;
		double totalGpNow = 0;
		for (Map.Entry<Integer, Integer> item : extraLoot.entrySet())
		{
			double value = itemValue.applyAsDouble(item.getKey(), item.getValue());
			valueByItem.put(item.getKey(), value);
			totalGp += value;
			totalGpNow += (double) priceCache.getPrice(item.getKey()) * item.getValue();
		}
		List<Integer> sortedItemIds = new ArrayList<>(valueByItem.keySet());
		sortedItemIds.sort((a, b) -> Double.compare(valueByItem.get(b), valueByItem.get(a)));

		JPanel section = new JPanel();
		section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
		section.setOpaque(false);
		section.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, new Color(49, 49, 49)), new EmptyBorder(8, 0, 0, 0)));

		if (title != null)
		{
			JLabel titleLabel = new JLabel(title);
			titleLabel.setFont(FontManager.getRunescapeSmallFont());
			titleLabel.setForeground(Color.WHITE);
			// A full-width row, so the title sits flush left like the stats beneath it.
			JPanel titleRow = new JPanel(new BorderLayout());
			titleRow.setOpaque(false);
			titleRow.setBorder(new EmptyBorder(0, 0, 4, 0));
			titleRow.add(titleLabel, BorderLayout.WEST);
			section.add(titleRow);
		}

		JPanel statsRow = new JPanel(new GridLayout(1, 2));
		statsRow.setOpaque(false);
		JLabel killsLabel = new JLabel(htmlLabelStacked(killsKey, String.valueOf(kills), "left"));
		JLabel totalGpLabel = new JLabel(htmlLabelStacked(gpKey, GpFormat.exact(totalGp), "right"));
		if (showWorthNow)
		{
			totalGpLabel.setToolTipText(earnedTooltip(null, totalGpNow));
		}
		killsLabel.setFont(FontManager.getRunescapeSmallFont());
		totalGpLabel.setFont(FontManager.getRunescapeSmallFont());
		killsLabel.setHorizontalAlignment(SwingConstants.LEFT);
		totalGpLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		statsRow.add(killsLabel);
		statsRow.add(totalGpLabel);
		section.add(statsRow);
		section.add(Box.createRigidArea(new Dimension(0, 10)));

		JPanel grid = new JPanel(new GridLayout(0, LOOT_GRID_COLUMNS, 2, 2));
		grid.setOpaque(false);
		for (int itemId : sortedItemIds)
		{
			int quantity = extraLoot.get(itemId);
			JLabel itemLabel = new JLabel();
			itemLabel.setHorizontalAlignment(SwingConstants.CENTER);
			double value = valueByItem.get(itemId);
			itemLabel.setToolTipText(buildLootTooltip(itemId, quantity, Math.round(value / quantity), value, showWorthNow));
			itemManager.getImage(itemId, quantity, quantity > 1).addTo(itemLabel);

			JPanel slot = new JPanel(new BorderLayout());
			slot.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			slot.setBorder(new MatteBorder(1, 1, 1, 1, new Color(49, 49, 49)));
			slot.setPreferredSize(new Dimension(40, 40));
			slot.add(itemLabel, BorderLayout.CENTER);
			grid.add(slot);
		}
		section.add(grid);
		return section;
	}

	/**
	 * One two-line row per trip: kills and duration on top, loot value and how it ended beneath.
	 * Per-trip loot grids are left out; nested expandable rows don't fit the panel's width.
	 */
	private JPanel buildTripsSection(SessionHistoryEntry entry, List<Trip> trips)
	{
		// Fill the row's width like createStatsPanel does; at its preferred width BoxLayout would
		// centre it and narrow its labels enough to wrap.
		JPanel section = new JPanel()
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
		section.setOpaque(false);
		section.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, new Color(49, 49, 49)), new EmptyBorder(8, 0, 0, 0)));
		// Set explicitly: left unset, a BoxLayout panel takes its alignment from its children,
		// which are all left-aligned below. The detail panel would then line this section's left
		// edge up with its centre-aligned siblings' centres, starting it halfway across the row.
		section.setAlignmentX(Component.CENTER_ALIGNMENT);

		// Within the section, BoxLayout positions each child by its own alignment, and JLabel
		// defaults to centre, so every child is set left explicitly.
		JLabel header = new JLabel(htmlLabel("Trips: ", String.valueOf(trips.size())));
		header.setAlignmentX(Component.LEFT_ALIGNMENT);
		section.add(header);

		Component gap = Box.createRigidArea(new Dimension(0, 4));
		((JComponent) gap).setAlignmentX(Component.LEFT_ALIGNMENT);
		section.add(gap);

		// Two plain labels per trip rather than one HTML label with a <br>, which can size itself
		// narrower than its text and wrap.
		for (int i = 0; i < trips.size(); i++)
		{
			Trip trip = trips.get(i);

			JLabel summary = new JLabel(formatTripSummary(i + 1, trip));
			summary.setFont(FontManager.getRunescapeSmallFont());
			summary.setForeground(Color.WHITE);
			summary.setBorder(new EmptyBorder(4, 0, 0, 0));
			summary.setAlignmentX(Component.LEFT_ALIGNMENT);
			section.add(summary);

			JLabel outcome = new JLabel(formatTripOutcome(entry, trip));
			outcome.setFont(FontManager.getRunescapeSmallFont());
			outcome.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			outcome.setAlignmentX(Component.LEFT_ALIGNMENT);
			section.add(outcome);
		}
		return section;
	}

	private static String formatTripSummary(int number, Trip trip)
	{
		String duration = trip.getEndedAtEpochMilli() > 0
			? TimeFormat.minutesSeconds((int) ((trip.getEndedAtEpochMilli() - trip.getStartedAtEpochMilli()) / 1000))
			: "?";
		return "#" + number + " · " + trip.getKills() + (trip.getKills() == 1 ? " kill" : " kills") + " · " + duration;
	}

	private String formatTripOutcome(SessionHistoryEntry entry, Trip trip)
	{
		double gp = 0;
		for (Map.Entry<Integer, Integer> item : trip.getLootItemQuantities().entrySet())
		{
			gp += (double) historyPrice(entry, item.getKey()) * item.getValue();
		}
		return GpFormat.abbreviated(gp) + " · " + describeEndReason(trip.getEndReason());
	}

	private static String describeEndReason(TripEndReason reason)
	{
		if (reason == null)
		{
			return "Unfinished";
		}
		switch (reason)
		{
			case DEATH:
				return "Died";
			case BANKED:
				return "Banked";
			case LEFT_AREA:
				return "Left area";
			default:
				return "Session ended";
		}
	}

	private static String htmlLabel(String key, String value)
	{
		return String.format(HTML_LABEL_TEMPLATE, ColorUtil.toHexColor(ColorScheme.LIGHT_GRAY_COLOR), key, value);
	}

	private static String htmlLabelStacked(String key, String value)
	{
		return htmlLabelStacked(key, value, "center");
	}

	private static String htmlLabelStacked(String key, String value, String align)
	{
		return String.format(HTML_LABEL_STACKED_TEMPLATE, ColorUtil.toHexColor(ColorScheme.LIGHT_GRAY_COLOR), align, key, value);
	}
}
