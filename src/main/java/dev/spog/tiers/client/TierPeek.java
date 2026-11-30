package dev.spog.tiers.client;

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
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.text.MutableText;
import net.minecraft.entity.player.PlayerEntity;

import java.util.ArrayList;
import java.util.List;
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
	 * Whether an entry can be shown at all: its list must be looked up, and
	 * Hole PvP has a switch of its own besides.
	 */
	public static boolean available(SpogTiersConfig config, Entry entry) {
		if (entry.mode() == Gamemode.HOLE) {
			return config.isHolePvpShown();
		}
		return config.isEnabled(entry.list());
	}

	/** The entries switched on, in the settings' order. */
	public static List<Entry> selected(SpogTiersConfig config) {
		List<Entry> out = new ArrayList<>();
		for (Entry entry : all()) {
			if (config.isPeeked(entry.list(), entry.mode()) && available(config, entry)) {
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
	 * The rows above one player's head, top first, or null for none.
	 *
	 * <p>Only the tiers they hold: a row per unranked mode would stack a
	 * column of dashes over everyone.
	 */
	public static List<Text> worldRows(UUID uuid) {
		SpogTiersConfig config = SpogTiersClient.config();
		List<Text> rows = new ArrayList<>();
		for (Entry entry : selected(config)) {
			Tier tier = tierOf(uuid, entry);
			if (tier == null) {
				continue;
			}
			MutableText row = Text.empty();
			Text icon = TagRenderer.iconFor(entry.list(), entry.mode());
			if (icon != null) {
				row.append(icon).append(" ");
			}
			row.append(TagRenderer.tierText(tier));
			rows.add(row);
		}
		return rows.isEmpty() ? null : rows;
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

	/** One line of the HUD: what it names, and the tier beside it. */
	private record Line(Text label, Text tier, int labelColor) {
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
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		List<Entry> entries = selected(config);
		boolean hud = config.tierPeekDisplay == SpogTiersConfig.TierPeekDisplay.HUD;

		List<Line> lines = new ArrayList<>();
		if (entries.isEmpty()) {
			lines.add(new Line(Text.literal("No gamemodes selected"), null,
					SporeTheme.TITLE_COLOR));
			lines.add(new Line(Text.literal("Configure in Config -> Tier Peek"), null,
					SporeTheme.MUTED_COLOR));
		} else if (hud) {
			PlayerEntity target = QuickTiers.findTarget(client.player);
			if (target == null) {
				return;
			}
			UUID uuid = target.getUuid();
			SpogTiersClient.service().request(uuid);
			lines.add(new Line(Text.literal(target.getGameProfile().name()), null,
					SporeTheme.TITLE_COLOR));
			for (Entry entry : entries) {
				MutableText label = Text.empty();
				Text icon = TagRenderer.iconFor(entry.list(), entry.mode());
				if (icon != null) {
					label.append(icon).append(" ");
				}
				label.append(entry.title());
				Tier tier = tierOf(uuid, entry);
				lines.add(new Line(label,
						tier != null ? TagRenderer.tierText(tier) : Text.literal("-"),
						SporeTheme.LABEL_COLOR));
			}
		} else {
			return;
		}

		draw(graphics, client.textRenderer, lines, config, hud);
	}

	/**
	 * Lays the lines out as a block and draws it.
	 *
	 * <p>Placed the way Relay places its HUD: the anchor is a fraction of the
	 * screen, clamped so the whole block stays on screen at any size, and the
	 * block is drawn under its own scale. Away from the HUD, the empty state
	 * sits centred just above the crosshair, where the rows would have been
	 * looked for.
	 */
	private static void draw(DrawContext graphics, TextRenderer font, List<Line> lines,
			SpogTiersConfig config, boolean hud) {
		int labelWidth = 0;
		int tierWidth = 0;
		for (Line line : lines) {
			labelWidth = Math.max(labelWidth, font.getWidth(line.label()));
			if (line.tier() != null) {
				tierWidth = Math.max(tierWidth, font.getWidth(line.tier()));
			}
		}
		int contentWidth = labelWidth + (tierWidth > 0 ? TIER_GAP + tierWidth : 0);
		int contentHeight = lines.size() * ROW_HEIGHT - (ROW_HEIGHT - font.fontHeight);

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
			SporeDraw.hudPanel(graphics, 0, 0, width, height);
		}
		// A shadow only without a panel, where the text sits on the world.
		boolean shadow = !background;
		for (int i = 0; i < lines.size(); i++) {
			Line line = lines.get(i);
			int y = padding + i * ROW_HEIGHT;
			graphics.drawText(font, line.label(), padding, y, line.labelColor(), shadow);
			if (line.tier() != null) {
				graphics.drawText(font, line.tier(), padding + contentWidth - font.getWidth(line.tier()),
						y, SporeTheme.MUTED_COLOR, shadow);
			}
		}
		pose.popMatrix();
	}
}
