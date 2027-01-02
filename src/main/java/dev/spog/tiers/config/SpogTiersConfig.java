package dev.spog.tiers.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import dev.spog.tiers.SpogTiers;
import dev.spog.tiers.data.Gamemode;
import dev.spog.tiers.data.TierList;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** User-editable settings, persisted to {@code config/spogtiers.json}. */
public class SpogTiersConfig {
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.registerTypeAdapter(TextShadow.class, new TextShadowAdapter())
			.create();

	/**
	 * Reads Text Shadow from either shape it has been written in.
	 *
	 * <p>This setting was a plain on/off flag before it grew an Auto option,
	 * and the key kept its name -- so a config saved by an older build has
	 * {@code "textShadow": true} where this now expects a name. Gson treats
	 * that as a malformed document and the whole file is thrown away for it,
	 * which would quietly reset every other setting with it. Accepting both
	 * forms keeps an existing choice: true was Shown and false was Hidden.
	 */
	private static final class TextShadowAdapter
			implements JsonDeserializer<TextShadow>, JsonSerializer<TextShadow> {
		@Override
		public TextShadow deserialize(JsonElement json, Type type,
				JsonDeserializationContext context) {
			if (json == null || json.isJsonNull()) {
				return TextShadow.SHOWN;
			}
			JsonPrimitive primitive = json.isJsonPrimitive() ? json.getAsJsonPrimitive() : null;
			if (primitive == null) {
				return TextShadow.SHOWN;
			}
			if (primitive.isBoolean()) {
				return primitive.getAsBoolean() ? TextShadow.SHOWN : TextShadow.HIDDEN;
			}
			try {
				return TextShadow.valueOf(primitive.getAsString().trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				// An unknown name is a hand-edited file, not a crash.
				return TextShadow.SHOWN;
			}
		}

		@Override
		public JsonElement serialize(TextShadow value, Type type,
				JsonSerializationContext context) {
			return new JsonPrimitive(value.name());
		}
	}

	/** Master switch for all tag rendering. */
	public boolean enabled = true;

	/** Show tags above player heads in the world. */
	public boolean showNametags = true;

	/** Show tags in the tab player list. */
	public boolean showTabList = true;

	/** Which tier list the badge and panel headline come from. */
	public TierList displayList = TierList.PVPTIERS;

	/** Which gamemode's tier the badge shows. */
	public Gamemode displayMode = Gamemode.VANILLA;

	/** Show the best tier across all gamemodes instead of {@link #displayMode}. */
	public boolean showBestTier = true;

	/** Per-list toggles; a disabled list is never queried. */
	public Map<TierList, Boolean> enabledLists = defaultLists();

	/** How long a cached lookup stays fresh, in seconds. */
	public int cacheTtlSeconds = 900;

	/** Max lookups dispatched per second, to stay friendly to the APIs. */
	public int requestsPerSecond = 5;

	/** How the rows inside each tier list card are ordered. */
	public SortOrder sortOrder = SortOrder.RANKING;

	/**
	 * How players are ordered in the tab list.
	 *
	 * <p>Server by default, which is vanilla's own ordering: the tab list is
	 * left exactly as it would be without this mod until someone asks for
	 * something else.
	 */
	public TabSort tabPrimarySort = TabSort.SERVER;

	/**
	 * How players level on {@link #tabPrimarySort} are ordered against each
	 * other.
	 */
	public TabSort tabSecondarySort = TabSort.SERVER;

	/**
	 * Sort spectators along with everyone else.
	 *
	 * <p>Off by default: vanilla puts spectators at the end of the tab list,
	 * and servers that rely on that reading are more common than servers where
	 * mixing them in is wanted.
	 */
	public boolean tabSortSpectators = false;

	/**
	 * Stop sorting the tab list once a server has more players than this.
	 *
	 * <p>Sorting measures a tier for every name on the list, so the work grows
	 * with it, and on a long list the ordering is mostly noise anyway -- dozens
	 * of names reshuffled by tier is harder to read than the order the server
	 * chose. Over the limit the list is handed back exactly as vanilla built
	 * it.
	 *
	 * <p>The count is the tab list, not the server population: vanilla shows
	 * at most 80 entries whatever the player count.
	 */
	public boolean tabSortLimited = false;

	/**
	 * The player count {@link #tabSortLimited} compares against.
	 *
	 * <p>Inclusive: a limit of 40 sorts a list of exactly 40 and leaves 41
	 * alone.
	 */
	public int tabSortLimit = 40;

	/**
	 * The range {@link #tabSortLimit} is held to.
	 *
	 * <p>The ceiling comes from vanilla: the tab list is built with
	 * {@code .limit(80)}, so it never holds more than 80 entries. A limit of 80
	 * would need 81 to be exceeded and so could never fire either, which is why
	 * the ceiling is 79 rather than 80 -- a setting that cannot do anything is
	 * worse than one that is absent.
	 */
	public static final int TAB_SORT_LIMIT_MIN = 5;
	public static final int TAB_SORT_LIMIT_MAX = 79;

	/**
	 * The limits the config screen offers.
	 *
	 * <p>A list rather than a typed number: the screen has no numeric field,
	 * and a handful of round figures covers the decision -- the exact number
	 * matters far less than roughly where it sits.
	 */
	public static final List<Integer> TAB_SORT_LIMITS =
			List.of(5, 10, 15, 20, 30, 40, 50, 60, 70);

	/**
	 * Show retirement, rather than presenting a retired rank as an active one.
	 *
	 * <p>Off, an RHT1 reads and colours exactly as an HT1 everywhere: the R
	 * goes, and the washed-out retired colour with it. The profile tooltip
	 * still says so, because a tooltip is where someone asks for the detail
	 * the label left out.
	 */
	public boolean showRetired = true;

	/**
	 * Which palette the HT/MT/LT tier colours are drawn from.
	 *
	 * <p>Only the colours. The tier a player holds comes from whichever list
	 * supplied it, so switching this restyles what is already on screen rather
	 * than changing what is shown.
	 */
	public TierPalette tierPalette = TierPalette.MCTIERS;

	/**
	 * Show a player's peak tier beside their current one in their profile.
	 *
	 * <p>Drawn struck through, as the tier they used to hold. Off leaves only
	 * the tier they hold now, for someone who reads the list as it stands
	 * rather than as it was.
	 */
	public boolean showPeakTiers = true;

	/**
	 * Which artwork a tier's icon is drawn from.
	 *
	 * <p>Each tierlist ships its own icons and those are the default. Lunar and
	 * Classic are one shared set of font glyphs, which covers the modes the
	 * tierlists share and leaves the rest on their own artwork. The rest take
	 * one tierlist's artwork for every mode it has an icon for, whichever list
	 * the tier came from.
	 */
	public IconStyle iconStyle = IconStyle.DEFAULT;

	/**
	 * Draw a retired rank the way Lunar Client does.
	 *
	 * <p>Off, the marker is an R fused to the front of the label and drawn in
	 * the tier's own colour, so a retired HT1 reads {@code RHT1}. On, it is a
	 * bracketed {@code (R)} in light blue before the tier, which is left in
	 * its own colour -- so the same rank reads {@code (R) HT1}.
	 *
	 * <p>Nametags only. The profile has room to spell retirement out and
	 * already does.
	 */
	public boolean lunarRetired = false;

	/**
	 * Whether the extra rows are drawn with a text shadow.
	 *
	 * <p>Applies to the rows this mod draws in the world. The tab list and chat
	 * are drawn by the game, which decides shadowing there for itself.
	 */
	public TextShadow textShadow = TextShadow.AUTO;

	/** Where Tier Peek shows its tiers while its key is held. */
	public TierPeekDisplay tierPeekDisplay = TierPeekDisplay.HUD;

	/**
	 * Tier Peek's HUD anchor, as a fraction of the screen, so it stays put
	 * through resolution and GUI-scale changes. Just below and right of the
	 * crosshair by default, beside the player it describes.
	 */
	public double tierPeekHudX = 0.52;
	public double tierPeekHudY = 0.52;

	/** Tier Peek's HUD size multiplier, 0.5 to 2.0. */
	public double tierPeekHudScale = 1.0;

	/** Whether Tier Peek's HUD sits on a panel. */
	public boolean tierPeekHudBackground = true;

	/** How opaque Tier Peek's HUD panel is, in percent. */
	public int tierPeekHudOpacity = 70;

	/**
	 * How far off the crosshair, in degrees, a player may be and still be
	 * picked for the HUD. Zero takes only a player the crosshair is on.
	 */
	public int tierPeekAimCone = 0;

	/** The widest the aim cone goes, in degrees. */
	public static final int MAX_AIM_CONE = 30;

	/** How opaque Tier Peek's in-world panel is on the SpogTiers background, in percent. */
	public int tierPeekWorldOpacity = 70;

	/** What Tier Peek's rows above heads are drawn on. */
	public TierPeekBackground tierPeekWorldBackground = TierPeekBackground.SPOGTIERS;

	/** Whether Tier Peek's rows in the world name their gamemode. */
	public boolean tierPeekWorldNames = true;

	/** Which side of a player Tier Peek's rows in the world sit on. */
	public TierPeekPosition tierPeekWorldPosition = TierPeekPosition.ABOVE;

	/**
	 * How far Tier Peek's rows in the world sit from the player, in blocks:
	 * above the head, or out from the side of the body. 0 to 4, in steps of
	 * 0.2.
	 */
	public double tierPeekWorldDistance = 0.6;

	/**
	 * The tiers Tier Peek shows, each as {@link #tierPeekKey}.
	 *
	 * <p>Empty by default: there is no one list everyone wants, and the empty
	 * state says where to choose.
	 */
	public List<String> tierPeekModes = new ArrayList<>();

	/**
	 * Tierlists Tier Peek shows whole, by {@link TierList#name}: every
	 * gamemode on the list, whatever its own switch says. Hole PvP is not
	 * included with SubTiers; it has its own switch.
	 */
	public List<String> tierPeekLists = new ArrayList<>();

	/** Where Tier Peek draws. */
	public enum TierPeekDisplay {
		HUD("HUD"),
		IN_WORLD("In World");

		private final String title;

		TierPeekDisplay(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	/** What Tier Peek's rows above heads sit on. */
	public enum TierPeekBackground {
		/** The HUD panel's colour, from SporeUI. */
		SPOGTIERS("SpogTiers"),
		OFF("Off"),
		/** Whatever the nameplate itself is drawn on. */
		MATCH_NAMETAG("Match Nametag");

		private final String title;

		TierPeekBackground(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	/** Where Tier Peek's rows sit around a player in the world. */
	public enum TierPeekPosition {
		ABOVE("Above"),
		LEFT("Left"),
		RIGHT("Right");

		private final String title;

		TierPeekPosition(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	/** How a tier is stored in {@link #tierPeekModes}. */
	public static String tierPeekKey(TierList list, Gamemode mode) {
		return list.name() + ":" + mode.name();
	}

	public boolean isPeeked(TierList list, Gamemode mode) {
		return tierPeekModes.contains(tierPeekKey(list, mode));
	}

	public boolean isPeekedWhole(TierList list) {
		return tierPeekLists.contains(list.name());
	}

	public void setPeekedWhole(TierList list, boolean value) {
		tierPeekLists.remove(list.name());
		if (value) {
			tierPeekLists.add(list.name());
		}
	}

	public void setPeeked(TierList list, Gamemode mode, boolean value) {
		String key = tierPeekKey(list, mode);
		tierPeekModes.remove(key);
		if (value) {
			tierPeekModes.add(key);
		}
	}

	/** Where a tier icon's artwork comes from. */
	public enum IconStyle {
		DEFAULT("Default", "Default icons for each tierlist"),
		LUNAR("Lunar", "Use icons design from lunar client replacing all the "
				+ "gamemodes that are compatible"),
		CLASSIC("Classic", "Use classic icons from the PvPTiers tiertagger"),
		MCTIERS(TierList.MCTIERS),
		PVPTIERS(TierList.PVPTIERS),
		SUBTIERS(TierList.SUBTIERS),
		PVPHQ(TierList.PVPHQ),
		MCPVP(TierList.MCPVP),
		CATPVP(TierList.CATPVP);

		private final String title;
		private final String description;
		private final TierList source;

		IconStyle(String title, String description) {
			this.title = title;
			this.description = description;
			this.source = null;
		}

		/** One tierlist's artwork, standing in for every list's where it has the mode. */
		IconStyle(TierList source) {
			this.title = source.displayName();
			this.description = "Use " + source.displayName() + " icons for every gamemode "
					+ source.displayName() + " has, on every tierlist";
			this.source = source;
		}

		/** The tierlist whose artwork this style uses, or null for the others. */
		public TierList source() {
			return source;
		}

		public String title() {
			return title;
		}

		public String description() {
			return description;
		}
	}

	/**
	 * Show the linked Discord account under a player's name in their profile.
	 *
	 * <p>Off by default, and off means the line is not drawn and the account
	 * is never asked for: the lookup leaves for our own service, so a profile
	 * only reaches out for someone's Discord handle once you have said it
	 * should. Opting in is the right way round for that.
	 */
	public boolean showDiscord = false;

	/**
	 * Let Nametag Tweaks' adjustments reach our extra tag rows.
	 *
	 * <p>That mod scales, raises and recolours the nameplate by wrapping
	 * vanilla's drawing, which our own rows do not go through -- so without
	 * this the middle line moves and the other two stay put. On by default,
	 * because a tag whose lines disagree is never what anyone wanted; off for
	 * someone who would rather the tier rows kept vanilla's own placement.
	 */
	public boolean matchNametagTweaks = true;

	/**
	 * Show gamemodes a player is still placing into.
	 *
	 * <p>Only PVPHQ reports these. They carry no tier yet, so hiding them
	 * leaves a card showing just the ranks actually held.
	 */
	public boolean showPlacements = true;

	/**
	 * Per-list tag toggles, separate from {@link #enabledLists}.
	 *
	 * <p>A list can be worth reading on the profile screen without being worth
	 * quoting on a nametag -- CatPVP is the obvious case, since its ranks are
	 * not directly comparable with the HT/LT lists, so a Best tag can end up
	 * quoting it where another list is the fairer read.
	 */
	public Map<TierList, Boolean> taggedLists = defaultLists();

	/**
	 * Hole PvP on profiles, as a row on the SubTiers card.
	 *
	 * <p>Its own switch rather than a list's: Hole PvP ranks one gamemode and
	 * is fetched alongside SubTiers, so it has no entry in the per-list maps.
	 * Off, the list is never asked.
	 */
	public boolean holePvp = true;

	/** Hole PvP on nametags, where a tag element asks for it by name. */
	public boolean holePvpTagged = true;

	/**
	 * Which layout of the Tiers tab's switches this file was written under.
	 * 0 is the old table, where a list's Profile switch also turned its
	 * Tiertagger switch off and SubTiers' took Hole PvP with it; 1 is the
	 * table where every switch stands alone. Missing from files older than
	 * that, which Gson leaves at 0.
	 */
	public int tiersTabVersion = 0;

	/** Gamemodes kept off nametags, as {@link #tierPeekKey}. */
	public List<String> untaggedModes = new ArrayList<>();

	/** Gamemodes kept off profiles, as {@link #tierPeekKey}. */
	public List<String> hiddenModes = new ArrayList<>();

	/**
	 * Draw the {@code |} between a nametag's parts.
	 *
	 * <p>Off, the parts are spaced instead. The separators read as structure
	 * on a busy server where several mods write into the same plate, and as
	 * clutter on a quiet one, so it is left to taste.
	 */
	public boolean showSeparators = true;

	/**
	 * Where the region code sits, or {@link RegionSlot#OFF} to hide it.
	 *
	 * <p>Null in a config written before this was a dropdown; see
	 * {@link #showRegionOnNametag}, which it replaces.
	 */
	public RegionSlot regionSlot = null;

	/**
	 * The old on/off switch, kept only so an existing config can be read.
	 *
	 * <p>It has to keep its own field rather than being reused as the enum:
	 * Gson throws on a boolean where it wants a string, and the load catches
	 * that and falls back to a fresh config -- so reusing the name would have
	 * quietly reset every other setting the user had. {@link #normalise}
	 * carries the value across and nothing reads it afterwards.
	 *
	 * @deprecated superseded by {@link #regionSlot}
	 */
	@Deprecated
	public Boolean showRegionOnNametag = null;

	/** Where tier tags appear. */
	public boolean showInChat = false;

	/** What the left-hand tag shows, or null for none. */
	public TagSlot leftTag = new TagSlot(true, TierList.PVPTIERS, null);

	/** What the right-hand tag shows, or null for none. */
	public TagSlot rightTag = new TagSlot(false, TierList.PVPTIERS, null);

	/**
	 * Whether the two nametag slots may show the same tier.
	 *
	 * <p>With both set to Best they often resolve to the same ranking, which
	 * says nothing twice and wastes the second slot. When this is on the right
	 * slot falls back to the best tier it can find that is not already on the
	 * left, and shows nothing if there is no such thing.
	 */
	public boolean preventDuplicateTiers = true;

	/** What the tag above the name shows, or null for none. */
	public TagSlot aboveTag = new TagSlot(false, TierList.PVPTIERS, null);

	/**
	 * The nametag as arranged in the editor.
	 *
	 * <p>Supersedes {@link #leftTag}, {@link #rightTag} and {@link #aboveTag},
	 * which could only hold a tier each and only in that order. Null in a
	 * config written before the editor existed; {@link #normalise} builds one
	 * from the old slots so an upgrade keeps the tag someone had.
	 */
	public TagLayout tagLayout = null;

	/**
	 * Whether to tag nametags a server draws with a text display.
	 *
	 * <p>Servers use those to colour or style a name, which vanilla does not
	 * allow on a real nameplate. The display is a separate entity, so without
	 * this the tag goes missing on exactly the servers that care most about
	 * how names look.
	 */
	public boolean tagDisplays = true;

	/**
	 * Show the gamemode icon alongside the tier in tags.
	 *
	 * <p>Always on: the icon is what makes a bare "HT1" legible at a glance,
	 * so it is no longer exposed as a setting.
	 */
	public final boolean showTagIcons = true;

	/**
	 * One side of the nametag. A null {@code gamemode} means "their best tier
	 * on that list", which is what most people want by default; a null
	 * {@code list} means "across every list", the Best option.
	 */
	public static class TagSlot {
		public boolean enabled;
		public TierList list;
		public Gamemode gamemode;

		public TagSlot() {
		}

		public TagSlot(boolean enabled, TierList list, Gamemode gamemode) {
			this.enabled = enabled;
			this.list = list;
			this.gamemode = gamemode;
		}
	}

	/**
	 * Row ordering inside a tier list card.
	 *
	 * <p>{@link #DEFAULT} is the gamemode order the mod declares, which keeps
	 * the same mode in the same place across every card and makes the grid easy
	 * to scan. The other two sort by the data instead.
	 */
	/**
	 * Where the region code is drawn.
	 *
	 * <p>Two rows and two sides. The top row is the line above the name, drawn
	 * beside the above tag; the bottom row is the nameplate itself, drawn
	 * outside the tier tags on that side.
	 */
	public enum RegionSlot {
		OFF("Disabled"),
		TOP_LEFT("Top Left"),
		TOP_RIGHT("Top Right"),
		BOTTOM_LEFT("Bottom Left"),
		BOTTOM_RIGHT("Bottom Right");

		private final String title;

		RegionSlot(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}

		/** Whether this slot is drawn at all. */
		public boolean shown() {
			return this != OFF;
		}

		/** Whether it belongs on the line above the name rather than the name itself. */
		public boolean top() {
			return this == TOP_LEFT || this == TOP_RIGHT;
		}

		/** Whether it goes before what is on that row rather than after it. */
		public boolean before() {
			return this == TOP_LEFT || this == BOTTOM_LEFT;
		}
	}

	/**
	 * How players are ordered in the tab list.
	 *
	 * <p>{@link #SERVER} is vanilla's own ordering, which is the server's
	 * {@code tabListOrder} first and the player's name last -- so picking it
	 * leaves the list exactly as it would be without this mod.
	 */
	public enum TabSort {
		/** The player's best tier across every enabled list. */
		TIER_BEST("Tier (Best)"),
		/**
		 * The first tier the nametag actually shows, middle row first.
		 *
		 * <p>Read off the layout rather than the data, so the list sorts by
		 * what is on screen beside each name.
		 */
		TIER_FIRST("Tier (First)"),
		REGION("Region"),
		ALPHABETICAL("Alphabetical"),
		SERVER("Server");

		private final String title;

		TabSort(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	/** Whether the rows this mod draws in the world carry a text shadow. */
	public enum TextShadow {
		SHOWN("Shown", "Always draw the rows with a shadow"),
		HIDDEN("Hidden", "Never draw the rows with a shadow"),
		/**
		 * Follow whatever the tag the rows hang off is doing.
		 *
		 * <p>A text display carries its own shadow flag, so the rows take it
		 * from there. A vanilla nameplate has none -- the game draws it with
		 * drop shadow off -- so the rows go without one too, unless a mod
		 * that restyles nameplates says otherwise.
		 */
		AUTO("Auto", "Match the nametag: shadowed only where the tag itself is, "
				+ "including custom text display nametags");

		private final String title;
		private final String description;

		TextShadow(String title, String description) {
			this.title = title;
			this.description = description;
		}

		public String title() {
			return title;
		}

		public String description() {
			return description;
		}
	}

	/**
	 * A source of HT/MT/LT colours.
	 *
	 * <p>Each entry names a tierlist whose palette people already recognise,
	 * and is applied to every list the mod shows rather than only to that one:
	 * the point is that a tier code reads the same everywhere, which is also
	 * why the colours do not come from the list that served the tier.
	 */
	public enum TierPalette {
		/** The mod's own shades, taken from mctiers.com's foreground variables. */
		MCTIERS("MCTiers"),
		/** pvptiers.com's badge colours. */
		PVPTIERS("PvPTiers"),
		/** The colours PVPHQ hands back with each ranking. */
		PVPHQ("PVPHQ");

		private final String title;

		TierPalette(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	public enum SortOrder {
		/** Whatever order the provider sent, which is its own default. */
		DEFAULT("Received"),
		DATE_OBTAINED("Date obtained"),
		RANKING("Ranking"),
		RANKING_PEAK("Ranking (Include peak)");

		private final String title;

		SortOrder(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	/** How the tooltips on a profile are placed. */
	public TooltipStyle tooltipStyle = TooltipStyle.UNLOCKED;

	public enum TooltipStyle {
		/** Beside the pointer, following it. */
		UNLOCKED("Unlocked"),
		/**
		 * Pinned to what is hovered, with an arrow pointing at it: a tier's to
		 * the left of its card, anything else's above.
		 */
		LOCKED_LEFT("Locked (Left)"),
		/** The same, with a tier's to the right of its card. */
		LOCKED_RIGHT("Locked (Right)");

		private final String title;

		TooltipStyle(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	/** Panel background opacity, 0-255. */
	public int panelOpacity = 190;

	/** Slowly spin the skin model in the profile panel. */
	public boolean rotateSkin = true;

	/**
	 * Offer the copy-as-image button in the profile's button row.
	 *
	 * <p>Off by default. Copying a profile to the clipboard is a thing people
	 * do to share a result, not something most need every time they look
	 * someone up, and the row has only so much width: with the button gone
	 * Close takes the space, which makes the one button everyone does use
	 * easier to hit.
	 */
	public boolean showCopyButton = false;

	/** Show the row of past-skin heads under the model on the profile page. */
	public boolean showSkinSelector = true;

	/**
	 * Show a toast when a newer SpogTiers is out for this Minecraft version.
	 *
	 * <p>Checked against Modrinth once a launch, the first time the
	 * multiplayer menu opens.
	 */
	public boolean updateToast = true;

	/**
	 * Show a toast when the profile copies something: the name, the linked
	 * Discord handle, the profile as a picture or a past skin's file.
	 */
	public boolean copyToast = true;

	private static Map<TierList, Boolean> defaultLists() {
		Map<TierList, Boolean> map = new EnumMap<>(TierList.class);
		for (TierList list : TierList.values()) {
			map.put(list, true);
		}
		return map;
	}

	public boolean isEnabled(TierList list) {
		return enabledLists == null || enabledLists.getOrDefault(list, true);
	}

	/**
	 * Whether Hole PvP is shown on profiles. Its own switch, not SubTiers':
	 * no switch on a row turns off another.
	 */
	public boolean isHolePvpShown() {
		return holePvp;
	}

	/** Whether Hole PvP may appear on a nametag. */
	public boolean isHolePvpTagged() {
		return holePvpTagged;
	}

	/** Whether this list may appear on a nametag, independent of its profile switch. */
	public boolean isTagged(TierList list) {
		return taggedLists == null || taggedLists.getOrDefault(list, true);
	}

	/**
	 * Whether a list has to be looked up: because it is shown on profiles,
	 * quoted on nametags, or picked for Tier Peek. Each switch stands alone,
	 * so any one of them is reason enough.
	 */
	public boolean isFetched(TierList list) {
		if (isEnabled(list) || isTagged(list) || isPeekedWhole(list)) {
			return true;
		}
		if (list == TierList.SUBTIERS && isHolePvpFetched()) {
			return true;
		}
		String prefix = list.name() + ":";
		for (String key : tierPeekModes) {
			if (key.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	/** Whether Hole PvP has to be looked up, which rides on SubTiers' fetch. */
	public boolean isHolePvpFetched() {
		return holePvp || holePvpTagged || isPeeked(TierList.SUBTIERS, Gamemode.HOLE);
	}

	/**
	 * Whether a gamemode may appear on a nametag: its list's switch and its
	 * own. Stored as the modes switched off, so a mode a list adds later
	 * starts on.
	 */
	public boolean isModeTagged(TierList list, Gamemode mode) {
		if (mode == Gamemode.HOLE) {
			return isHolePvpTagged();
		}
		return isTagged(list) && !untaggedModes.contains(tierPeekKey(list, mode));
	}

	/** Whether a gamemode is shown on profiles: its list's switch and its own. */
	public boolean isModeShown(TierList list, Gamemode mode) {
		if (mode == Gamemode.HOLE) {
			return isHolePvpShown();
		}
		return isEnabled(list) && !hiddenModes.contains(tierPeekKey(list, mode));
	}

	/** A gamemode's own tag switch, whatever its list's says. */
	public boolean modeTagSwitch(TierList list, Gamemode mode) {
		return !untaggedModes.contains(tierPeekKey(list, mode));
	}

	/** A gamemode's own profile switch, whatever its list's says. */
	public boolean modeProfileSwitch(TierList list, Gamemode mode) {
		return !hiddenModes.contains(tierPeekKey(list, mode));
	}

	public void setModeTagged(TierList list, Gamemode mode, boolean value) {
		String key = tierPeekKey(list, mode);
		untaggedModes.remove(key);
		if (!value) {
			untaggedModes.add(key);
		}
	}

	public void setModeShown(TierList list, Gamemode mode, boolean value) {
		String key = tierPeekKey(list, mode);
		hiddenModes.remove(key);
		if (!value) {
			hiddenModes.add(key);
		}
	}

	public void setTagged(TierList list, boolean value) {
		if (taggedLists == null) {
			taggedLists = defaultLists();
		}
		taggedLists.put(list, value);
	}

	public void setEnabled(TierList list, boolean value) {
		if (enabledLists == null) {
			enabledLists = defaultLists();
		}
		enabledLists.put(list, value);
	}

	public static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(SpogTiers.MOD_ID + ".json");
	}

	public static SpogTiersConfig load() {
		Path path = path();
		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				SpogTiersConfig loaded = GSON.fromJson(reader, SpogTiersConfig.class);
				if (loaded != null) {
					loaded.normalise();
					return loaded;
				}
			} catch (Exception e) {
				SpogTiers.LOGGER.warn("Could not read config, using defaults", e);
			}
		}
		// Normalised before saving, like a loaded one: the layout starts null
		// so that an upgrade can tell "never had one" from "has an empty one",
		// and without this a fresh config was written with no layout at all --
		// which Gson omits, so the editor's own saves had nothing to merge
		// into and every tier element was lost on restart.
		SpogTiersConfig fresh = new SpogTiersConfig();
		// The shipped tag, set before normalise() so a new player gets it
		// rather than a layout rebuilt from the old slots' field defaults,
		// which only an upgraded config should be.
		fresh.tagLayout = TagLayout.defaults();
		fresh.normalise();
		fresh.save();
		return fresh;
	}

	/**
	 * Carries the old Tiers tab's settings over to the new one, so that what
	 * someone saw stays what they see.
	 *
	 * <p>The old switches leaned on each other: a list with Profile off was
	 * never tagged or peeked whatever its other switches said, and Hole PvP
	 * went with SubTiers. The new ones stand alone, so the stored flags are
	 * rewritten to what they used to mean in effect -- otherwise a list kept
	 * off profiles would start turning up on nametags.
	 */
	private void importOldTiersTab() {
		if (enabledLists != null && taggedLists != null) {
			for (TierList list : TierList.values()) {
				if (!enabledLists.getOrDefault(list, true)) {
					taggedLists.put(list, false);
				}
			}
		}
		boolean subTiers = enabledLists == null || enabledLists.getOrDefault(TierList.SUBTIERS, true);
		holePvp = subTiers && holePvp;
		holePvpTagged = holePvp && holePvpTagged;
		if (tierPeekModes != null) {
			tierPeekModes.removeIf(key -> {
				int colon = key.indexOf(':');
				if (colon < 0) {
					return false;
				}
				String list = key.substring(0, colon);
				if (key.equals(tierPeekKey(TierList.SUBTIERS, Gamemode.HOLE))) {
					return !holePvp;
				}
				return enabledLists != null && enabledLists.entrySet().stream()
						.anyMatch(e -> e.getKey().name().equals(list) && !e.getValue());
			});
		}
	}

	/** Fills in anything an older config file predates. */
	/** One tier element carrying an old slot's list and gamemode. */
	private static TagLayout.Element tierElement(TagLayout.Row row, TagSlot slot) {
		TagLayout.Element element = new TagLayout.Element(TagLayout.Kind.TIER, row);
		element.list(slot.list);
		element.gamemode = slot.gamemode;
		return element;
	}

	/** A separator carrying whatever the old single separator setting was. */
	private TagLayout.Element separatorElement() {
		TagLayout.Element element =
				new TagLayout.Element(TagLayout.Kind.SEPARATOR, TagLayout.Row.MIDDLE);
		element.character = showSeparators ? "|" : " ";
		element.colour = 0x555555;
		return element;
	}

	/**
	 * Repairs a config read from somewhere less trusted than our own writer.
	 *
	 * <p>Package-visible rather than private because an imported layout code
	 * arrives in the same state a hand-edited file does: possibly missing the
	 * name element, possibly naming a list this build does not have.
	 */
	void normalise() {
		if (tiersTabVersion < 1) {
			importOldTiersTab();
			tiersTabVersion = 1;
		}
		if (enabledLists == null) {
			enabledLists = defaultLists();
		} else {
			for (TierList list : TierList.values()) {
				enabledLists.putIfAbsent(list, true);
			}
		}
		// A config written before tag toggles existed has no map at all, and
		// one written before a list was added is missing that entry.
		if (taggedLists == null) {
			taggedLists = defaultLists();
		} else {
			for (TierList list : TierList.values()) {
				taggedLists.putIfAbsent(list, true);
			}
		}
		if (displayList == null) {
			displayList = TierList.PVPTIERS;
		}
		// Carried across from the old switch, which only knew "before the
		// name": that is the bottom-left slot now. A config that predates
		// either setting has neither, and gets the same default as a new one.
		// Built from the old three slots on first run after the upgrade, so
		// the tag someone had is the tag they keep. Their order was fixed:
		// above on its own row, then left, the name, and right.
		if (tagLayout == null) {
			tagLayout = new TagLayout();
			if (aboveTag != null && aboveTag.enabled) {
				tagLayout.elements.add(tierElement(TagLayout.Row.TOP, aboveTag));
			}
			if (leftTag != null && leftTag.enabled) {
				tagLayout.elements.add(tierElement(TagLayout.Row.MIDDLE, leftTag));
				tagLayout.elements.add(separatorElement());
			}
			tagLayout.elements.add(
					new TagLayout.Element(TagLayout.Kind.NAME, TagLayout.Row.MIDDLE));
			if (rightTag != null && rightTag.enabled) {
				tagLayout.elements.add(separatorElement());
				tagLayout.elements.add(tierElement(TagLayout.Row.MIDDLE, rightTag));
			}
		}
		tagLayout.normalise();

		if (regionSlot == null) {
			regionSlot = Boolean.TRUE.equals(showRegionOnNametag)
					? RegionSlot.BOTTOM_LEFT
					: RegionSlot.OFF;
		}
		showRegionOnNametag = null;
		if (displayMode == null) {
			displayMode = Gamemode.VANILLA;
		}
		if (sortOrder == null) {
			sortOrder = SortOrder.RANKING;
		}
		if (tierPalette == null) {
			tierPalette = TierPalette.MCTIERS;
		}
		if (textShadow == null) {
			textShadow = TextShadow.AUTO;
		}
		if (tabPrimarySort == null) {
			tabPrimarySort = TabSort.SERVER;
		}
		if (tabSecondarySort == null) {
			tabSecondarySort = TabSort.SERVER;
		}
		// Clamped rather than trusted: the config is a file anyone can edit,
		// and a limit of zero or a negative one would switch sorting off while
		// the screen still said it was on.
		if (tabSortLimit < TAB_SORT_LIMIT_MIN) {
			tabSortLimit = TAB_SORT_LIMIT_MIN;
		}
		if (tabSortLimit > TAB_SORT_LIMIT_MAX) {
			tabSortLimit = TAB_SORT_LIMIT_MAX;
		}
		if (tooltipStyle == null) {
			tooltipStyle = TooltipStyle.UNLOCKED;
		}
		if (iconStyle == null) {
			iconStyle = IconStyle.DEFAULT;
		}
		if (tierPeekDisplay == null) {
			tierPeekDisplay = TierPeekDisplay.HUD;
		}
		if (tierPeekWorldBackground == null) {
			tierPeekWorldBackground = TierPeekBackground.SPOGTIERS;
		}
		if (tierPeekWorldPosition == null) {
			tierPeekWorldPosition = TierPeekPosition.ABOVE;
		}
		tierPeekWorldDistance = Math.clamp(Math.round(tierPeekWorldDistance * 5.0) / 5.0, 0.0, 4.0);
		if (untaggedModes == null) {
			untaggedModes = new ArrayList<>();
		}
		if (hiddenModes == null) {
			hiddenModes = new ArrayList<>();
		}
		if (tierPeekLists == null) {
			tierPeekLists = new ArrayList<>();
		}
		if (tierPeekModes == null) {
			tierPeekModes = new ArrayList<>();
		}
		tierPeekHudX = Math.clamp(tierPeekHudX, 0.0, 1.0);
		tierPeekHudY = Math.clamp(tierPeekHudY, 0.0, 1.0);
		tierPeekHudScale = Math.clamp(tierPeekHudScale, 0.5, 2.0);
		tierPeekHudOpacity = Math.clamp(tierPeekHudOpacity, 0, 100);
		tierPeekAimCone = Math.clamp(tierPeekAimCone, 0, MAX_AIM_CONE);
		tierPeekWorldOpacity = Math.clamp(tierPeekWorldOpacity, 0, 100);
		if (leftTag == null) {
			leftTag = new TagSlot(true, TierList.PVPTIERS, null);
		}
		if (rightTag == null) {
			rightTag = new TagSlot(false, TierList.PVPTIERS, null);
		}
		// A null list is meaningful here (Best, across every list), so unlike
		// the fields above it is deliberately left alone.
		panelOpacity = Math.clamp(panelOpacity, 0, 255);
		requestsPerSecond = Math.max(1, requestsPerSecond);
	}

	public void save() {
		Path path = path();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException e) {
			SpogTiers.LOGGER.error("Could not write config", e);
		}
	}
}
