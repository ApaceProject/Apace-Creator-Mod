package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.util.BuildplatePresets;
import net.minecraft.client.world.GeneratorOptionsHolder;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.gen.WorldPreset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Registers the {@code apace_creator:buildplate} world type in the world
 * creation screen's cycle lists.
 *
 * <p>The preset cannot be shipped as a {@code worldgen/world_preset} datapack
 * JSON: the mod has no Fabric API dependency, and Fabric Loader does not expose
 * mod {@code data/} folders as datapacks (that is Fabric API's resource-loader
 * module). Instead, {@link WorldCreator#updateWorldTypeLists} — the method that
 * rebuilds the cycle lists from the world preset registry — gets the Buildplate
 * type appended programmatically:
 *
 * <ul>
 *   <li>to {@code normalWorldTypes} (the plain world-type cycle), and</li>
 *   <li>to {@code extendedWorldTypes} (the Alt-held cycle).</li>
 * </ul>
 *
 * <p>The vanilla tail of {@code updateWorldTypeLists} re-resolves the selected
 * type by registry key; our programmatic entry is a keyless direct entry, so
 * the selection would silently fall back to "Normal" whenever the lists are
 * rebuilt (e.g. after changing data packs). The mixin remembers the Buildplate
 * selection at HEAD and restores it at TAIL.
 */
@Mixin(WorldCreator.class)
public abstract class WorldCreatorMixin {
	@Shadow
	private WorldCreator.WorldType worldType;

	@Shadow
	public abstract void setWorldType(WorldCreator.WorldType worldType);

	@Shadow
	public abstract GeneratorOptionsHolder getGeneratorOptionsHolder();

	@Shadow
	public abstract List<WorldCreator.WorldType> getNormalWorldTypes();

	@Shadow
	public abstract List<WorldCreator.WorldType> getExtendedWorldTypes();

	@Unique
	private boolean apace$wasBuildplate;

	@Inject(method = "updateWorldTypeLists", at = @At("HEAD"))
	private void apace$captureBuildplateSelection(CallbackInfo ci) {
		this.apace$wasBuildplate = BuildplatePresets.isBuildplatePreset(this.worldType.preset());
	}

	@Inject(method = "updateWorldTypeLists", at = @At("TAIL"))
	private void apace$registerBuildplateType(CallbackInfo ci) {
		try {
			WorldCreator.WorldType buildplateType = this.apace$findBuildplateType();
			if (buildplateType == null) {
				WorldPreset preset = BuildplatePresets.buildPreset(
						this.getGeneratorOptionsHolder().getCombinedRegistryManager());
				buildplateType = new WorldCreator.WorldType(RegistryEntry.of(preset));
				this.getNormalWorldTypes().add(buildplateType);
				this.getExtendedWorldTypes().add(buildplateType);
			}
			// The vanilla tail re-resolves the selected type by registry key; a
			// keyless entry falls back to the first vanilla type. Restore ours.
			if (this.apace$wasBuildplate && !BuildplatePresets.isBuildplatePreset(this.worldType.preset())) {
				this.setWorldType(buildplateType);
			}
		} catch (Exception e) {
			// Without the type the cycle simply stays vanilla; never break screen init.
			ApaceCreatorModClient.LOGGER.warn("Could not register the apace_creator:buildplate world type", e);
		}
	}

	@Unique
	private WorldCreator.WorldType apace$findBuildplateType() {
		for (WorldCreator.WorldType type : this.getNormalWorldTypes()) {
			if (BuildplatePresets.isBuildplatePreset(type.preset())) {
				return type;
			}
		}
		return null;
	}
}
