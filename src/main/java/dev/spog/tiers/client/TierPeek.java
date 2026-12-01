package dev.spog.tiers.client;

import net.minecraft.client.util.InputUtil;
import dev.spog.spore.ui.theme.SporeDraw;
import dev.spog.spore.ui.theme.SporeTheme;
import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.config.SpogTiersConfig;
import dev.spog.tiers.data.Gamemode;
import dev.spog.tiers.data.PlayerTiers;
import dev.spog.tiers.data.Tier;
import dev.spog.tiers.data.TierList;
import dev.spog.tiers.util.TagRenderer;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tier Peek: while its key is held, the tiers chosen in its settings are shown
 * for the player being looked at, on the HUD, or above every player's head.
 */
public final class TierPeek {
	private static final KeyBinding BINDING = new KeyBinding(
			"key.spogtiers.tier_peek",
			InputUtil.Type.KEYSYM,
			// Unbound by default, like Player Tiers.
			InputUtil.UNKNOWN_KEY.getCode(),
			QuickTiers.CATEGORY);

	/** How far the HUD keeps from the screen's edges, however it is placed. */
	private static final int EDGE_MARGIN = 2;
	/** The pitch of the HUD's rows. */
	private static final int ROW_HEIGHT = 11;
	/** The gap between a row's name and its tier. */
	private static final int TIER_GAP = 8;

	private TierPeek() {
	}

	public static KeyBinding binding() {
		return BINDING;
	}

	/** A tier Tier Peek can show: one gamemode on one list. */
	public record Entry(TierList list, Gamemode mode) {
		/** The list and the mode, as the settings and the HUD name it. */
		public String title() {
			return list.displayName() + " " + mode.displayName();
		}
	}

	/** Every tier Tier Peek can offer, in the order its settings list them. */
	public static List<Entry> all() {
		List<Entry> out = new ArrayList<>();
		for (TierList list : TierList.values()) {
			for (Gamemode mode : list.gamemodes()) {
				out.add(new Entry(list, mode));
			}
		}
		return out;
	}

	/**
	 * Whether an entry is switched on: by its own switch, or by its whole
	 * list's. Hole PvP has only its own.
	 */
	public static boolean peeked(SpogTiersConfig config, Entry entry) {
		return entry.mode() != Gamemode.HOLE && config.isPeekedWhole(entry.list())
				|| config.isPeeked(entry.list(), entry.mode());
	}

	/** Whether a search finds an entry, by list, gamemode or alias. */
	public static boolean matches(Entry entry, String query) {
		StringBuilder text = new StringBuilder(entry.title());
		for (String alias : entry.mode().aliases()) {
			text.append(' ').append(alias);
		}
		String haystack = text.toString().toLowerCase(java.util.Locale.ROOT);
		for (String word : query.toLowerCase(java.util.Locale.ROOT).trim().split("\\s+")) {
			if (!word.isEmpty() && !haystack.contains(word)) {
				return false;
			}
		}
		return true;
	}

	/** The entries switched on, in the settings' order. */
	public static List<Entry> selected(SpogTiersConfig config) {
		List<Entry> out = new ArrayList<>();
		for (Entry entry : all()) {
			if (peeked(config, entry)) {
				out.add(entry);
			}
		}
		return out;
	}

	/** Whether the key is down with nothing else on screen. */
	public static boolean held() {
		MinecraftClient client = MinecraftClient.getInstance();
		return SpogTiersClient.allowed() && client.player != null
				&& client.currentScreen == null && BINDING.isPressed();
	}

	/** Whether rows should be drawn above heads this frame. */
	public static boolean showsInWorld() {
		SpogTiersConfig config = SpogTiersClient.config();
		return config != null && held()
				&& config.tierPeekDisplay == SpogTiersConfig.TierPeekDisplay.IN_WORLD;
	}

	/**
	 * One row of the in-world display: the gamemode's icon, its name when
	 * names are on, and the tier held there. Icon and name may be null.
	 */
	public record WorldRow(Text icon, Text name, Text tier) {
	}

	/**
	 * The rows to show beside a player in the world, top first, or null for
	 * none.
	 *
	 * <p>The same players the HUD would answer for: not yourself, nobody you
	 * cannot see or have no line of sight to, and nobody missing from the tab list, which is how servers'
	 * NPCs are told apart from people. Only the tiers they hold: a row per
	 * unranked mode would stack a column of dashes over everyone.
	 */
	public static List<WorldRow> worldRows(PlayerEntity player) {
		if (!showsInWorld()) {
			return null;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayerEntity self = client.player;
		if (player == self || player.isSpectator() || player.isInvisibleTo(self)
				|| client.getNetworkHandler() == null
				|| client.getNetworkHandler().getPlayerListEntry(player.getUuid()) == null
				|| player.squaredDistanceTo(self) > RANGE * RANGE
				// Only someone you can actually see: a card through a wall
				// gives away where they are.
				|| !self.canSee(player)) {
			return null;
		}
		SpogTiersConfig config = SpogTiersClient.config();
		List<Entry> entries = selected(config);
		UUID uuid = player.getUuid();
		SpogTiersClient.service().request(uuid);
		List<WorldRow> rows = new ArrayList<>();
		for (Entry entry : entries) {
			Tier tier = tierOf(uuid, entry);
			if (tier == null) {
				continue;
			}
			Text name = null;
			if (config.tierPeekWorldNames) {
				// The mode alone reads best, but two lists ranking the same
				// mode would give two rows of the same name, so those keep
				// their list's name in front.
				boolean shared = false;
				for (Entry other : entries) {
					shared |= other != entry && other.mode() == entry.mode();
				}
				name = Text.literal(shared ? entry.title() : entry.mode().displayName());
			}
			rows.add(new WorldRow(TagRenderer.iconFor(entry.list(), entry.mode()), name,
					TagRenderer.tierText(tier)));
		}
		return rows.isEmpty() ? null : rows;
	}

	/**
	 * The HUD panel's fill at an opacity, in percent. The border fades with
	 * it, keeping the proportion SporeUI's own panel has between the two.
	 */
	public static int panelFill(int percent) {
		return withAlpha(SporeTheme.HUD_FILL, Math.round(percent * 2.55f));
	}

	/** The HUD panel's border to go with {@link #panelFill}. */
	public static int panelBorder(int percent) {
		int fillAlpha = SporeTheme.HUD_FILL >>> 24;
		int borderAlpha = SporeTheme.HUD_BORDER >>> 24;
		return withAlpha(SporeTheme.HUD_BORDER,
				Math.min(255, Math.round(percent * 2.55f * borderAlpha / fillAlpha)));
	}

	private static int withAlpha(int color, int alpha) {
		return alpha << 24 | color & 0xFFFFFF;
	}

	/** One player's ranked tier for an entry, or null. */
	private static Tier tierOf(UUID uuid, Entry entry) {
		PlayerTiers tiers = SpogTiersClient.cache().get(uuid, entry.list());
		if (tiers == null) {
			return null;
		}
		Tier tier = tiers.get(entry.mode());
		return tier != null && tier.isRanked() ? tier : null;
	}

	/** How much bigger than text the HUD draws a gamemode's icon. */
	private static final float ICON_SCALE = 1.5f;
	/** The icon's size once scaled: the glyphs are eight pixels tall. */
	private static final int ICON_SIZE = Math.round(8 * ICON_SCALE);
	/** The gap between an icon and the name beside it. */
	private static final int ICON_GAP = 3;
	/** The pitch of a row carrying an icon, which is taller than text. */
	private static final int ICON_ROW_HEIGHT = ICON_SIZE + 2;

	/**
	 * One line of the HUD: its icon, what it names, and the tier beside it.
	 * Icon and tier are null on a line of plain text.
	 */
	private record Line(Text icon, Text label, Text tier, int labelColor) {
		static Line text(String text, int color) {
			return new Line(null, Text.literal(text), null, color);
		}

		int height(TextRenderer font) {
			return icon != null ? ICON_ROW_HEIGHT : ROW_HEIGHT;
		}
	}

	/**
	 * Draws the HUD, when the key is held and the HUD is the chosen display.
	 *
	 * <p>Also draws the empty state for either display: with nothing chosen
	 * there is nothing to put above anyone's head, and the key would seem to
	 * do nothing at all.
	 */
	public static void drawHud(DrawContext graphics) {
		SpogTiersConfig config = SpogTiersClient.config();
		if (config == null || !held()) {
			// Let go of the key and the next press starts fresh, showing
			// whoever is aimed at straight away.
			shown = null;
			shownSince = 0;
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		List<Entry> entries = selected(config);
		boolean hud = config.tierPeekDisplay == SpogTiersConfig.TierPeekDisplay.HUD;

		List<Line> lines = new ArrayList<>();
		if (entries.isEmpty()) {
			lines.add(Line.text("No gamemodes selected", SporeTheme.TITLE_COLOR));
			lines.add(Line.text("Configure in Config -> Tiers", SporeTheme.MUTED_COLOR));
		} else if (hud) {
			PlayerEntity target = steadyTarget(lookedAt(client));
			if (target == null) {
				return;
			}
			UUID uuid = target.getUuid();
			SpogTiersClient.service().request(uuid);
			lines.add(Line.text(target.getGameProfile().name(), SporeTheme.TITLE_COLOR));
			// Only the tiers they hold: a row per unranked mode is a column of
			// dashes that buries the few that matter.
			for (Entry entry : entries) {
				Tier tier = tierOf(uuid, entry);
				if (tier == null) {
					continue;
				}
				lines.add(new Line(TagRenderer.iconFor(entry.list(), entry.mode()),
						Text.literal(entry.title()), TagRenderer.tierText(tier),
						SporeTheme.LABEL_COLOR));
			}
			if (lines.size() == 1) {
				lines.add(Line.text("Unranked", SporeTheme.MUTED_COLOR));
			}
		} else {
			return;
		}

		draw(graphics, client.textRenderer, lines, config, hud);
	}

	/**
	 * How long the HUD holds on to a player before it may switch to another,
	 * or to no one, in milliseconds. Without it, sweeping the crosshair
	 * across a crowd flickered the card from name to name.
	 */
	private static final long SWITCH_COOLDOWN_MS = 500;
	/** The player the HUD is showing, or null. */
	private static PlayerEntity shown;
	/** When {@link #shown} last changed. */
	private static long shownSince;

	/**
	 * The player to show, given the one under the crosshair: the same one
	 * until the cooldown has passed since the last change, then whoever is
	 * aimed at. A player who leaves the world is dropped at once.
	 */
	private static PlayerEntity steadyTarget(PlayerEntity aimed) {
		long now = System.currentTimeMillis();
		if (shown != null && shown.isRemoved()) {
			shown = null;
		}
		if (aimed != shown && now - shownSince >= SWITCH_COOLDOWN_MS) {
			shown = aimed;
			shownSince = now;
		}
		return shown;
	}

	/** How far to look for a player, in blocks. */
	private static final double RANGE = 64.0;
	/**
	 * How far past a player's hitbox the crosshair may land and still count,
	 * in blocks: enough to forgive a shaky aim, not enough to pick someone
	 * who is merely in the general direction.
	 */
	private static final double AIM_SLACK = 0.3;

	/**
	 * The player under the crosshair, or null.
	 *
	 * <p>Stricter than Player Tiers, which takes anyone within twenty degrees:
	 * the HUD shows while the key is held, so a loose cone put up a card for
	 * someone off to the side while the crosshair was on nothing. The ray has
	 * to cross the player's hitbox, and the nearest one crossed wins.
	 *
	 * <p>The Aim Cone setting widens that: a player within that many degrees
	 * of the crosshair counts too. One the crosshair is actually on still wins,
	 * and otherwise the one nearest the crosshair does.
	 *
	 * <p>Only players in the tab list count. Servers stand fake players about
	 * as NPCs, often out of sight inside walls or floors, and those are never
	 * listed.
	 */
	private static PlayerEntity lookedAt(MinecraftClient client) {
		ClientPlayerEntity self = client.player;
		if (self == null || client.getNetworkHandler() == null) {
			return null;
		}
		Vec3d eye = self.getEyePos();
		Vec3d look = self.getRotationVec(1.0f);
		Vec3d end = eye.add(look.multiply(RANGE));
		double cone = Math.toRadians(SpogTiersClient.config().tierPeekAimCone);

		PlayerEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		// The nearest to the crosshair of those only the cone takes, used
		// when the crosshair itself is on nobody.
		PlayerEntity nearest = null;
		double nearestOff = Double.MAX_VALUE;
		for (PlayerEntity candidate : self.getEntityWorld().getPlayers()) {
			if (candidate == self || candidate.isSpectator() || candidate.isInvisibleTo(self)) {
				continue;
			}
			if (client.getNetworkHandler().getPlayerListEntry(candidate.getUuid()) == null) {
				continue;
			}
			Box box = candidate.getBoundingBox().expand(AIM_SLACK);
			Optional<Vec3d> hit = box.raycast(eye, end);
			if (hit.isEmpty()) {
				if (cone > 0.0) {
					double off = offCrosshair(eye, look, candidate);
					if (off <= cone && off < nearestOff && self.canSee(candidate)) {
						nearest = candidate;
						nearestOff = off;
					}
				}
				continue;
			}
			double distance = eye.squaredDistanceTo(hit.get());
			if (distance >= bestDistance || !self.canSee(candidate)) {
				continue;
			}
			best = candidate;
			bestDistance = distance;
		}
		return best != null ? best : nearest;
	}

	/**
	 * How far a player is off the crosshair, in radians, measured to the
	 * edge of their body rather than its middle: so a near player, who fills
	 * more of the view, is in the cone sooner than a far one. Out of range is
	 * infinitely far off.
	 */
	private static double offCrosshair(Vec3d eye, Vec3d look, PlayerEntity candidate) {
		Vec3d to = candidate.getBoundingBox().getCenter().subtract(eye);
		double distance = to.length();
		if (distance < 1.0e-4) {
			return 0.0;
		}
		if (distance > RANGE) {
			return Double.MAX_VALUE;
		}
		double angle = Math.acos(Math.clamp(look.dotProduct(to) / distance, -1.0, 1.0));
		double radius = Math.atan2(candidate.getHeight() / 2.0, distance);
		return Math.max(0.0, angle - radius);
	}

	/**
	 * Lays the lines out as a block and draws it.
	 *
	 * <p>Placed the way Relay places its HUD: the anchor is a fraction of the
	 * screen, clamped so the whole block stays on screen at any size, and the
	 * block is drawn under its own scale. Away from the HUD, the empty state
	 * sits centred just above the crosshair, where the rows would have been
	 * looked for.
	 *
	 * <p>Icons are drawn larger than the text, in a column of their own, so
	 * the names beside them line up.
	 */
	private static void draw(DrawContext graphics, TextRenderer font, List<Line> lines,
			SpogTiersConfig config, boolean hud) {
		boolean anyIcon = false;
		for (Line line : lines) {
			anyIcon |= line.icon() != null;
		}
		int iconColumn = anyIcon ? ICON_SIZE + ICON_GAP : 0;

		int labelWidth = 0;
		int tierWidth = 0;
		int contentHeight = 0;
		for (Line line : lines) {
			// A plain line starts at the left edge, under the icons: it is a
			// heading or a note, not a row of the table.
			int indent = line.icon() != null ? iconColumn : 0;
			labelWidth = Math.max(labelWidth, indent + font.getWidth(line.label()));
			if (line.tier() != null) {
				tierWidth = Math.max(tierWidth, font.getWidth(line.tier()));
			}
			contentHeight += line.height(font);
		}
		// The last line's leading is not part of the block.
		contentHeight -= lines.getLast().height(font) - Math.max(
				lines.getLast().icon() != null ? ICON_SIZE : 0, font.fontHeight);
		int contentWidth = labelWidth + (tierWidth > 0 ? TIER_GAP + tierWidth : 0);

		boolean background = !hud || config.tierPeekHudBackground;
		int padding = background ? SporeTheme.HUD_PADDING : 0;
		int width = contentWidth + padding * 2;
		int height = contentHeight + padding * 2;

		float scale = hud ? (float) config.tierPeekHudScale : 1.0f;
		int scaledWidth = Math.round(width * scale);
		int scaledHeight = Math.round(height * scale);
		int baseX;
		int baseY;
		if (hud) {
			baseX = (int) Math.round(config.tierPeekHudX * graphics.getScaledWindowWidth());
			baseY = (int) Math.round(config.tierPeekHudY * graphics.getScaledWindowHeight());
		} else {
			baseX = (graphics.getScaledWindowWidth() - scaledWidth) / 2;
			baseY = graphics.getScaledWindowHeight() / 2 - 12 - scaledHeight;
		}
		baseX = Math.max(EDGE_MARGIN, Math.min(baseX, graphics.getScaledWindowWidth() - scaledWidth - EDGE_MARGIN));
		baseY = Math.max(EDGE_MARGIN, Math.min(baseY, graphics.getScaledWindowHeight() - scaledHeight - EDGE_MARGIN));

		var pose = graphics.getMatrices();
		pose.pushMatrix();
		pose.translate(baseX, baseY);
		pose.scale(scale, scale);
		if (background) {
			SporeDraw.roundedPanel(graphics, 0, 0, width, height, SporeTheme.PANEL_RADIUS,
					panelFill(config.tierPeekHudOpacity), panelBorder(config.tierPeekHudOpacity));
		}
		// A shadow only without a panel, where the text sits on the world.
		boolean shadow = !background;
		int y = padding;
		for (Line line : lines) {
			int rowHeight = line.height(font);
			// Text centred on the row, so it sits level with the larger icon.
			int textY = line.icon() != null ? y + (ICON_SIZE - font.fontHeight) / 2 + 1 : y;
			int x = padding;
			if (line.icon() != null) {
				pose.pushMatrix();
				pose.translate(x, y);
				pose.scale(ICON_SCALE, ICON_SCALE);
				graphics.drawText(font, line.icon(), 0, 0, 0xFFFFFFFF, shadow);
				pose.popMatrix();
				x += iconColumn;
			}
			graphics.drawText(font, line.label(), x, textY, line.labelColor(), shadow);
			if (line.tier() != null) {
				graphics.drawText(font, line.tier(), padding + contentWidth - font.getWidth(line.tier()),
						textY, SporeTheme.MUTED_COLOR, shadow);
			}
			y += rowHeight;
		}
		pose.popMatrix();
	}
}
