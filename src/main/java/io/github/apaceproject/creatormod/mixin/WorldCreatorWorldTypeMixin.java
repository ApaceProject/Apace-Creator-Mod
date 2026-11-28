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
 * Names the Buildplate world type in the world-type cycle button: the button
 * must read exactly "Buildplate" in every path (plain cycle, Alt-held cycle,
 * recreate-world) — both cycle lists hold this same {@link WorldCreator.WorldType}
 * instance, and the button label is produced by {@link WorldCreator.WorldType#getName}
 * in all of them.
 *
 * <p>Why a literal and not a translation key: vanilla's {@code getName} derives
 * the label from the preset's registry key ({@code generator.<namespace>.<path>});
 * our programmatic preset is a keyless direct entry, so vanilla itself would fall
 * back to "Custom". Naming the type through the translation key
 * {@code generator.apace_creator.buildplate} instead turned out to be impossible
 * in the mod's target setup: the mod has no Fabric API dependency, and Fabric
 * Loader alone ships no resource-pack support (no {@code ModResourcePack} in
 * fabric-loader), so mod language files under {@code assets/<namespace>/lang/}
 * are never attached to the vanilla resource manager — the translatable
 * rendered as its raw key.
 * A plain {@link Text#literal} removes the resource-loader dependency entirely.
 */
@Mixin(WorldCreator.WorldType.class)
public abstract class WorldCreatorWorldTypeMixin {
	@Shadow
	@Final
	private RegistryEntry<WorldPreset> preset;

	@Inject(method = "getName", at = @At("TAIL"), cancellable = true)
	private void apace$buildplateName(CallbackInfoReturnable<Text> cir) {
		if (BuildplatePresets.isBuildplatePreset(this.preset)) {
			cir.setReturnValue(Text.literal("Buildplate"));
		}
	}
}
