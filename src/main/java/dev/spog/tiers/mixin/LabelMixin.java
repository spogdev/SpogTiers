package dev.spog.tiers.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.spog.spore.ui.theme.SporeTheme;
import dev.spog.tiers.compat.NametagTweaks;
import dev.spog.tiers.util.AboveLabel;
import dev.spog.tiers.util.NameShift;
import dev.spog.tiers.util.RowPadding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Draws the above-name tag as its own line, stacked over the nameplate.
 *
 * <p>Drawn through {@code submitText} rather than {@code submitNameTag}. The
 * two look the same -- the same font, backdrop and pair of passes -- but a
 * name-tag submit is what other mods hook to decorate a nameplate, and each
 * of them would decorate every row: Essential paints its icon and padding on
 * every name-tag submit it sees. A text submit is nobody's nameplate.
 *
 * <p>The backdrop is the font's own, carried by the first text pass only. A
 * box on the second pass would paint over what the first drew, icons included.
 *
 * <p>Everything else copies vanilla's nameplate so the line looks like part
 * of it: the same anchor, camera billboarding and scale, the same backdrop
 * opacity option, and the same two text passes -- faint through walls, solid
 * when in view -- with the same colours and emissive light.
 *
 * <p>The render state's {@code scoreText} would have been the obvious home,
 * but vanilla draws that <em>under</em> the name -- it is the scoreboard line.
 */
@Mixin(EntityRenderer.class)
public class LabelMixin {
	/**
	 * One line up, in font pixels: nine of text plus the backdrop's pixel of
	 * margin, so this line's box ends exactly where the name's begins.
	 */
	private static final int LINE_OFFSET = -10;

	/**
	 * How far vanilla lifts the name when a scoreboard line sits under it.
	 *
	 * <p>It draws the score at the attachment point and then translates the
	 * pose by {@code 9 * 1.15 * 0.025} before drawing the name, so the two do
	 * not overlap. Our rows rebuild the frame from the attachment point rather
	 * than inheriting that translate, so without this they stay at the old
	 * height while the plate between them rises -- the bottom row landing on
	 * top of the score.
	 *
	 * <p>In font pixels, since that is the space the rows are drawn in: the
	 * 0.025 is the scale already applied below.
	 */
	private static final float SCORE_LIFT = 9.0f * 1.15f;

	/** Vanilla's nameplate scale: one font pixel is this many blocks. */
	private static final float SCALE = 0.025f;

	/** Vanilla's text colour for the pass that shows through walls. */
	private static final int FAINT = 0x80FFFFFF;

	/** Vanilla's text colour for the pass that shows when in view. */
	private static final int SOLID = 0xFFFFFFFF;

	/** Vanilla's emission for the in-view pass, so text never sits in shadow. */
	private static final int EMISSION = 2;


	@Inject(method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"
			+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
			+ "Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V",
			at = @At("TAIL"))
	private void spogtiers$submitAboveLabel(EntityRenderState state, PoseStack poseStack,
			SubmitNodeCollector collector, CameraRenderState camera, int offset,
			CallbackInfo ci) {
		Component above = AboveLabel.get(state);
		Component below = AboveLabel.getBelow(state);
		List<Component> peek = AboveLabel.getPeek(state);
		Vec3 attachment = state.nameTagAttachment;
		if ((above == null && below == null && peek == null) || attachment == null) {
			return;
		}
		// Nothing without a name to hang off: when that mod is hiding the
		// plate, rows floating on their own read as a bug.
		if (NametagTweaks.hidden()) {
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();
		Font font = minecraft.font;
		boolean seeThrough = !state.isDiscrete;
		int light = state.lightCoords;
		// The plate's own colour when that mod is setting one, so a row does
		// not sit on vanilla's translucent black under a recoloured name.
		// Which of its two branches applies depends on the pass, so the
		// choice is made per row rather than once here.
		int vanillaBackground = (int) (minecraft.gameRenderer.getGameRenderState()
				.optionsRenderState.getBackgroundOpacity(0.25f) * 255.0f) << 24;
		int background = NametagTweaks.background(vanillaBackground, seeThrough);

		// The same frame vanilla builds for the name: anchored at the label
		// point, turned to face the camera, and scaled so that one unit is one
		// font pixel with y running downwards.
		// Nametag Tweaks moves and resizes the plate itself by wrapping
		// vanilla's own drawing, which our rows never go through. Reading the
		// same numbers keeps the three lines together instead of leaving two
		// of them at the old height and size.
		float tweakScale = NametagTweaks.scale();
		poseStack.pushPose();
		poseStack.translate(attachment.x, attachment.y + 0.5, attachment.z);
		poseStack.mulPose(camera.orientation);
		poseStack.scale(SCALE * tweakScale, -SCALE * tweakScale, SCALE * tweakScale);

		// Centred over the name rather than over the whole plate, when asked:
		// the middle row's own width includes its tiers, so a long tier on one
		// side would otherwise push the other rows off to the side of the name.
		float shift = nameShift(state, font);
		// The mod moves the plate by changing the y it hands the font, inside
		// the nameplate's own renderer. Our rows go through a different path,
		// so the same subtraction is applied here or they stay put while the
		// plate rises.
		float raise = NametagTweaks.offset();
		// Up by a row when a scoreboard objective is shown under the name, so
		// the three rows stay together with the plate vanilla has just moved.
		if (state.scoreText != null) {
			raise += SCORE_LIFT;
		}
		// Every row out to the width of the widest, when asked. The backdrop
		// is the font's and is only as wide as the text it is given, so three
		// rows of different lengths stack up as a ragged set of boxes. The
		// plate itself is padded where it is set, on the render state.
		int widest = RowPadding.widest(state.nameTag, above, below);
		if (above != null) {
			line(collector, poseStack, font, RowPadding.row(above, widest),
					offset + LINE_OFFSET - raise, shift,
					seeThrough, light, background);
		}
		// One line below the name rather than above it, by the same pitch, so
		// the three rows are evenly spaced whichever of them are filled.
		if (below != null) {
			line(collector, poseStack, font, RowPadding.row(below, widest),
					offset - LINE_OFFSET - raise, shift,
					seeThrough, light, background);
		}
		if (peek != null) {
			peekRows(collector, poseStack, font, peek, offset - raise + (above != null ? LINE_OFFSET : 0),
					shift, seeThrough, light, background);
		}
		poseStack.popPose();
	}

	/**
	 * Tier Peek's rows, stacked upward from the top of the rows already there.
	 *
	 * <p>Padded to the widest of themselves, so they read as one column, and
	 * on whichever backdrop the setting picks: SporeUI's HUD colour, none, or
	 * the plate's own.
	 *
	 * @param top the y of the topmost row already drawn
	 */
	private static void peekRows(SubmitNodeCollector collector, PoseStack poseStack, Font font,
			List<Component> rows, float top, float shift, boolean seeThrough, int light,
			int plateBackground) {
		var config = dev.spog.tiers.SpogTiersClient.config();
		int background = switch (config.tierPeekWorldBackground) {
			case SPOGTIERS -> SporeTheme.HUD_FILL;
			case OFF -> 0;
			case MATCH_NAMETAG -> plateBackground;
		};
		int widest = 0;
		for (Component row : rows) {
			widest = Math.max(widest, font.width(row));
		}
		for (int i = 0; i < rows.size(); i++) {
			float y = top + (rows.size() - i) * LINE_OFFSET;
			line(collector, poseStack, font, RowPadding.pad(rows.get(i), widest), y, shift,
					seeThrough, light, background);
		}
	}

	/**
	 * How far the extra rows move to sit over the name, in font pixels.
	 *
	 * <p>Zero unless the layout asks for it. The name plate is centred on its
	 * whole text, so the name's own middle is offset from that by half of
	 * whatever sits either side of it; moving the other rows by the same
	 * amount lines all three up on the name.
	 */
	private static float nameShift(EntityRenderState state, Font font) {
		var config = dev.spog.tiers.SpogTiersClient.config();
		if (config == null || !config.tagLayout.centerOnName) {
			return 0.0f;
		}
		Component before = NameShift.before(state);
		Component after = NameShift.after(state);
		int left = before == null ? 0 : font.width(before);
		int right = after == null ? 0 : font.width(after);
		return (left - right) / 2.0f;
	}

	/**
	 * One extra row: both text passes, the first carrying the backdrop.
	 *
	 * <p>The backdrop is handed to the font rather than drawn as our own
	 * geometry. Both were tried, and the difference is which phase draws
	 * them: {@code renderTranslucentFeatures} runs the name tags, then the
	 * text, and custom geometry last. A depth-writing quad in that last phase
	 * went down after every phase before it, so water behind a row was
	 * rejected against depth the box had already written -- while the plate
	 * beside it, drawn on the name-tag phase and depth-sorted with the rest,
	 * composited over the water properly.
	 *
	 * <p>Only the first pass carries it. The box spans the whole line, so a
	 * second one paints over what the first pass drew; and every text render
	 * type shares a buffer flushed on each type change, which makes the tier
	 * icons -- from their own texture -- a separate flush for a later box to
	 * land on. That is what buried the icons when both passes carried one.
	 */
	private static void line(SubmitNodeCollector collector, PoseStack poseStack, Font font,
			Component text, float y, float shift, boolean seeThrough, int light,
			int background) {
		int width = font.width(text);
		float x = -width / 2.0f + shift;

		FormattedCharSequence ordered = text.getVisualOrderText();
		// False for the tag's own state: vanilla draws a player nameplate with
		// drop shadow off -- NameTagFeatureRenderer passes a constant false to
		// drawInBatch -- so under Auto these rows go without one and match it.
		// Shown and Hidden ignore this, and Nametag Tweaks overrides it.
		boolean shadow = NametagTweaks.textShadow(false);
		var queue = collector.order(0);
		// The font's own backdrop, not a quad of ours.
		//
		// Ours was custom geometry, and the two are drawn by different
		// phases: renderTranslucentFeatures runs the name tags, then the
		// text, and custom geometry last of all. A depth-writing quad in that
		// last phase went down after everything in the phases before it, so
		// water behind the row was rejected against depth our box had already
		// written -- while the plate beside it, drawn on the name-tag phase
		// and sorted back to front with the rest of them, composited over the
		// water correctly. That is the whole of the difference the two
		// showed.
		//
		// Only the first pass carries it. The background is a box the width
		// of the whole line, so a second pass carrying one paints over what
		// the first pass drew -- and every text render type shares one
		// buffer, so the tier icons, coming from their own texture, are a
		// separate flush that a later box lands on top of. That is what used
		// to bury the icons, and why the second pass is given nothing to
		// draw behind it.
		if (seeThrough) {
			queue.submitText(poseStack, x, y, ordered, shadow, Font.DisplayMode.SEE_THROUGH,
					light, FAINT, background, 0);
			queue.submitText(poseStack, x, y, ordered, shadow, Font.DisplayMode.NORMAL,
					LightCoordsUtil.lightCoordsWithEmission(light, EMISSION), SOLID, 0, 0);
		} else {
			queue.submitText(poseStack, x, y, ordered, shadow, Font.DisplayMode.NORMAL,
					light, FAINT, background, 0);
		}
	}

}
