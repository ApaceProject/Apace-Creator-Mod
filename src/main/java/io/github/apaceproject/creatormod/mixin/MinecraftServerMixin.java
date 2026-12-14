package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.adventure.AdventureRuntime;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Restores an armed adventure playtest before the world's final save: while a
 * playtest runs, the authoring command blocks are removed from the live world
 * (their rules live in the armed session — see {@link AdventureRuntime}), and
 * a save in that state would ship the plate without its authoring blocks
 * forever. {@link MinecraftServer#shutdown()} is the one place every
 * shutdown path funnels through — singleplayer world exit, game quit and the
 * dedicated stop alike — and it runs on the shutdown thread right before the
 * worlds are saved, so the restored authored blocks are exactly what reaches
 * the disk.
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Inject(method = "shutdown", at = @At("HEAD"))
	private void apace$restoreArmedPlaytestBeforeSave(CallbackInfo ci) {
		AdventureRuntime.onServerClosing((MinecraftServer) (Object) this);
	}
}
