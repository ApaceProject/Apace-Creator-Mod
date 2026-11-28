package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.util.BuildplatePresets;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.world.gen.WorldPreset;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Names the Buildplate world type in the world-type cycle button.
 *
 * <p>{@link WorldCreator.WorldType#getName} derives the label from the preset's
 * registry key ({@code generator.<namespace>.<path>}); our programmatic preset
 * is a keyless direct entry and would fall through to the "generator.custom"
 * ("Custom") label. The translation key used here is exactly the one a JSON
 * preset with the same id would get, so {@code generator.apace_creator.buildplate}
 * stays the single source of the display name.
 */
@Mixin(WorldCreator.WorldType.class)
public abstract class WorldCreatorWorldTypeMixin {
	@Shadow
	@Final
	private RegistryEntry<WorldPreset> preset;

	@Inject(method = "getName", at = @At("TAIL"), cancellable = true)
	private void apace$buildplateName(CallbackInfoReturnable<Text> cir) {
		if (BuildplatePresets.isBuildplatePreset(this.preset)) {
			cir.setReturnValue(Text.translatable("generator.apace_creator.buildplate"));
		}
	}
}
