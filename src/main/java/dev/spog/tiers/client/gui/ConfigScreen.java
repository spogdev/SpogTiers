package dev.spog.tiers.client.gui;

import dev.spog.spore.ui.screen.SporeConfigScreen;
import dev.spog.spore.ui.screen.SporeTab;
import dev.spog.spore.ui.screen.Zone;
import dev.spog.spore.ui.theme.SporeDraw;
import dev.spog.spore.ui.theme.SporeTheme;
import dev.spog.spore.ui.widget.SporeButton;
import dev.spog.spore.ui.widget.SporeDropdown;
import dev.spog.spore.ui.widget.SporeSlider;
import dev.spog.spore.ui.widget.SporeTextBox;
import dev.spog.tiers.SpogTiers;
import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.client.TierPeek;
import dev.spog.tiers.compat.NametagTweaks;
import dev.spog.tiers.config.SpogTiersConfig;
import dev.spog.tiers.data.Gamemode;
import dev.spog.tiers.data.Tier;
import dev.spog.tiers.data.TierList;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen settings, built on the shared SporeUI config screen.
 *
 * <p>Five of the six tabs are plain lists of settings, which the library
 * draws: this class only says what rows they hold. The sixth is the nametag
 * editor, which is an editor rather than a list -- it fills the body with
 * panels of its own, scrolls inside one of them, and takes keys and drags --
 * so it is a bare tab and keeps all of its own code.
 */
public class ConfigScreen extends SporeConfigScreen<ConfigScreen.Tab> {
	/** The logo drawn beside a tierlist's name. */
	private static final int LOGO_SIZE = 14;
	/**
	 * The space between the tabs and the tag editor's panels.
	 *
	 * <p>CARD_PADDING, which is how far a framed tab's first row sits below
	 * the top of its panel, so the editor's panels start at the same depth
	 * the content of every other tab does rather than up against the tabs.
	 */
	private static final int TAG_EDITOR_GAP = SporeTheme.CARD_PADDING;

	/** Where a pointer hidden by an open list is reported to what lies beneath it. */
	private static final int OFF_SCREEN = -100_000;

	public enum Tab implements SporeTab {
		// The constants keep their old names: they are referred to all over
		// this class and in the layout code, and renaming them would be a
		// large diff that says nothing. Only the titles are what anyone sees.
		GENERAL("Profiles"),
		NAMETAG("Tier Tagger"),
		TIER_PEEK("Tier Peek"),
		TIER_LISTS("Tiers"),
		TAB("Tab"),
		TOASTS("Toasts"),
		INTEGRATIONS("Integrations");

		private final String title;

		Tab(String title) {
			this.title = title;
		}

		@Override
		public String title() {
			return title;
		}
	}

	private SporeDropdown<SpogTiersConfig.SortOrder> sortOrder;
	private SporeDropdown<SpogTiersConfig.TooltipStyle> tooltipStyle;

	/** Tiers tab: which palette the HT/MT/LT colours come from. */
	private SporeDropdown<SpogTiersConfig.TierPalette> tierPalette;

	/** Tab tab: how players are ordered, and how ties are broken. */
	private SporeDropdown<SpogTiersConfig.TabSort> tabPrimary;
	private SporeDropdown<SpogTiersConfig.TabSort> tabSecondary;

	/** Tab tab: the player count above which sorting is left alone. */
	private SporeDropdown<Integer> tabLimit;

	/** Tier Peek tab: where it shows, and what its rows above heads sit on. */
	private SporeDropdown<SpogTiersConfig.TierPeekDisplay> peekDisplay;
	private SporeDropdown<SpogTiersConfig.TierPeekBackground> peekBackground;
	private SporeDropdown<SpogTiersConfig.TierPeekPosition> peekPosition;

	/**
	 * Tier Peek tab: filters the gamemode list as it is typed in.
	 *
	 * <p>The query is kept apart from the box, which is rebuilt whenever the
	 * window is resized, so a search survives that.
	 */
	private SporeTextBox tierSearch;
	private String tierQuery = "";
	/** The Tier Peek heading's span, which its switches are centred under. */
	private int peekLeft;
	private int peekRight;
	/** The tierlists whose gamemodes are unfolded on the Tiers tab. */
	private final java.util.Set<TierList> expanded = java.util.EnumSet.noneOf(TierList.class);

	/** The nametag tab, which is its own editor rather than a list of rows. */
	private final TagEditor tagEditor = new TagEditor(
			Minecraft.getInstance().font, null);

	{
	}

	/** The gap between the footer's link buttons, and between the last one and Done. */
	private static final int LINK_GAP = 4;

	/** The buttons beside Done that open the mod's pages elsewhere. */
	private List<LinkButton> links = List.of();

	public ConfigScreen(Screen parent) {
		super(parent, Component.literal("SpogTiers"), Tab.values(), Tab.GENERAL);
	}

	private SpogTiersConfig config() {
		return SpogTiersClient.config();
	}

	@Override
	protected void init() {
		super.init();

		SpogTiersConfig config = config();

		tabPrimary = new SporeDropdown<>(value -> {
			config.tabPrimarySort = value;
			config.save();
		});
		tabSecondary = new SporeDropdown<>(value -> {
			config.tabSecondarySort = value;
			config.save();
		});
		tabLimit = new SporeDropdown<>(value -> {
			config.tabSortLimit = value;
			config.save();
		});
		sortOrder = new SporeDropdown<>(value -> {
			config.sortOrder = value;
			config.save();
		});
		tooltipStyle = new SporeDropdown<>(value -> {
			config.tooltipStyle = value;
			config.save();
		});
		tierPalette = new SporeDropdown<>(value -> {
			config.tierPalette = value;
			config.save();
		});
		peekDisplay = new SporeDropdown<>(value -> {
			config.tierPeekDisplay = value;
			config.save();
		});
		peekBackground = new SporeDropdown<>(value -> {
			config.tierPeekWorldBackground = value;
			config.save();
		});
		peekPosition = new SporeDropdown<>(value -> {
			config.tierPeekWorldPosition = value;
			config.save();
		});
		tierSearch = register(new SporeTextBox(font, SporeTheme.CONTROL_W,
				Component.literal("Search"), value -> tierQuery = value));
		tierSearch.setHint(Component.literal("Search gamemodes"));
		tierSearch.setValue(tierQuery);

		// Beside Done, which is the first of the library's buttons.
		SporeButton done = children().stream().filter(SporeButton.class::isInstance)
				.map(SporeButton.class::cast).findFirst().orElseThrow();
		int step = LINK_GAP + LinkButton.SIZE;
		int left = done.getX() - 3 * step;
		links = List.of(
				new LinkButton(left, done.getY(), "discord", "Join Discord Server \ue7a1",
						"https://discord.com/invite/3sdSqVqPwq"),
				new LinkButton(left + step, done.getY(), "modrinth", "Open Modrinth Page \ue7a1",
						"https://modrinth.com/mod/spogtiers"),
				new LinkButton(left + 2 * step, done.getY(), "kofi", "Donate \ue7a1",
						"https://ko-fi.com/spogdev"));
		links.forEach(this::addRenderableWidget);
	}

	/** Changing tabs slides the old page off and the new one on. */
	@Override
	protected boolean slidesBetweenTabs() {
		return true;
	}

	/**
	 * The editor lays out three panels of its own, and the right-hand one
	 * scrolls on its own, so it draws its own inside; but inside the page's
	 * frame, so the open tab leads into a page like every other tab's
	 * rather than onto panels floating under the tab row.
	 */
	@Override
	protected BodyStyle bodyStyle(Tab tab) {
		return tab == Tab.NAMETAG ? BodyStyle.BOXED : BodyStyle.FRAMED;
	}

	@Override
	protected void onTabChanged(Tab tab) {
		if (tab == Tab.NAMETAG) {
			// A fresh working copy each time the tab is entered, so Cancel
			// undoes this visit rather than every visit since the screen was
			// opened.
			tagEditor.open();
		}
		tagEditor.closeDropdowns();
	}

	/**
	 * Switches tabs from a client gametest.
	 *
	 * <p>The tab strip is drawn rather than being widgets, so a test has no
	 * button to press: the zones that take the clicks only exist while a frame
	 * is being painted. This is the same switch a click performs.
	 *
	 * @param tab the tab to show
	 */
	public void openTabForTest(Tab tab) {
		setActiveTab(tab);
	}

	/** Unfolds a tierlist's gamemodes on the Tiers tab, for the client game test. */
	public void expandForTest(TierList list) {
		expanded.add(list);
	}

	/** Types into the Tiers tab's search, for the client game test. */
	public void searchForTest(String query) {
		tierSearch.setValue(query);
		tierQuery = query;
	}

	@Override
	protected void drawTab(Body body, Tab tab) {
		switch (tab) {
			case GENERAL -> drawGeneral(body);
			case TAB -> drawTabList(body);
			case TIER_LISTS -> drawTierLists(body);
			case TIER_PEEK -> drawTierPeek(body);
			case TOASTS -> drawToasts(body);
			case INTEGRATIONS -> drawIntegrations(body);
			// Drawn by drawBareTab instead: it is a bare tab.
			case NAMETAG -> {
			}
		}
	}

	@Override
	protected void drawBareTab(GuiGraphicsExtractor graphics, Tab tab, int left, int top,
			int right, int bottom, int mouseX, int mouseY) {
		// A pointer over an open list is over that list only, so nothing the
		// list covers lights up or explains itself under it. The lists are
		// where the last frame drew them, which is where they still are.
		for (Dropdown<?> dropdown : tagEditor.dropdowns()) {
			if (dropdown.isOverList(font, mouseX, mouseY)) {
				mouseX = OFF_SCREEN;
				mouseY = OFF_SCREEN;
				break;
			}
		}
		// Inside the page's own frame, padded off it on every side the way the
		// settings tabs' rows are.
		tagEditor.draw(graphics, left + TAG_EDITOR_GAP, top + TAG_EDITOR_GAP,
				right - TAG_EDITOR_GAP, bottom, mouseX, mouseY);
	}

	/** The Toasts tab: which of SpogTiers' toasts are shown. */
	private void drawToasts(Body body) {
		SpogTiersConfig config = config();

		body.section("Shown Toasts");

		body.toggle("Update Toast", config.updateToast,
				"Show a toast when a newer SpogTiers is out for this Minecraft "
						+ "version",
				value -> {
					config.updateToast = value;
					config.save();
				});

		body.toggle("Copy Toast", config.copyToast,
				"Show a toast when the profile copies a name, a Discord handle, "
						+ "the profile image or a skin file",
				value -> {
					config.copyToast = value;
					config.save();
				});
	}

	/**
	 * The Profiles tab: how a profile is ordered, then what it shows.
	 *
	 * <p>Two sections. General holds the settings that are about presentation
	 * rather than content; everything that turns a part of the profile on or
	 * off is a Toggle Elements row, which is a long list and reads better
	 * under its own heading than appended to a section about sorting.
	 */
	private void drawGeneral(Body body) {
		SpogTiersConfig config = config();

		body.section("General");

		sortOrder.setEnumEntries(SpogTiersConfig.SortOrder.values(),
				SpogTiersConfig.SortOrder::title);
		body.dropdown("Sorting", sortOrder, config.sortOrder,
				"How the rows inside each tierlist card are ordered");

		tooltipStyle.setEnumEntries(SpogTiersConfig.TooltipStyle.values(),
				SpogTiersConfig.TooltipStyle::title);
		body.dropdown("Tooltip Style", tooltipStyle, config.tooltipStyle,
				"Unlocked tooltips follow the pointer; Locked ones stay pinned "
						+ "to what they describe, with a tier's on the side chosen");

		body.section("Toggle Elements");

		body.toggle("Show HQ Placements", config.showPlacements,
				"If placement rounds should be shown in the tier viewer",
				value -> {
					config.showPlacements = value;
					config.save();
				});

		body.toggle("Show Peak Tiers", config.showPeakTiers,
				"Show the peak tier a player has held",
				value -> {
					config.showPeakTiers = value;
					config.save();
				});

		body.toggle("Show Retired", config.showRetired,
				"Show retired ranks as retired, rather than as the plain tier",
				value -> {
					config.showRetired = value;
					config.save();
				});

		body.toggle("Show Discord", config.showDiscord,
				"Show a player's linked Discord account on their profile",
				value -> {
					config.showDiscord = value;
					config.save();
				});

		body.toggle("Show Skin Selector", config.showSkinSelector,
				"Show the row of past skins under the model",
				value -> {
					config.showSkinSelector = value;
					config.save();
				});
		body.toggle("Show Copy Button", config.showCopyButton,
				"Offer the copy-as-image button on a profile; Close takes its "
						+ "place when it is off",
				value -> {
					config.showCopyButton = value;
					config.save();
				});
	}

	/**
	 * How the tab list is ordered.
	 *
	 * <p>Two sorts rather than one: the first decides a player's place, the
	 * second decides it between players the first leaves level -- a tier sort
	 * puts every HT1 together, and the secondary says in what order.
	 */
	private void drawTabList(Body body) {
		SpogTiersConfig config = config();

		body.section("Tab List Sorting");

		tabPrimary.setEnumEntries(SpogTiersConfig.TabSort.values(),
				SpogTiersConfig.TabSort::title);
		body.dropdown("Primary Sort", tabPrimary, config.tabPrimarySort,
				"What decides a player's place in the tab list");

		tabSecondary.setEnumEntries(SpogTiersConfig.TabSort.values(),
				SpogTiersConfig.TabSort::title);
		body.dropdown("Secondary Sort", tabSecondary, config.tabSecondarySort,
				"Fallback sorting tiebreaker");

		body.toggle("Sort Spectators", config.tabSortSpectators,
				"Sort spectators with everyone else, rather than leaving them "
						+ "at the end as vanilla does",
				value -> {
					config.tabSortSpectators = value;
					config.save();
				});

		body.toggle("Limit By Players", config.tabSortLimited,
				"Stop sorting once the tab list holds more names than the "
						+ "limit, where the order is mostly noise and the work is not",
				value -> {
					config.tabSortLimited = value;
					config.save();
				});

		// Only offered while the switch is on: a limit with nothing limiting
		// by it reads as a setting that does nothing.
		if (config.tabSortLimited) {
			List<SporeDropdown.Entry<Integer>> limits = new ArrayList<>();
			for (int value : SpogTiersConfig.TAB_SORT_LIMITS) {
				limits.add(new SporeDropdown.Entry<>(value, Integer.toString(value), null));
			}
			tabLimit.setEntries(limits);
			body.dropdown("Player Limit", tabLimit, config.tabSortLimit,
					"Sorting stops above this many names in the tab list, which "
							+ "vanilla caps at 80 however many players are online");
		}
	}

	/**
	 * The Tiers tab: the aura, then which lists are used and where.
	 *
	 * <p>The per-list rows are a grid rather than a list of rows with buttons
	 * on the end: two switches per list, under a heading each, so a column can
	 * be read down to see what every list does in one place.
	 */
	private void drawTierLists(Body body) {
		SpogTiersConfig config = config();

		body.section("Tiers");

		tierPalette.setEnumEntries(SpogTiersConfig.TierPalette.values(),
				SpogTiersConfig.TierPalette::title);
		// The row's y is taken before the dropdown advances it, so the sample
		// lands beside the control rather than under it, and level with the
		// row's label and the dropdown's own text. The dropdown ends at the
		// panel's right padding, so the sample sits on its left.
		int paletteY = body.controlLabelY();
		int sampleX = body.controlX() - 12 - paletteSampleWidth(body);
		body.dropdown("Tier Colors", tierPalette, config.tierPalette,
				"Which palette the tier colors are drawn from, everywhere in the mod");
		drawPaletteSample(body, config.tierPalette, sampleX, paletteY);

		body.section("Tierlists");

		body.textBox("Search", tierSearch, "Filter by tierlist or gamemode");

		// A heading over each column, Tiertagger, Profile and Tier Peek from
		// the left. Tier Peek's is wider than its column, so it ends where the
		// switches under it do rather than centred off the edge of the panel;
		// the other two are spaced back from it at an even pitch.
		Component peekHeading = Component.literal("Tier Peek");
		int peekWidth = body.font().width(peekHeading);
		int peekX = Math.min(body.columnX(2, COLUMNS) + (body.columnWidth() - peekWidth) / 2,
				body.switchX() + dev.spog.spore.ui.widget.SporeSwitch.WIDTH - peekWidth);
		peekLeft = peekX;
		peekRight = peekX + peekWidth;
		columnTitle(body, Component.literal("Tiertagger"), 0);
		columnTitle(body, Component.literal("Profile"), 1);
		body.graphics().text(body.font(), peekHeading, peekX, body.y(), SporeTheme.MUTED_COLOR);
		body.endHeadings();

		boolean searching = !tierQuery.isBlank();
		boolean any = false;
		for (TierList list : TierList.values()) {
			// Hole PvP is a row of its own below, not one of SubTiers' modes.
			List<TierPeek.Entry> modes = new ArrayList<>();
			for (Gamemode mode : list.gamemodes()) {
				TierPeek.Entry entry = new TierPeek.Entry(list, mode);
				if (mode != Gamemode.HOLE && (!searching || TierPeek.matches(entry, tierQuery))) {
					modes.add(entry);
				}
			}
			if (searching && modes.isEmpty()) {
				continue;
			}
			any = true;
			// A search opens every list it finds something in, so the
			// matches are on screen rather than folded away.
			boolean open = searching || expanded.contains(list);
			int listTop = body.y();
			drawTierListRow(body, config, list, open);
			if (open) {
				// Pulled up under a framed list, so the first gamemode's
				// highlight meets the line under the list's row the way the
				// last one meets the frame's foot, rather than leaving a gap.
				if (!searching) {
					body.advance(-FOLD_LIFT);
				}
				for (TierPeek.Entry entry : modes) {
					drawModeRow(body, config, entry);
				}
				// Framed only when opened by hand: a search opens every list
				// it finds something in, and a stack of frames around each
				// would be noise over what is already a filtered view.
				if (!searching) {
					drawFold(body, listTop, body.y());
				}
			}
		}

		if (!searching || TierPeek.matches(new TierPeek.Entry(TierList.SUBTIERS, Gamemode.HOLE), tierQuery)) {
			drawHolePvpRow(body, config);
			any = true;
		}
		if (!any) {
			body.label("No tierlists or gamemodes match");
		}
	}

	/** The switch columns on the Tierlists table: Tiertagger, Profile, Tier Peek. */
	private static final int COLUMNS = 3;
	/** The caret's column, ahead of a list's logo. */
	private static final int CARET_WIDTH = 10;
	/** How far a gamemode row sits in from its list's row. */
	private static final int MODE_INDENT = CARET_WIDTH + 12;

	/**
	 * One tierlist: a caret that folds its gamemodes in and out, its logo and
	 * name, and its three switches.
	 *
	 * <p>The switches stand alone: none of them turns another off. Each is
	 * the master for its column below it -- Tiertagger and Profile off take
	 * every gamemode's with them, and Tier Peek on shows the whole list.
	 */
	private void drawTierListRow(Body body, SpogTiersConfig config, TierList list, boolean open) {
		int rowY = body.y();
		if (body.rowHovered()) {
			body.highlightRow();
		}
		drawCaret(body, body.x() + 2, rowY + 2, open);
		body.graphics().blit(RenderPipelines.GUI_TEXTURED, logoOf(list),
				body.x() + CARET_WIDTH, rowY - 3, 0.0f, 0.0f,
				LOGO_SIZE, LOGO_SIZE, 64, 64, 64, 64);
		body.graphics().text(body.font(), Component.literal(list.displayName()),
				body.x() + CARET_WIDTH + LOGO_SIZE + 6, rowY,
				config.isFetched(list) ? SporeTheme.TITLE_COLOR : SporeTheme.MUTED_COLOR);
		// The name side of the row folds the list; the switches keep their
		// own targets, which start where the first column does.
		body.addZone(new Zone(body.x(), rowY - 4,
				columnCentre(body, 0) - body.columnWidth() / 2, rowY + 10, () -> {
			if (!expanded.remove(list)) {
				expanded.add(list);
			}
		}));

		columnSwitch(body, 0, config.isTagged(list), true, value -> {
			config.setTagged(list, value);
			config.save();
		});
		columnSwitch(body, 1, config.isEnabled(list), true, value -> {
			config.setEnabled(list, value);
			config.save();
		});
		columnSwitch(body, 2, config.isPeekedWhole(list), true, value -> {
			config.setPeekedWhole(list, value);
			config.save();
		});

		body.advance(SporeTheme.ROW_HEIGHT);
	}

	/**
	 * One gamemode under its list, with its own three switches.
	 *
	 * <p>Each goes grey where its list's switch decides for it: Tiertagger or
	 * Profile off on the list, or Tier Peek on. A grey switch still shows its
	 * own setting, which comes back when the list's switch does.
	 */
	private void drawModeRow(Body body, SpogTiersConfig config, TierPeek.Entry entry) {
		TierList list = entry.list();
		Gamemode mode = entry.mode();

		int rowY = body.y();
		if (body.rowHovered()) {
			body.highlightRow();
		}
		int x = body.x() + MODE_INDENT;
		body.graphics().blit(RenderPipelines.GUI_TEXTURED,
				modeIcon(list, mode),
				x, rowY - 3, 0.0f, 0.0f,
				LOGO_SIZE, LOGO_SIZE, 64, 64, 64, 64);
		body.graphics().text(body.font(), Component.literal(mode.displayName()),
				x + LOGO_SIZE + 6, rowY, SporeTheme.LABEL_COLOR);

		columnSwitch(body, 0, config.modeTagSwitch(list, mode), config.isTagged(list),
				value -> {
					config.setModeTagged(list, mode, value);
					config.save();
				});
		columnSwitch(body, 1, config.modeProfileSwitch(list, mode), config.isEnabled(list),
				value -> {
					config.setModeShown(list, mode, value);
					config.save();
				});
		boolean whole = config.isPeekedWhole(list);
		columnSwitch(body, 2, TierPeek.peeked(config, entry), !whole, value -> {
			config.setPeeked(list, mode, value);
			config.save();
		});

		body.advance(SporeTheme.ROW_HEIGHT);
	}

	/** The outline around an unfolded list's own row: the /tiers card border's colour, brighter. */
	private static final int FOLD_BORDER = 0xA0465263;
	/** The outline around its gamemodes, a shade darker, hanging off the first. */
	private static final int FOLD_INNER_BORDER = 0xA0343D4A;

	/**
	 * How much higher an unfolded list's gamemodes start: the gap between
	 * two rows' highlights, less the line drawn in it.
	 */
	private static final int FOLD_LIFT = 3;

	/**
	 * Frames an unfolded list: one outline round the list's row, and a
	 * darker one round its gamemodes that hangs off the first's bottom edge,
	 * the pair reading as a tab and the drawer it opened.
	 *
	 * <p>The row's frame is a whole rounded outline, like a button. The
	 * gamemodes' shares its bottom edge, and their rounded corners meet there,
	 * each curving into the other; the shared edge is drawn once.
	 *
	 * @param listY the list row's y
	 * @param endY the y after the last gamemode row
	 */
	private static void drawFold(Body body, int listY, int endY) {
		var graphics = body.graphics();
		// A pixel outside the row highlight's band all round, so the list's
		// frame closes round its highlight and the line under it is the
		// highlight's bottom edge.
		int left = body.x() - 5;
		int right = body.right() - SporeTheme.CARD_PADDING + 5;
		int top = listY - 6;
		int middle = listY + SporeTheme.SWITCH_H + 2;
		// Likewise round the last gamemode's highlight.
		int bottom = endY - SporeTheme.ROW_HEIGHT + SporeTheme.SWITCH_H + 2;
		int radius = SporeTheme.PANEL_RADIUS;

		SporeDraw.roundedOutline(graphics, left, top, right, middle, radius, FOLD_BORDER);

		// Starts on the row's bottom edge, so its own top corners curve up
		// into the row's; that shared edge is the row's, and left to it.
		graphics.enableScissor(left, middle, right, bottom);
		SporeDraw.roundedOutline(graphics, left, middle - 1, right, bottom, radius,
				FOLD_INNER_BORDER);
		graphics.disableScissor();
	}

	/** The gap between two switch columns, the same as the library's. */
	private static final int COLUMN_GAP = 10;

	/**
	 * Where a switch column's middle is.
	 *
	 * <p>Tier Peek's is under its heading, which is wider than a column and
	 * kept inside the panel, so it sits left of where the library would put a
	 * third column. The other two step back from it by the library's own
	 * column pitch, so all three are the same distance apart.
	 */
	private int columnCentre(Body body, int column) {
		int peek = (peekLeft + peekRight) / 2;
		return peek - (COLUMNS - 1 - column) * (body.columnWidth() + COLUMN_GAP);
	}

	/** A column's heading, centred over its switches. */
	private void columnTitle(Body body, Component title, int column) {
		body.graphics().text(body.font(), title,
				columnCentre(body, column) - body.font().width(title) / 2, body.y(),
				SporeTheme.MUTED_COLOR);
	}

	/**
	 * A switch in one of the three columns, centred under its heading. Each
	 * takes clicks across its whole column, or across Tier Peek's heading,
	 * which is the wider of the two.
	 */
	private void columnSwitch(Body body, int column, boolean on, boolean enabled,
			java.util.function.Consumer<Boolean> onToggle) {
		int centre = columnCentre(body, column);
		int switchY = body.y() - 2;
		dev.spog.spore.ui.widget.SporeSwitch.draw(body.graphics(),
				centre - dev.spog.spore.ui.widget.SporeSwitch.WIDTH / 2, switchY, on, enabled,
				body.mouseX(), body.mouseY());
		if (enabled) {
			int half = body.columnWidth() / 2;
			int zoneLeft = column == COLUMNS - 1 ? Math.min(peekLeft, centre - half) : centre - half;
			int zoneRight = column == COLUMNS - 1 ? Math.max(peekRight, centre + half)
					: centre + half;
			int zoneTop = dev.spog.spore.ui.widget.SporeSwitch.zoneTop(switchY);
			body.addZone(new Zone(zoneLeft, zoneTop, zoneRight,
					zoneTop + dev.spog.spore.ui.widget.SporeSwitch.zoneHeight(), () -> {
				onToggle.accept(!on);
				click();
			}));
		}
	}

	/**
	 * A caret like a dropdown's: pointing right while folded, down while
	 * open.
	 */
	private static void drawCaret(Body body, int x, int y, boolean open) {
		int color = 0xFF8A93A0;
		for (int i = 0; i < 3; i++) {
			if (open) {
				body.graphics().fill(x + i, y + i, x + 5 - i, y + i + 1, color);
			} else {
				body.graphics().fill(x + i, y - 1 + i, x + i + 1, y + 4 - i, color);
			}
		}
	}

	/**
	 * Hole PvP, under the lists it sits beside.
	 *
	 * <p>Not a {@link TierList}, since it ranks one gamemode and rides on the
	 * SubTiers card, but it reads as a list to anyone choosing what to show,
	 * so it gets the same row, without a gamemode list to fold. Its switches
	 * stand alone, from each other and from SubTiers'.
	 */
	private void drawHolePvpRow(Body body, SpogTiersConfig config) {
		int rowY = body.y();
		if (body.rowHovered()) {
			body.highlightRow();
		}
		body.graphics().blit(RenderPipelines.GUI_TEXTURED,
				modeIcon(TierList.SUBTIERS, Gamemode.HOLE),
				body.x() + CARET_WIDTH, rowY - 3, 0.0f, 0.0f,
				LOGO_SIZE, LOGO_SIZE, 64, 64, 64, 64);
		body.graphics().text(body.font(), Component.literal(Gamemode.HOLE.displayName()),
				body.x() + CARET_WIDTH + LOGO_SIZE + 6, rowY,
				config.isHolePvpFetched() ? SporeTheme.TITLE_COLOR : SporeTheme.MUTED_COLOR);

		columnSwitch(body, 0, config.isHolePvpTagged(), true, value -> {
			config.holePvpTagged = value;
			config.save();
		});
		columnSwitch(body, 1, config.isHolePvpShown(), true, value -> {
			config.holePvp = value;
			config.save();
		});
		columnSwitch(body, 2, config.isPeeked(TierList.SUBTIERS, Gamemode.HOLE), true,
				value -> {
					config.setPeeked(TierList.SUBTIERS, Gamemode.HOLE, value);
					config.save();
				});

		body.advance(SporeTheme.ROW_HEIGHT);
	}

	/**
	 * The Tier Peek tab: where it shows, and that display's own settings.
	 * Which tiers it shows are chosen on the Tiers tab.
	 *
	 * <p>Only the chosen display's settings are offered: a HUD position means
	 * nothing to rows drawn above heads, and the reverse.
	 */
	private void drawTierPeek(Body body) {
		SpogTiersConfig config = config();

		body.section("Display");

		peekDisplay.setEnumEntries(SpogTiersConfig.TierPeekDisplay.values(),
				SpogTiersConfig.TierPeekDisplay::title);
		body.dropdown("Display", peekDisplay, config.tierPeekDisplay,
				"Where the tiers are shown while the Tier Peek key is held");

		if (config.tierPeekDisplay == SpogTiersConfig.TierPeekDisplay.HUD) {
			drawPeekPositionRow(body, config);
			drawPeekScaleRow(body, config);
			body.toggle("HUD Background", config.tierPeekHudBackground,
					"Draw the HUD on a panel",
					value -> {
						config.tierPeekHudBackground = value;
						config.save();
					});
			if (config.tierPeekHudBackground) {
				drawPeekOpacityRow(body, "Background Opacity", config.tierPeekHudOpacity, value -> {
					config.tierPeekHudOpacity = value;
					config.save();
				});
			}
			drawPeekConeRow(body, config);
		} else {
			peekBackground.setEnumEntries(SpogTiersConfig.TierPeekBackground.values(),
					SpogTiersConfig.TierPeekBackground::title);
			body.dropdown("Background", peekBackground, config.tierPeekWorldBackground,
					"What the tiers are drawn on");
			if (config.tierPeekWorldBackground == SpogTiersConfig.TierPeekBackground.SPOGTIERS) {
				drawPeekOpacityRow(body, "Background Opacity", config.tierPeekWorldOpacity, value -> {
					config.tierPeekWorldOpacity = value;
					config.save();
				});
			}
			peekPosition.setEnumEntries(SpogTiersConfig.TierPeekPosition.values(),
					SpogTiersConfig.TierPeekPosition::title);
			body.dropdown("Position", peekPosition, config.tierPeekWorldPosition,
					"Which side of the player the tiers sit on");
			drawPeekDistanceRow(body, config);
			body.toggle("Gamemode Names", config.tierPeekWorldNames,
					"Name each gamemode beside its icon",
					value -> {
						config.tierPeekWorldNames = value;
						config.save();
					});
		}
	}

	/**
	 * The HUD's position: two half-width sliders on one row, as Relay has it.
	 *
	 * <p>Drawn by hand because it is two controls sharing a label, which no
	 * row helper describes. The halves are measured from the control column
	 * so they end where every other control does.
	 */
	private void drawPeekPositionRow(Body body, SpogTiersConfig config) {
		Component title = Component.literal("HUD Position");
		body.hoverControlRow();
		body.graphics().text(body.font(), title,
				body.x(), body.controlLabelY(), SporeTheme.LABEL_COLOR, false);

		int half = (SporeTheme.CONTROL_W - 6) / 2;
		int leftX = body.controlX();
		int rightX = leftX + half + 6;
		int top = body.y() - 4;

		SporeSlider.bar(body.graphics(), body.font(), leftX, top, half, config.tierPeekHudX,
				"X " + Math.round(config.tierPeekHudX * 100) + "%", true,
				body.mouseX(), body.mouseY());
		body.addSliderZone(leftX, top, half, px -> {
			config.tierPeekHudX = Math.clamp((double) (px - leftX) / half, 0.0, 1.0);
			config.save();
		});

		SporeSlider.bar(body.graphics(), body.font(), rightX, top, half, config.tierPeekHudY,
				"Y " + Math.round(config.tierPeekHudY * 100) + "%", true,
				body.mouseX(), body.mouseY());
		body.addSliderZone(rightX, top, half, px -> {
			config.tierPeekHudY = Math.clamp((double) (px - rightX) / half, 0.0, 1.0);
			config.save();
		});

		body.tooltipFor(body.x(), body.controlLabelY() - 2,
				body.x() + body.font().width(title), body.controlLabelY() + 10,
				Component.literal("Where the HUD sits, as a share of the screen"));
		body.advance(SporeTheme.ROW_HEIGHT + 2);
	}

	/** The HUD's size, which runs 0.5..2.0 rather than over a list of steps. */
	/** A panel opacity, 0 to 100 percent in steps of five. */
	private void drawPeekOpacityRow(Body body, String title, int percent,
			java.util.function.IntConsumer onChange) {
		body.hoverControlRow();
		body.graphics().text(body.font(), Component.literal(title),
				body.x(), body.controlLabelY(), SporeTheme.LABEL_COLOR, false);

		int barX = body.controlX();
		int top = body.y() - 4;
		SporeSlider.bar(body.graphics(), body.font(), barX, top, SporeTheme.CONTROL_W,
				percent / 100.0, percent + "%", true, body.mouseX(), body.mouseY());
		body.addSliderZone(barX, top, SporeTheme.CONTROL_W, px -> {
			double f = Math.clamp((double) (px - barX) / SporeTheme.CONTROL_W, 0.0, 1.0);
			onChange.accept((int) Math.round(f * 20.0) * 5);
		});
		body.advance(SporeTheme.ROW_HEIGHT + 2);
	}

	/**
	 * How far off the crosshair the HUD still picks a player, in whole
	 * degrees. Zero reads as Off: only a player under the crosshair.
	 */
	private void drawPeekConeRow(Body body, SpogTiersConfig config) {
		body.hoverControlRow();
		body.graphics().text(body.font(), Component.literal("Aim Cone"),
				body.x(), body.controlLabelY(), SporeTheme.LABEL_COLOR, false);
		body.tooltipFor(body.x(), body.y() - 5, body.controlX(), body.y() + 12,
				Component.literal("How far off the crosshair a player can be and still be shown"));

		int max = SpogTiersConfig.MAX_AIM_CONE;
		int degrees = config.tierPeekAimCone;
		int barX = body.controlX();
		int top = body.y() - 4;
		SporeSlider.bar(body.graphics(), body.font(), barX, top, SporeTheme.CONTROL_W,
				(double) degrees / max, degrees == 0 ? "Off" : degrees + "\u00B0", true,
				body.mouseX(), body.mouseY());
		body.addSliderZone(barX, top, SporeTheme.CONTROL_W, px -> {
			double f = Math.clamp((double) (px - barX) / SporeTheme.CONTROL_W, 0.0, 1.0);
			config.tierPeekAimCone = (int) Math.round(f * max);
			config.save();
		});
		body.advance(SporeTheme.ROW_HEIGHT + 2);
	}

	/** The in-world card's distance from the player, in fifths of a block. */
	private void drawPeekDistanceRow(Body body, SpogTiersConfig config) {
		body.hoverControlRow();
		body.graphics().text(body.font(), Component.literal("Distance"),
				body.x(), body.controlLabelY(), SporeTheme.LABEL_COLOR, false);

		int barX = body.controlX();
		int top = body.y() - 4;
		double distance = config.tierPeekWorldDistance;
		SporeSlider.bar(body.graphics(), body.font(), barX, top, SporeTheme.CONTROL_W,
				distance / 4.0, String.format(java.util.Locale.ROOT, "%.1f blocks", distance), true,
				body.mouseX(), body.mouseY());
		body.addSliderZone(barX, top, SporeTheme.CONTROL_W, px -> {
			double f = Math.clamp((double) (px - barX) / SporeTheme.CONTROL_W, 0.0, 1.0);
			config.tierPeekWorldDistance = Math.round(f * 4.0 * 5.0) / 5.0;
			config.save();
		});
		body.advance(SporeTheme.ROW_HEIGHT + 2);
	}

	private void drawPeekScaleRow(Body body, SpogTiersConfig config) {
		body.hoverControlRow();
		body.graphics().text(body.font(), Component.literal("HUD Size"),
				body.x(), body.controlLabelY(), SporeTheme.LABEL_COLOR, false);

		int barX = body.controlX();
		int top = body.y() - 4;
		SporeSlider.bar(body.graphics(), body.font(), barX, top, SporeTheme.CONTROL_W,
				(config.tierPeekHudScale - 0.5) / 1.5,
				SporeSlider.formatScale(config.tierPeekHudScale), true,
				body.mouseX(), body.mouseY());
		body.addSliderZone(barX, top, SporeTheme.CONTROL_W, px -> {
			double f = Math.clamp((double) (px - barX) / SporeTheme.CONTROL_W, 0.0, 1.0);
			// Twentieth steps, so the value lands on round numbers instead of 1.37x.
			config.tierPeekHudScale = Math.round((0.5 + f * 1.5) * 20.0) / 20.0;
			config.save();
		});
		body.advance(SporeTheme.ROW_HEIGHT + 2);
	}

	/**
	 * Settings that only matter alongside another mod.
	 *
	 * <p>A section per mod, and each says plainly when the mod it is about is
	 * not installed rather than offering a switch that would do nothing.
	 */
	private void drawIntegrations(Body body) {
		SpogTiersConfig config = config();

		body.section("Nametag Tweaks");

		if (!NametagTweaks.present()) {
			body.label("Not installed");
			return;
		}

		body.toggle("Visual Adjustments", config.matchNametagTweaks,
				"If the size, height and color adjustments to the nametag "
						+ "should affect the other lines",
				value -> {
					config.matchNametagTweaks = value;
					config.save();
				});
	}

	/**
	 * The palette's tiers spelled out beside the dropdown, best last.
	 *
	 * <p>Drawn as the labels themselves in their own colours rather than as
	 * plain swatches: the point of the setting is how a tier code will look
	 * where it is read, and a row of squares does not show that. T1 sits at the
	 * right-hand end so the row runs the way the lists print a ladder, worst
	 * first.
	 *
	 * <p>MT shades are used, which are the midpoints of each tier's HT and LT,
	 * so one example stands for the three colours that tier can appear in.
	 */
	/** How wide {@link #drawPaletteSample} draws, so it can be placed by its right edge. */
	private static int paletteSampleWidth(Body body) {
		int width = 0;
		for (int tier = 5; tier >= 1; tier--) {
			width += body.font().width("T" + tier) + 8;
		}
		return width - 8;
	}

	private void drawPaletteSample(Body body, SpogTiersConfig.TierPalette choice,
			int x, int y) {
		int cursor = x;
		for (int tier = 5; tier >= 1; tier--) {
			String label = "T" + tier;
			int color = Tier.paletteRow(choice, tier)[Tier.Position.MID.ordinal()];
			body.graphics().text(body.font(), Component.literal(label), cursor, y, color);
			cursor += body.font().width(label) + 8;
		}
	}

	// --- The nametag tab's own input and overlays ------------------------
	//
	// The editor is a screen's worth of behaviour inside one tab: it owns
	// dropdowns, text boxes, draggable elements and its own tooltips. The
	// library offers each input to the active tab before taking it, so all of
	// this is a straight forward to the editor, and only while its tab is up.

	@Override
	protected boolean requestTabCursor(GuiGraphicsExtractor graphics, Tab tab,
			int mouseX, int mouseY) {
		if (tab != Tab.NAMETAG) {
			return false;
		}
		// A held element first: while one is on the pointer it does not matter
		// what the pointer happens to be over, the hand stays shut until it is
		// let go.
		if (tagEditor.isHoldingElement()) {
			graphics.requestCursor(hand(HandCursors.closed()));
			return true;
		}
		// An open list next: it covers whatever is beneath it, so a text box
		// or element under it must not show its own cursor through it.
		for (Dropdown<?> dropdown : tagEditor.dropdowns()) {
			if (dropdown.isOverList(font, mouseX, mouseY)) {
				graphics.requestCursor(CursorTypes.POINTING_HAND);
				return true;
			}
		}
		// A text box next: it sits inside the same panel the rows do, so
		// asking for the hand first would win and the box would never show the
		// caret that says it can be typed in.
		if (tagEditor.isOverText(mouseX, mouseY)) {
			graphics.requestCursor(CursorTypes.IBEAM);
			return true;
		}
		// An element that can be picked up, before the buttons: an element is
		// dragged where a button is pressed, and the cursor is what says so
		// before anyone tries it.
		//
		// The pointing hand rather than an open one. GLFW has no open-hand
		// shape and Windows ships no such cursor to copy -- its only hand is
		// this one -- so a drawn stand-in was never going to match the system
		// it sat beside.
		if (tagEditor.isOverElement(mouseX, mouseY)) {
			graphics.requestCursor(CursorTypes.POINTING_HAND);
			return true;
		}
		for (Dropdown<?> dropdown : tagEditor.dropdowns()) {
			if (dropdown.isHovered(font, mouseX, mouseY)) {
				graphics.requestCursor(CursorTypes.POINTING_HAND);
				return true;
			}
		}
		if (tagEditor.isOverControl(mouseX, mouseY)) {
			graphics.requestCursor(CursorTypes.POINTING_HAND);
			return true;
		}
		return false;
	}

	/**
	 * One of our own hands, or the pointing hand when it could not be built.
	 *
	 * <p>GLFW has no open or grabbing hand of its own, so ours are made from
	 * images and can fail on a driver that refuses them. The pointing hand at
	 * least still says the thing under it can be used.
	 */
	private static com.mojang.blaze3d.platform.cursor.CursorType hand(
			com.mojang.blaze3d.platform.cursor.CursorType cursor) {
		return cursor != null ? cursor : CursorTypes.POINTING_HAND;
	}

	@Override
	protected void drawTabOverlay(GuiGraphicsExtractor graphics, Tab tab,
			int mouseX, int mouseY) {
		// Whichever link is under the pointer is named above it.
		for (LinkButton link : links) {
			if (link.isHovered()) {
				dev.spog.spore.ui.screen.Tooltips.drawPointing(graphics, font, link.getMessage().getString(),
						link.getX() + LinkButton.SIZE / 2, link.getY(), width);
			}
		}
		if (tab != Tab.NAMETAG) {
			return;
		}
		if (tagEditor.hoverText() != null) {
			drawHoverText(graphics, tagEditor.hoverText(), mouseX, mouseY);
		}
		tagEditor.drawButtonTooltip(graphics, mouseX, mouseY, width, height);
		tagEditor.drawOverlays(graphics, mouseX, mouseY);
		// After the list, since that is what decides which row is under the
		// pointer, and over it so the text is not painted beneath.
		if (tagEditor.optionHoverText() != null) {
			drawHoverText(graphics, tagEditor.optionHoverText(), mouseX, mouseY);
		}
	}

	/**
	 * The editor's tooltip: a bordered card in the same palette as the panels,
	 * kept inside the window.
	 *
	 * <p>Drawn here rather than through the library's own tooltips because the
	 * editor hands back a plain string for a point it has already chosen,
	 * rather than registering a labelled row the way a settings tab does.
	 */
	private void drawHoverText(GuiGraphicsExtractor graphics, String text,
			int mouseX, int mouseY) {
		int boxWidth = font.width(text) + 12;
		int boxHeight = font.lineHeight + 12;
		int boxX = Tooltips.x(mouseX, boxWidth, width);
		int boxY = Math.clamp(mouseY - 8, 4, height - boxHeight - 4);

		SporeDraw.roundedFill(graphics, boxX, boxY, boxX + boxWidth, boxY + boxHeight,
				SporeTheme.CONTROL_RADIUS, SporeTheme.CARD_BORDER);
		// One step less radius than the border. SporeDraw steps a corner in by
		// (radius - row), so a box inset by a pixel at the same radius sits a
		// pixel further in on every corner row than the border does: the
		// border colour showed through there as a stair, twice as thick at the
		// corners as along the sides. Taking the step off lines each row up
		// with the border's, which leaves exactly one pixel of it all round.
		SporeDraw.roundedFill(graphics, boxX + 1, boxY + 1, boxX + boxWidth - 1,
				boxY + boxHeight - 1, SporeTheme.CONTROL_RADIUS - 1, 0xE00E1219);
		graphics.text(font, Component.literal(text), boxX + 6, boxY + 6,
				SporeTheme.LABEL_COLOR);
	}

	@Override
	protected boolean tabMouseClicked(Tab tab, net.minecraft.client.input.MouseButtonEvent event,
			boolean doubled) {
		if (tab != Tab.NAMETAG) {
			return false;
		}
		// Open lists get first refusal, so a click inside one is not taken by
		// whatever it happens to overlap.
		for (Dropdown<?> dropdown : tagEditor.dropdowns()) {
			if (dropdown.isOpen() && dropdown.click(font, event.x(), event.y())) {
				return true;
			}
		}
		for (Dropdown<?> dropdown : tagEditor.dropdowns()) {
			if (dropdown.click(font, event.x(), event.y())) {
				return true;
			}
		}
		return tagEditor.click(event, doubled);
	}

	@Override
	protected boolean tabMouseDragged(Tab tab, net.minecraft.client.input.MouseButtonEvent event,
			double dragX, double dragY) {
		if (tab != Tab.NAMETAG) {
			return false;
		}
		tagEditor.drag(event, dragX, dragY);
		// Not consumed: the editor tracks the drag itself, and the screen has
		// nothing else to do with it either way.
		return false;
	}

	@Override
	protected boolean tabMouseReleased(Tab tab, net.minecraft.client.input.MouseButtonEvent event) {
		return tab == Tab.NAMETAG && tagEditor.release(event.x(), event.y());
	}

	@Override
	protected boolean tabMouseScrolled(Tab tab, double mouseX, double mouseY, double deltaY) {
		if (tab != Tab.NAMETAG) {
			return false;
		}
		for (Dropdown<?> dropdown : tagEditor.dropdowns()) {
			if (dropdown.scroll(deltaY)) {
				return true;
			}
		}
		return tagEditor.scroll(mouseX, mouseY, deltaY);
	}

	@Override
	protected boolean tabKeyPressed(Tab tab, net.minecraft.client.input.KeyEvent event) {
		return tab == Tab.NAMETAG && tagEditor.keyPressed(event);
	}

	@Override
	protected boolean tabCharTyped(Tab tab, net.minecraft.client.input.CharacterEvent event) {
		return tab == Tab.NAMETAG && tagEditor.charTyped(event);
	}

	static Identifier logoOf(TierList list) {
		return Identifier.fromNamespaceAndPath(SpogTiers.MOD_ID, list.logoPath());
	}

	/**
	 * A list's artwork for a gamemode, or null when it does not rank it.
	 *
	 * <p>Each site only ships icons for its own modes, so asking PVPHQ for
	 * Vanilla resolves to a texture that does not exist and renders as the
	 * missing-texture chequer.
	 */
	static Identifier modeIcon(TierList list, Gamemode mode) {
		if (list == null || mode == null || !list.gamemodes().contains(mode)) {
			return null;
		}
		return Identifier.fromNamespaceAndPath(SpogTiers.MOD_ID, list.modeIconPath(mode.key()));
	}
}
