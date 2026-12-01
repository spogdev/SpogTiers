package dev.spog.tiers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.spog.spore.ui.theme.SporeTheme;
import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.compat.NametagTweaks;
import dev.spog.tiers.config.SpogTiersConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;

import java.util.List;

/**
 * Draws Tier Peek's in-world rows as a card of their own beside a player.
 *
 * <p>Independent of the nametag: servers often hide the vanilla plate and
 * float a text display instead, and a card hung off the plate vanished with
 * it. This one is anchored to the player's own body, above the head or out to
 * one side, and faces the camera the way a nametag does.
 *
 * <p>Everything is drawn through the text feature -- the card's panel as text
 * backgrounds, the rows as text -- so it is depth-sorted with the nametags.
 * Custom geometry is drawn after every translucent phase and rejected water
 * and glass behind it.
 */
public final class TierPeekWorld {
	/** Vanilla's nameplate scale: one font pixel is this many blocks. */
	private static final float SCALE = 0.025f;
	/** The pitch of the rows: nine pixels of text and one of leading. */
	private static final int ROW_HEIGHT = 10;
	/** The gap between an icon and what follows it. */
	private static final int ICON_GAP = 3;
	/** The gap between a gamemode's name and its tier. */
	private static final int TIER_GAP = 8;
	/** Vanilla's text colour for the pass that shows through walls. */
	private static final int FAINT = 0x80FFFFFF;
	/** Vanilla's text colour for the pass that shows when in view. */
	private static final int SOLID = 0xFFFFFFFF;
	/** Vanilla's emission for the in-view pass, so text never sits in shadow. */
	private static final int EMISSION = 2;

	private TierPeekWorld() {
	}

	/**
	 * Draws one player's card.
	 *
	 * @param poseStack at the entity's origin, as the entity renderer leaves it
	 */
	public static void submit(EntityRenderState state, List<TierPeek.WorldRow> rows,
			PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		SpogTiersConfig config = SpogTiersClient.config();
		if (config == null || rows == null || rows.isEmpty()) {
			return;
		}
		Font font = Minecraft.getInstance().font;

		// Columns: icons, then names when shown, then tiers. Tiers line up on
		// the right when there are names to their left, and follow the icon
		// directly when there are not.
		int iconWidth = 0;
		int nameWidth = 0;
		int tierWidth = 0;
		for (TierPeek.WorldRow row : rows) {
			if (row.icon() != null) {
				iconWidth = Math.max(iconWidth, font.width(row.icon()));
			}
			if (row.name() != null) {
				nameWidth = Math.max(nameWidth, font.width(row.name()));
			}
			tierWidth = Math.max(tierWidth, font.width(row.tier()));
		}
		int iconColumn = iconWidth > 0 ? iconWidth + ICON_GAP : 0;
		int nameColumn = nameWidth > 0 ? nameWidth + TIER_GAP : 0;
		int contentWidth = iconColumn + nameColumn + tierWidth;
		int contentHeight = rows.size() * ROW_HEIGHT - 1;

		SpogTiersConfig.TierPeekBackground background = config.tierPeekWorldBackground;
		// The HUD's padding on the HUD's panel; a nametag's single pixel on a
		// nametag's backdrop.
		int padding = switch (background) {
			case SPOGTIERS -> SporeTheme.HUD_PADDING;
			case MATCH_NAMETAG -> 1;
			case OFF -> 0;
		};
		int width = contentWidth + padding * 2;
		int height = contentHeight + padding * 2;

		// The card's corner in its own pixels, from the anchor: above sits on
		// the anchor and is centred over it; the sides are centred on it
		// vertically and grow away from the body.
		SpogTiersConfig.TierPeekPosition position = config.tierPeekWorldPosition;
		float left = switch (position) {
			case ABOVE -> -width / 2.0f;
			case LEFT -> -width;
			case RIGHT -> 0.0f;
		};
		float top = position == SpogTiersConfig.TierPeekPosition.ABOVE ? -height : -height / 2.0f;

		float distance = (float) config.tierPeekWorldDistance;
		poseStack.pushPose();
		if (position == SpogTiersConfig.TierPeekPosition.ABOVE) {
			poseStack.translate(0.0f, state.boundingBoxHeight + distance, 0.0f);
			poseStack.mulPose(camera.orientation);
		} else {
			// Level with the eyes, then out to the side as the camera sees it,
			// so left and right stay left and right from any angle.
			poseStack.translate(0.0f, state.eyeHeight, 0.0f);
			poseStack.mulPose(camera.orientation);
			float side = state.boundingBoxWidth / 2.0f + distance;
			poseStack.translate(position == SpogTiersConfig.TierPeekPosition.LEFT ? -side : side,
					0.0f, 0.0f);
		}
		poseStack.scale(SCALE, -SCALE, SCALE);
		poseStack.translate(left, top, 0.0f);

		// Shown through walls the way a nametag is, unless they are sneaking.
		boolean seeThrough = !state.isDiscrete;
		Font.DisplayMode backgroundMode = seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;
		int light = state.lightCoords;
		switch (background) {
			case SPOGTIERS -> hudPanel(collector, poseStack, width, height, backgroundMode, light,
					config.tierPeekWorldOpacity);
			case MATCH_NAMETAG -> {
				int vanilla = (int) (Minecraft.getInstance().gameRenderer.getGameRenderState()
						.optionsRenderState.getBackgroundOpacity(0.25f) * 255.0f) << 24;
				int color = NametagTweaks.background(vanilla, seeThrough);
				if ((color & 0xFC000000) != 0) {
					textBackground(collector, poseStack, 0.0f, 0.0f, width, height, color,
							backgroundMode, light);
				}
			}
			case OFF -> {
			}
		}

		var text = collector.order(1);
		boolean shadow = NametagTweaks.textShadow(false);
		for (int i = 0; i < rows.size(); i++) {
			TierPeek.WorldRow row = rows.get(i);
			float y = padding + i * ROW_HEIGHT;
			float x = padding;
			if (row.icon() != null) {
				text(text, poseStack, row.icon(), x, y, shadow, seeThrough, light);
			}
			x += iconColumn;
			if (row.name() != null) {
				text(text, poseStack, row.name(), x, y, shadow, seeThrough, light);
			}
			float tierX = nameColumn > 0
					? padding + contentWidth - font.width(row.tier())
					: x;
			text(text, poseStack, row.tier(), tierX, y, shadow, seeThrough, light);
		}
		poseStack.popPose();
	}

	/** One piece of text, in vanilla's nametag passes. */
	private static void text(OrderedSubmitNodeCollector queue, PoseStack poseStack, Component text,
			float x, float y, boolean shadow, boolean seeThrough, int light) {
		var ordered = text.getVisualOrderText();
		if (seeThrough) {
			queue.submitText(poseStack, x, y, ordered, shadow, Font.DisplayMode.SEE_THROUGH,
					light, FAINT, 0, 0);
			queue.submitText(poseStack, x, y, ordered, shadow, Font.DisplayMode.NORMAL,
					LightCoordsUtil.lightCoordsWithEmission(light, EMISSION), SOLID, 0, 0);
		} else {
			queue.submitText(poseStack, x, y, ordered, shadow, Font.DisplayMode.NORMAL,
					light, SOLID, 0, 0);
		}
	}

	/**
	 * The HUD's rounded, bordered panel, pixel for pixel, as SporeUI draws it
	 * on screen: rows stepped in at the corners, a one-pixel border all
	 * round.
	 *
	 * <p>Built from strips that never overlap, merging runs of identical rows,
	 * so every pixel is blended exactly once.
	 */
	private static void hudPanel(SubmitNodeCollector collector, PoseStack poseStack, int width,
			int height, Font.DisplayMode mode, int light, int opacity) {
		int fill = TierPeek.panelFill(opacity);
		// The border laid over the fill, as one colour. The pieces are drawn
		// side by side rather than stacked, because two translucent quads in
		// the same place would each blend in and the edge would come out
		// darker than the HUD's.
		int edgeColor = over(TierPeek.panelBorder(opacity), fill);
		int radius = Math.min(SporeTheme.PANEL_RADIUS, height / 2);
		int start = 0;
		while (start < height) {
			int inset = inset(start, height, radius);
			boolean edge = start == 0 || start == height - 1;
			int end = start + 1;
			// Rows alike in inset and kind are one strip.
			while (end < height && !(end == 0 || end == height - 1)
					&& !edge && inset(end, height, radius) == inset) {
				end++;
			}
			if (edge) {
				// The top and bottom rows are border from end to end.
				textBackground(collector, poseStack, inset, start, width - inset, end,
						edgeColor, mode, light);
			} else {
				textBackground(collector, poseStack, inset, start, inset + 1, end,
						edgeColor, mode, light);
				textBackground(collector, poseStack, inset + 1, start, width - inset - 1, end,
						fill, mode, light);
				textBackground(collector, poseStack, width - inset - 1, start, width - inset, end,
						edgeColor, mode, light);
			}
			start = end;
		}
	}

	/**
	 * A backdrop rectangle in the text backdrop's own render type.
	 *
	 * <p>This version has no text-background submit, so the quad is drawn as
	 * custom geometry, the way the text-display rows draw theirs. The vertex
	 * order is theirs too: wound the other way it is back-face culled.
	 */
	private static void textBackground(SubmitNodeCollector collector, PoseStack poseStack,
			float x0, float y0, float x1, float y1, int colour, Font.DisplayMode mode, int light) {
		collector.submitCustomGeometry(poseStack,
				mode == Font.DisplayMode.SEE_THROUGH
						? RenderTypes.textBackgroundSeeThrough() : RenderTypes.textBackground(),
				(matrix, buffer) -> quad(matrix, buffer, x0, y0, x1, y1, colour, light));
	}

	private static void quad(PoseStack.Pose matrix, VertexConsumer consumer, float x0, float y0,
			float x1, float y1, int colour, int light) {
		consumer.addVertex(matrix, x0, y0, 0.0f).setColor(colour).setLight(light);
		consumer.addVertex(matrix, x0, y1, 0.0f).setColor(colour).setLight(light);
		consumer.addVertex(matrix, x1, y1, 0.0f).setColor(colour).setLight(light);
		consumer.addVertex(matrix, x1, y0, 0.0f).setColor(colour).setLight(light);
	}

	/** How far a row of the panel steps in from each side: SporeUI's corner. */
	private static int inset(int row, int height, int radius) {
		int fromEdge = Math.min(row, height - 1 - row);
		return fromEdge < radius ? radius - fromEdge : 0;
	}

	/** {@code top} blended over {@code bottom}, both ARGB. */
	private static int over(int top, int bottom) {
		float ta = (top >>> 24) / 255.0f;
		float ba = (bottom >>> 24) / 255.0f;
		float a = ta + ba * (1.0f - ta);
		if (a <= 0.0f) {
			return 0;
		}
		int out = Math.round(a * 255.0f) << 24;
		for (int shift = 0; shift <= 16; shift += 8) {
			float tc = (top >> shift & 0xFF) * ta;
			float bc = (bottom >> shift & 0xFF) * ba * (1.0f - ta);
			out |= Math.round((tc + bc) / a) << shift;
		}
		return out;
	}
}
