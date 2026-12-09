package dev.spog.tiers.mixin;

import dev.spog.tiers.client.ClientCommands;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds our client-side commands to the tree the client builds from the
 * server's, so they autocomplete and are not shown as unknown while typing.
 *
 * <p>26.4 moved that tree off the game listener: the commands packet now
 * lands in {@code ClientCommonPacketListenerImpl}, which wraps the dispatcher
 * in a {@link SuggestionBox}. The server rebuilds the tree whenever it resends
 * the packet, so the node is re-registered every time.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public class ClientCommandsMixin {
	@Shadow
	protected SuggestionBox commandSuggestions;

	@Inject(method = "handleCommands", at = @At("TAIL"))
	private void spogtiers$registerClientCommands(ClientboundCommandsPacket packet, CallbackInfo ci) {
		ClientCommands.register(((CommandBoxAccessor) commandSuggestions).spogtiers$dispatcher());
	}
}
