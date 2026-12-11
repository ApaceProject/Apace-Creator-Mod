package io.github.apaceproject.creatormod.mixin;

import com.mojang.brigadier.CommandDispatcher;
import io.github.apaceproject.creatormod.BuildplateCommand;
import io.github.apaceproject.creatormod.adventure.AdventureCommand;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registers /adventure and /buildplate on integrated (singleplayer/LAN) command trees. */
@Mixin(CommandManager.class)
public abstract class CommandManagerMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void apace$registerCreatorCommands(CommandManager.RegistrationEnvironment environment,
			CommandRegistryAccess commandRegistryAccess, CallbackInfo ci) {
		if (environment != CommandManager.RegistrationEnvironment.DEDICATED) {
			AdventureCommand.register(((CommandManager) (Object) this).getDispatcher());
			BuildplateCommand.register(((CommandManager) (Object) this).getDispatcher());
		}
	}
}
