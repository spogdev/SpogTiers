package dev.spog.tiers.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The dispatcher a {@link CommandBox} keeps to itself, for {@link ClientCommandsMixin}. */
@Mixin(CommandBox.class)
public interface CommandBoxAccessor {
	@Accessor("dispatcher")
	<C> CommandDispatcher<C> spogtiers$dispatcher();
}
