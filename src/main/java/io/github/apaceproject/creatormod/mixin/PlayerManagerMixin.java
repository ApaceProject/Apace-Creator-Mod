package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.util.BuildplateWorldStart;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Delivers the buildplate world-start status messages to the host player (they
 * are generated during the server's first tick, before anyone is connected),
 * and shows the adventures-docs hint on every join of a buildplate world.
 */
@Mixin(PlayerManager.class)
public abstract class PlayerManagerMixin {
	@Inject(method = "onPlayerConnect", at = @At("TAIL"))
	private void apace$onPlayerConnect(ClientConnection connection, ServerPlayerEntity player,
			ConnectedClientData clientData, CallbackInfo ci) {
		BuildplateWorldStart.deliverPendingMessages(player);
		BuildplateWorldStart.sendAdventuresHint(player);
	}
}
