package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.BuildplatePendingCreation;
import io.github.apaceproject.creatormod.screen.ApaceLibraryScreen;
import io.github.apaceproject.creatormod.util.ApaceLibrary;
import io.github.apaceproject.creatormod.util.BuildplatePresets;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.tab.GridScreenTab;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.Positioner;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * Adds the Apace controls to the Game tab of the world creation screen, right
 * in the game-mode row area: a "Buildplate Size" cycling button (8 → 16 → 32)
 * and a "Load Buildplate…" button that opens the buildplate library.
 *
 * <p>Both buttons are only visible while the Buildplate world type is selected;
 * when hidden their grid rows collapse to zero height via negative margins, so
 * the vanilla layout stays intact for normal worlds. A {@link WorldCreator}
 * listener keeps the pending creation (size and picked ZIP) in sync with the UI.
 */
// GameTab is a private inner class; targeting it by name is the only way in.
@Mixin(targets = "net.minecraft.client.gui.screen.world.CreateWorldScreen$GameTab")
public abstract class CreateWorldScreenGameTabMixin extends GridScreenTab {
	@Unique
	private static final int[] APACE_SIZES = {8, 16, 32};
	@Unique
	private static final int APACE_DEFAULT_SIZE = 32;
	@Unique
	private static final Text APACE_SIZE_LABEL = Text.literal("Buildplate Size");
	@Unique
	private static final Text APACE_LOAD_LABEL = Text.literal("Load Buildplate…");

	// The vanilla Game tab rows are: world name, game mode, difficulty,
	// allow-cheats — our controls continue below them.
	@Unique
	private static final int APACE_SIZE_ROW = 4;
	@Unique
	private static final int APACE_LOAD_ROW = 5;
	@Unique
	private static final int APACE_BUTTON_WIDTH = 210;

	@Unique
	private CyclingButtonWidget<Integer> apace$sizeButton;
	@Unique
	private Positioner apace$sizePositioner;
	@Unique
	private ButtonWidget apace$loadButton;
	@Unique
	private Positioner apace$loadPositioner;
	@Unique
	private boolean apace$visibleState;

	protected CreateWorldScreenGameTabMixin(Text title) {
		super(title);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void apace$addBuildplateButtons(CreateWorldScreen outer, CallbackInfo ci) {
		this.apace$sizePositioner = this.grid.copyPositioner();
		this.apace$sizeButton = this.grid.add(
				CyclingButtonWidget.<Integer>builder(ApaceSizeLabels::label)
						.values(APACE_SIZES[0], APACE_SIZES[1], APACE_SIZES[2])
						.initially(APACE_DEFAULT_SIZE)
						.build(0, 0, APACE_BUTTON_WIDTH, 20, APACE_SIZE_LABEL,
								(button, value) -> BuildplatePendingCreation.setSize(value)),
				APACE_SIZE_ROW, 0, this.apace$sizePositioner);

		this.apace$loadPositioner = this.grid.copyPositioner();
		this.apace$loadButton = this.grid.add(
				ButtonWidget.builder(APACE_LOAD_LABEL, button -> this.apace$openLibrary(outer))
						.width(APACE_BUTTON_WIDTH)
						.build(),
				APACE_LOAD_ROW, 0, this.apace$loadPositioner);

		this.apace$sizeButton.visible = false;
		this.apace$loadButton.visible = false;

		outer.getWorldCreator().addListener(creator -> this.apace$refresh(outer));
	}

	@Unique
	private void apace$openLibrary(CreateWorldScreen outer) {
		BuildplatePendingCreation.Pending pending = BuildplatePendingCreation.peek();
		boolean hasImport = pending != null && pending.hasZip();
		MinecraftClient.getInstance().setScreen(new ApaceLibraryScreen(outer, hasImport, this.apace$onLibraryResult()));
	}

	@Unique
	private Consumer<ApaceLibrary.@Nullable Entry> apace$onLibraryResult() {
		return entry -> {
			if (entry == null) {
				// "None" was picked: drop the import, keep a plain plate world.
				BuildplatePendingCreation.Pending pending = BuildplatePendingCreation.peek();
				int size = pending == null ? APACE_DEFAULT_SIZE : pending.size();
				BuildplatePendingCreation.clearImport(size);
			} else if (entry.valid() && entry.metadata() != null) {
				BuildplatePendingCreation.setImport(
						ApaceLibrary.getDir().resolve(entry.fileName()),
						entry.plateName(),
						entry.metadata().size());
			}
			this.apace$refreshLabels();
		};
	}

	@Unique
	private void apace$refresh(CreateWorldScreen outer) {
		WorldCreator.WorldType worldType = outer.getWorldCreator().getWorldType();
		boolean buildplate = BuildplatePresets.isSelectedPreset(worldType.preset());

		if (buildplate && BuildplatePendingCreation.peek() == null) {
			// First time the preset is selected on this screen: publish the default size.
			Integer current = this.apace$sizeButton != null ? this.apace$sizeButton.getValue() : null;
			BuildplatePendingCreation.setSize(current == null ? APACE_DEFAULT_SIZE : current);
		} else if (!buildplate) {
			// A normal world must not inherit a pending buildplate creation.
			BuildplatePendingCreation.reset();
		}

		BuildplatePendingCreation.Pending pending = BuildplatePendingCreation.peek();
		boolean hasImport = pending != null && pending.hasZip();

		if (this.apace$sizeButton != null) {
			this.apace$sizeButton.visible = buildplate;
			// With an imported ZIP the size comes from its metadata; the button is moot.
			this.apace$sizeButton.active = !hasImport;
			this.apace$collapse(this.apace$sizePositioner, buildplate);
		}
		this.apace$refreshLabels();
		if (this.apace$loadButton != null) {
			this.apace$loadButton.visible = buildplate;
			this.apace$collapse(this.apace$loadPositioner, buildplate);
		}

		// Re-layout the tab when visibility changed: rows appeared (Buildplate
		// selected) or collapsed (hidden). Skip the redundant work for updates
		// that do not change it (e.g. typing in the world name field).
		if (buildplate != this.apace$visibleState) {
			this.apace$visibleState = buildplate;
			outer.initTabNavigation();
		}
	}

	@Unique
	private void apace$refreshLabels() {
		if (this.apace$loadButton == null) {
			return;
		}
		BuildplatePendingCreation.Pending pending = BuildplatePendingCreation.peek();
		if (pending != null && pending.hasZip()) {
			this.apace$loadButton.setMessage(Text.literal(pending.zipName()));
		} else {
			this.apace$loadButton.setMessage(APACE_LOAD_LABEL);
		}
	}

	/**
	 * Collapses a hidden button's grid row to zero height so the vanilla layout
	 * keeps its original proportions (two zero-height rows keep only their
	 * 2×8px row spacing).
	 */
	@Unique
	private void apace$collapse(@Nullable Positioner positioner, boolean visible) {
		if (positioner == null) {
			return;
		}
		if (visible) {
			positioner.margin(0);
		} else {
			positioner.marginTop(-20).marginBottom(-20);
		}
	}

	/** Static label helpers kept out of the mixin body for clarity. */
	private static final class ApaceSizeLabels {
		private ApaceSizeLabels() {
		}

		private static Text label(int size) {
			String name = switch (size) {
				case 8 -> "Small";
				case 16 -> "Medium";
				default -> "Adventure";
			};
			return Text.literal(size + "×" + size + " " + name);
		}
	}
}
