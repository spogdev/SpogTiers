package dev.spog.tiers.mixin;

import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.client.TierPeek;
import dev.spog.tiers.client.TierPeekWorld;
import dev.spog.tiers.util.AboveLabel;
import dev.spog.tiers.util.NameShift;
import dev.spog.tiers.util.EssentialNameplate;
import dev.spog.tiers.util.RowPadding;
import dev.spog.tiers.util.TagRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Rewrites the display name carried on the render state so the in-world
 * nametag shows the tier badge. 1.21.5+ builds nametags from the render state
 * rather than the entity, so this is the one place both the label and any
 * downstream consumers read it from.
 */
@Mixin(EntityRenderer.class)
public class EntityRendererMixin {
	@Inject(method = "updateRenderState", at = @At("TAIL"))
	private void spogtiers$tagNameplate(Entity entity, EntityRenderState state, float tickDelta,
			CallbackInfo ci) {
		if (SpogTiersClient.config() == null || !(entity instanceof PlayerEntity player)) {
			return;
		}
		// Tier Peek's rows go up whether or not tags are on, and whether or not
		// there is a nametag: holding its key is asking for them. Cleared
		// whenever the key is up, since a render state is reused from frame
		// to frame.
		AboveLabel.setPeek(state, TierPeek.worldRows(player));

		if (!SpogTiersClient.config().showNametags || state.displayName == null) {
			return;
		}
		// Split from the bare name, before it is replaced: passing the tagged
		// name back in would tag it a second time and measure the wrong halves.
		Text bare = state.displayName;
		Text[] around = TagRenderer.aroundName(player.getUuid(), bare);
		NameShift.set(state, around == null ? null : around[0],
				around == null ? null : around[1]);
		// Stashed rather than folded into the name: this version has no second
		// label line of its own, so LabelMixin submits one, and a newline in
		// the name would share the name's single background.
		state.displayName = TagRenderer.withTag(player.getUuid(), bare);
		Text above = TagRenderer.aboveTag(player.getUuid());
		Text below = TagRenderer.belowTag(player.getUuid());
		// Auto Expand pads all three rows here, together, out to the widest:
		// the plate is vanilla's own and is set on the render state, and the
		// rows AboveLabelRenderer draws are measured the same way at the same
		// time. The plate is measured as Essential draws it, its strips and
		// icon included, and padded by that much less, so it finishes level
		// with the rows. NameShift is already set from the unpadded halves
		// above, so centring is measured on the real text.
		int essential = EssentialNameplate.plateExtra(player);
		int widest = RowPadding.widest(state.displayName, above, below, essential);
		if (widest > 0) {
			state.displayName = RowPadding.pad(state.displayName, widest - essential);
			above = RowPadding.pad(above, widest);
			below = RowPadding.pad(below, widest);
		}
		AboveLabel.set(state, above);
		AboveLabel.setBelow(state, below);
	}

	/**
	 * Tier Peek's card, after the entity itself. Here rather than with the
	 * nametag, which is only drawn when there is one: servers that float
	 * their own name over a player hide the vanilla plate. At the tail the
	 * matrices are back at the entity's origin, every renderer having popped
	 * what it pushed.
	 */
	@Inject(method = "render(Lnet/minecraft/client/render/entity/state/EntityRenderState;"
			+ "Lnet/minecraft/client/util/math/MatrixStack;"
			+ "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;"
			+ "Lnet/minecraft/client/render/state/CameraRenderState;)V",
			at = @At("TAIL"))
	private void spogtiers$submitTierPeek(EntityRenderState state, MatrixStack matrices,
			OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
		List<TierPeek.WorldRow> rows = AboveLabel.getPeek(state);
		if (rows != null) {
			TierPeekWorld.submit(state, rows, matrices, queue, camera);
		}
	}
}
