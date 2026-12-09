package dev.spog.tiers.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lets a screen that draws at its own scale move the pointer into its space.
 *
 * <p>26.4 carries the pointer on the graphics instead of passing it to each
 * render call, and the widgets read their hovers from there. The profile
 * screen scales its pose, so it sets the scaled pointer for its frame and
 * puts the real one back after.
 */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsPointer {
	@Mutable
	@Accessor("mouseX")
	void spogtiers$setMouseX(int x);

	@Mutable
	@Accessor("mouseY")
	void spogtiers$setMouseY(int y);
}
