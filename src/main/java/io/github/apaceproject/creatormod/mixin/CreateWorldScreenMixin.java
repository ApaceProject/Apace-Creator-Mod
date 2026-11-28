package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.BuildplatePendingCreation;
import io.github.apaceproject.creatormod.util.BuildplatePresets;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;
import net.minecraft.world.gen.WorldPreset;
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
 * <p>Only a genuinely fresh screen is touched: re-creating an existing world
 * ({@code recreated == true}) keeps its own world type, and window resizes
 * re-run {@code init()} without re-applying anything. When the preset is not
 * registered (e.g. the datapack JSON failed to load) the vanilla default is
 * kept.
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
		if (this.recreated || this.apace$defaultPresetApplied) {
			return;
		}
		this.apace$defaultPresetApplied = true;

		// A fresh creation screen starts a new pending creation.
		BuildplatePendingCreation.reset();

		WorldCreator worldCreator = this.getWorldCreator();
		if (worldCreator == null) {
			return;
		}
		try {
			Registry<WorldPreset> presets = worldCreator.getGeneratorOptionsHolder()
					.getCombinedRegistryManager()
					.get(RegistryKeys.WORLD_PRESET);
			RegistryEntry<WorldPreset> preset = presets.getEntry(BuildplatePresets.PRESET_KEY).orElse(null);
			if (preset != null && !BuildplatePresets.isSelectedPreset(worldCreator.getWorldType().preset())) {
				// Owner requirement: Buildplate is the default world type on screen open.
				worldCreator.setWorldType(new WorldCreator.WorldType(preset));
			}
		} catch (Exception e) {
			// Without the preset the screen simply stays on the vanilla default.
			ApaceCreatorModClient.LOGGER.warn("Could not select the apace_creator:buildplate world preset", e);
		}
	}

	@Unique
	private boolean apace$defaultPresetApplied;
}
