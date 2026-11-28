package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.BuildplatePendingCreation;
import io.github.apaceproject.creatormod.util.BuildplatePresets;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.text.Text;
import net.minecraft.world.dimension.DimensionOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Defaults the world type of a freshly opened world creation screen to the
 * {@code apace_creator:buildplate} preset and resets the pending buildplate
 * creation for the new world.
 *
 * <p>The Buildplate type is registered into the cycle lists by
 * {@link WorldCreatorMixin}. Only a genuinely fresh screen is touched:
 * re-creating an existing world keeps its own world type unless that world
 * actually uses the Buildplate generator (vanilla labels such worlds
 * "Superflat" because it only recognizes keyed presets), and window resizes
 * re-run {@code init()} without re-applying anything. When the type is not
 * available the vanilla default is kept.
 */
@Mixin(CreateWorldScreen.class)
public abstract class CreateWorldScreenMixin extends Screen {
	@Shadow
	private boolean recreated;

	@Shadow
	public abstract WorldCreator getWorldCreator();

	protected CreateWorldScreenMixin(Text title) {
		super(title);
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void apace$applyDefaultPreset(CallbackInfo ci) {
		if (this.apace$defaultPresetApplied) {
			return;
		}
		this.apace$defaultPresetApplied = true;

		WorldCreator worldCreator = this.getWorldCreator();
		if (worldCreator == null) {
			return;
		}
		if (!this.recreated) {
			// A fresh creation screen starts a new pending creation.
			BuildplatePendingCreation.reset();
		}

		WorldCreator.WorldType buildplateType = this.apace$findBuildplateType(worldCreator);
		// One-line registration status: whether the Buildplate type made it into
		// the world-type cycle (kept at info level, it is the mod's health probe).
		if (buildplateType == null) {
			ApaceCreatorModClient.LOGGER.warn(
					"apace_creator:buildplate world type NOT available; the world-type cycle stays vanilla");
			return;
		}
		ApaceCreatorModClient.LOGGER.info(
				"apace_creator:buildplate world type registered on the world creation screen");

		if (!this.recreated) {
			if (!BuildplatePresets.isBuildplatePreset(worldCreator.getWorldType().preset())) {
				// Owner requirement: Buildplate is the default world type on screen open.
				worldCreator.setWorldType(buildplateType);
			}
		} else if (this.apace$isBuildplateGeneratorSelected(worldCreator)
				&& !BuildplatePresets.isBuildplatePreset(worldCreator.getWorldType().preset())) {
			// Recreating a Buildplate world: vanilla re-resolves the type by
			// registry key and mislabels it "Superflat"; restore ours so the UI
			// matches the actual generator. The generator itself is untouched.
			worldCreator.setWorldType(buildplateType);
		}
	}

	@Unique
	private WorldCreator.WorldType apace$findBuildplateType(WorldCreator worldCreator) {
		for (WorldCreator.WorldType type : worldCreator.getNormalWorldTypes()) {
			if (BuildplatePresets.isBuildplatePreset(type.preset())) {
				return type;
			}
		}
		return null;
	}

	/** Whether the holder's actual selected overworld generator is the Buildplate one. */
	@Unique
	private boolean apace$isBuildplateGeneratorSelected(WorldCreator worldCreator) {
		return worldCreator.getGeneratorOptionsHolder()
				.dimensionOptionsRegistry()
				.getEntry(DimensionOptions.OVERWORLD)
				.map(entry -> BuildplatePresets.isBuildplateGenerator(entry.value().chunkGenerator()))
				.orElse(false);
	}

	@Unique
	private boolean apace$defaultPresetApplied;
}
