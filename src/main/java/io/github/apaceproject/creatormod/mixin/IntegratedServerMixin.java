package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.adventure.AdventureRuntime;
import io.github.apaceproject.creatormod.util.BuildplateWorldStart;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/**
 * Lets the world-start hook observe the integrated server's ticks: on the first
 * tick of a pending buildplate creation the plate template or imported ZIP is
 * applied (see {@link BuildplateWorldStart}).
 */
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void apace$onTick(BooleanSupplier shouldKeepTicking, CallbackInfo ci) {
		BuildplateWorldStart.onServerTick((MinecraftServer) (Object) this);
		AdventureRuntime.tick((MinecraftServer) (Object) this);
	}
}
