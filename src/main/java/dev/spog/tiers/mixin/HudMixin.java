package dev.spog.tiers.mixin;

import dev.spog.tiers.client.TierPeek;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws Tier Peek's HUD over the game's own.
 *
 * <p>A vanilla hook rather than Fabric's HUD registry, which PORTING.md
 * explains: Fabric API's submodules cannot always be loaded on 26.x.
 */
@Mixin(Gui.class)
public class HudMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;"
			+ "Lnet/minecraft/client/DeltaTracker;)V", at = @At("TAIL"))
	private void spogtiers$drawTierPeek(GuiGraphicsExtractor graphics, DeltaTracker delta,
			CallbackInfo ci) {
		// F1 hides the HUD, and this is part of it.
		if (Minecraft.getInstance().options.hideGui) {
			return;
		}
		TierPeek.drawHud(graphics);
	}
}
