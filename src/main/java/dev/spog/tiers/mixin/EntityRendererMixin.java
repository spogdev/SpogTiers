package dev.spog.tiers.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.client.TierPeek;
import dev.spog.tiers.client.TierPeekWorld;
import dev.spog.tiers.util.AboveLabel;
import dev.spog.tiers.util.EssentialNameplate;
import dev.spog.tiers.util.NameShift;
import dev.spog.tiers.util.RowPadding;
import dev.spog.tiers.util.TagRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Rewrites the name carried on the render state so the in-world nametag shows
 * the tier badge.
 *
 * <p>Mojmap differences from the 1.21.x branches: the method is
 * {@code extractRenderState} (yarn {@code updateRenderState}) and the field is
 * {@code nameTag} (yarn {@code displayName}).
 */
@Mixin(EntityRenderer.class)
public class EntityRendererMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void spogtiers$tagNameplate(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
		if (SpogTiersClient.config() == null || !(entity instanceof Player player)) {
			return;
		}
		// Tier Peek's rows go up whether or not tags are on, and whether or not
		// there is a nametag: holding its key is asking for them. Cleared
		// whenever the key is up, since a render state is reused from frame
		// to frame.
		AboveLabel.setPeek(state, TierPeek.worldRows(player));

		if (!SpogTiersClient.config().showNametags || state.nameTag == null) {
			return;
		}
		// Split from the bare name, before it is replaced: passing the tagged
		// name back in would tag it a second time and measure the wrong halves.
		Component bare = state.nameTag;
		Component[] around = TagRenderer.aroundName(player.getUUID(), bare);
		NameShift.set(state, around == null ? null : around[0],
				around == null ? null : around[1]);
		state.nameTag = TagRenderer.withTag(player.getUUID(), bare);
		// Stashed for LabelMixin rather than put in scoreText: vanilla draws
		// that field under the name, since it is the scoreboard line.
		Component above = TagRenderer.aboveTag(player.getUUID());
		Component below = TagRenderer.belowTag(player.getUUID());
		// Auto Expand pads all three rows here, together, out to the widest:
		// the plate is vanilla's own and is set on the render state, and the
		// rows LabelMixin draws are measured the same way at the same time.
		// The plate is measured as Essential draws it, its strips and icon
		// included, and padded by that much less, so it finishes level with
		// the rows. NameShift is already set from the unpadded halves above,
		// so centring is measured on the real text.
		int essential = EssentialNameplate.plateExtra(player);
		int widest = RowPadding.widest(state.nameTag, above, below, essential);
		if (widest > 0) {
			state.nameTag = RowPadding.pad(state.nameTag, widest - essential);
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
	 * pose is back at the entity's origin, every renderer having popped what
	 * it pushed.
	 */
	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"
			+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
			+ "Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At("TAIL"))
	private void spogtiers$submitTierPeek(EntityRenderState state, PoseStack poseStack,
			SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
		List<TierPeek.WorldRow> rows = AboveLabel.getPeek(state);
		if (rows != null) {
			TierPeekWorld.submit(state, rows, poseStack, collector, camera);
		}
	}
}
