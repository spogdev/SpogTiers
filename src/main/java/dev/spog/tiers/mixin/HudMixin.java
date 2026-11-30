package dev.spog.tiers.mixin;

import dev.spog.tiers.client.TierPeek;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws Tier Peek's HUD over the game's own.
 *
 * <p>A vanilla hook, as on the 26.x branches, so the four stay alike.
 */
@Mixin(InGameHud.class)
public class HudMixin {
	@Inject(method = "render(Lnet/minecraft/client/gui/DrawContext;"
			+ "Lnet/minecraft/client/render/RenderTickCounter;)V", at = @At("TAIL"))
	private void spogtiers$drawTierPeek(DrawContext graphics, RenderTickCounter tickCounter,
			CallbackInfo ci) {
		// F1 hides the HUD, and this is part of it.
		if (MinecraftClient.getInstance().options.hudHidden) {
			return;
		}
		TierPeek.drawHud(graphics);
	}
}
