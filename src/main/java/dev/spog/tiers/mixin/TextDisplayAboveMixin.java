package dev.spog.tiers.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.spog.spore.ui.theme.SporeTheme;
import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.compat.NametagTweaks;
import dev.spog.tiers.util.DisplayAbove;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.state.TextDisplayEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Draws the above-name tag over a text-display nametag, as its own strip.
 *
 * <p>The display's own text is left untouched. Vanilla sizes one background
 * quad to the widest line, so folding the tag in as a second line left empty
 * bands of colour beside the shorter of the two. This draws a separate quad
 * sized to the tag alone, sitting directly above, and copies the display's
 * background colour, opacity, alignment and see-through flag so it reads as
 * part of the same label rather than something stuck on top.
 */
@Mixin(DisplayRenderer.TextDisplayRenderer.class)
public abstract class TextDisplayAboveMixin {
	/** Vanilla's line height: nine pixels plus a pixel of leading. */
	private static final int LINE_HEIGHT = 10;

	/** The display's own scale, so our strip sits in the same units. */
	private static final float SCALE = -0.025f;

	@Shadow
	private Display.TextDisplay.CachedInfo splitLines(Component text, int lineWidth) {
		throw new AssertionError("shadow");
	}

	@Inject(method = "submitInner(Lnet/minecraft/client/renderer/entity/state/TextDisplayEntityRenderState;"
			+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IF)V",
			at = @At("TAIL"))
	private void spogtiers$submitAbove(TextDisplayEntityRenderState state, PoseStack poseStack,
			SubmitNodeCollector collector, int light, float partialTick, CallbackInfo ci) {
		if (SpogTiersClient.config() == null) {
			return;
		}
		Component above = SpogTiersClient.config().tagDisplays ? DisplayAbove.get(state) : null;
		List<Component> peek = DisplayAbove.getPeek(state);
		Display.TextDisplay.TextRenderState text = state.textRenderState;
		if ((above == null && peek == null) || text == null || state.cachedInfo == null) {
			return;
		}
		// The y the topmost strip starts at: the display's own top, or the
		// tag strip's when there is one.
		float top = above == null ? 0.0f : submitAbove(state, poseStack, collector, light,
				partialTick, above, text);
		if (peek != null) {
			submitPeek(state, poseStack, collector, light, partialTick, peek, text, top);
		}
	}

	/**
	 * The tag strip over the display.
	 *
	 * @return the y its top edge sits at, for anything stacked above it
	 */
	private float submitAbove(TextDisplayEntityRenderState state, PoseStack poseStack,
			SubmitNodeCollector collector, int light, float partialTick, Component above,
			Display.TextDisplay.TextRenderState text) {

		// Laid out with the display's own splitter, so the tag wraps and
		// measures exactly as its text would.
		Display.TextDisplay.CachedInfo info = splitLines(above, text.lineWidth());
		if (info.lines().isEmpty()) {
			return 0.0f;
		}

		byte flags = text.flags();
		boolean seeThrough = (flags & Display.TextDisplay.FLAG_SEE_THROUGH) != 0;
		boolean defaultBackground = (flags & Display.TextDisplay.FLAG_USE_DEFAULT_BACKGROUND) != 0;
		Display.TextDisplay.Align align = Display.TextDisplay.getAlign(flags);

		int opacity = text.textOpacity().get(partialTick);
		int background = defaultBackground
				? (int) (Minecraft.getInstance().gameRenderer.getGameRenderState()
						.optionsRenderState.getBackgroundOpacity(0.25f) * 255.0f) << 24
				: text.backgroundColor().get(partialTick);

		int ourHeight = info.lines().size() * LINE_HEIGHT - 1;

		// Auto Expand: the strip is normally only as wide as its own text, so
		// a short tag over a long display leaves two boxes of different widths
		// stacked on each other. Widened to the display's own text instead --
		// set directly rather than padded with spaces, because unlike the
		// nameplate this background is a quad we size ourselves.
		int stripWidth = info.width();
		if (SpogTiersClient.config().tagLayout.autoExpand) {
			stripWidth = Math.max(stripWidth, state.cachedInfo.width());
		}

		// Vanilla never pushes here, so at TAIL the matrix is already rotated,
		// scaled and translated into the display's text space -- rotating and
		// scaling again would put this strip somewhere else entirely. It only
		// needs moving up, in the units that space already uses.
		poseStack.pushPose();
		poseStack.last().pose().translate(
				(state.cachedInfo.width() - stripWidth) / 2.0f,
				-(ourHeight + 1),
				0.0f);

		if ((background & 0xFC000000) != 0) {
			int width = stripWidth;
			int height = ourHeight;
			collector.submitCustomGeometry(poseStack,
					seeThrough ? RenderTypes.textBackgroundSeeThrough() : RenderTypes.textBackground(),
					(matrix, buffer) -> background(matrix, buffer, background, light, width, height));
		}

		var ordered = collector.order(background != 0 ? 1 : 0);
		// The display's own shadow flag, which is what Auto follows so the rows
		// match the tag they hang off. Shown and Hidden override it outright:
		// the setting is a direct answer about our own text, and anding the
		// two together left Shown unable to draw a shadow on a display that
		// had the flag off -- the dropdown said Shown and nothing changed.
		boolean displayShadow = (flags & Display.TextDisplay.FLAG_SHADOW) != 0;
		boolean shadow = NametagTweaks.textShadow(displayShadow);
		int line = 0;
		for (Display.TextDisplay.CachedLine cached : info.lines()) {
			float x = switch (align) {
				case LEFT -> 0.0f;
				case RIGHT -> stripWidth - cached.width();
				default -> (stripWidth - cached.width()) / 2.0f;
			};
			ordered.submitText(poseStack, x, line * LINE_HEIGHT, cached.contents(),
					shadow,
					seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL,
					0, opacity << 24 | 0xFFFFFF, light, 0);
			line++;
		}
		poseStack.popPose();
		return -(ourHeight + 1);
	}

	/**
	 * Tier Peek's rows, as one strip stacked over whatever is already on top.
	 *
	 * <p>Centred over the display, padded to the widest row, and on whichever
	 * backdrop the setting picks: SporeUI's HUD colour, none, or the
	 * display's own.
	 *
	 * @param top the y of the topmost strip already drawn
	 */
	private void submitPeek(TextDisplayEntityRenderState state, PoseStack poseStack,
			SubmitNodeCollector collector, int light, float partialTick, List<Component> rows,
			Display.TextDisplay.TextRenderState text, float top) {
		Font font = Minecraft.getInstance().font;
		byte flags = text.flags();
		boolean seeThrough = (flags & Display.TextDisplay.FLAG_SEE_THROUGH) != 0;
		boolean defaultBackground = (flags & Display.TextDisplay.FLAG_USE_DEFAULT_BACKGROUND) != 0;
		int displayBackground = defaultBackground
				? (int) (Minecraft.getInstance().gameRenderer.gameRenderState()
						.optionsRenderState.getBackgroundOpacity(0.25f) * 255.0f) << 24
				: text.backgroundColor().get(partialTick);
		int background = switch (SpogTiersClient.config().tierPeekWorldBackground) {
			case SPOGTIERS -> SporeTheme.HUD_FILL;
			case OFF -> 0;
			case MATCH_NAMETAG -> displayBackground;
		};
		int opacity = text.textOpacity().get(partialTick);

		int width = 0;
		for (Component row : rows) {
			width = Math.max(width, font.width(row));
		}
		int height = rows.size() * LINE_HEIGHT - 1;
		Font.DisplayMode mode = seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;

		poseStack.pushPose();
		poseStack.last().pose().translate(
				(state.cachedInfo.width() - width) / 2.0f,
				top - (height + 1),
				0.0f);
		if ((background & 0xFC000000) != 0) {
			collector.submitTextBackground(poseStack, -1.0f, -1.0f, width, height,
					background, mode, light);
		}
		var ordered = collector.order(background != 0 ? 1 : 0);
		boolean shadow = NametagTweaks.textShadow((flags & Display.TextDisplay.FLAG_SHADOW) != 0);
		for (int i = 0; i < rows.size(); i++) {
			Component row = rows.get(i);
			ordered.submitText(poseStack, (width - font.width(row)) / 2.0f, i * LINE_HEIGHT,
					row.getVisualOrderText(), shadow, mode,
					0, opacity << 24 | 0xFFFFFF, light, 0);
		}
		poseStack.popPose();
	}

	/** The background quad, in the same shape vanilla builds for its own. */
	private static void background(PoseStack.Pose matrix, VertexConsumer consumer,
			int colour, int light, int width, int height) {
		consumer.addVertex(matrix, -1.0f, -1.0f, 0.0f).setColor(colour).setLight(light);
		consumer.addVertex(matrix, -1.0f, height, 0.0f).setColor(colour).setLight(light);
		consumer.addVertex(matrix, width, height, 0.0f).setColor(colour).setLight(light);
		consumer.addVertex(matrix, width, -1.0f, 0.0f).setColor(colour).setLight(light);
	}
}
