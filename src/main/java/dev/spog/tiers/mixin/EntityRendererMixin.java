package dev.spog.tiers.mixin;

import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.client.TierPeek;
import dev.spog.tiers.util.AboveLabel;
import dev.spog.tiers.util.NameShift;
import dev.spog.tiers.util.RowPadding;
import dev.spog.tiers.util.TagRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
		// Tier Peek's rows go up whether or not tags are on: holding its key is
		// asking for them. Cleared whenever the key is up, since a render state
		// is reused from frame to frame.
		AboveLabel.setPeek(state, state.nameTag != null && TierPeek.showsInWorld()
				? TierPeek.worldRows(player.getUUID()) : null);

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
		// The plate is padded here rather than in LabelMixin, which only draws
		// the two extra rows: the plate is vanilla's own and is the widest of
		// the three more often than not, but a long row above it still left it
		// narrower than the rows either side. NameShift is already set from the
		// unpadded halves above, so centring is measured on the real text.
		state.nameTag = RowPadding.plate(state.nameTag, above, below);
		AboveLabel.set(state, above);
		AboveLabel.setBelow(state, below);
	}
}
