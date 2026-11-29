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
 * Adds the Apace controls to the Game tab of the world creation screen — the
 * first tab with world name, game mode, difficulty and Allow Cheats — right
 * below the Allow Cheats row: a "Plate Size" cycling button (8×8 Small →
 * 16×16 Medium → 32×32 Adventure), a "Load Buildplate…" button that opens the
 * buildplate library and an "Open Folder" button that reveals the library
 * folder in the system file manager. The World tab stays pure vanilla (type
 * cycle only).
 *
 * <p>All three buttons are only visible while the Buildplate world type is
 * selected; when hidden their grid rows collapse to zero net height via
 * negative margins (button height minus margins equals -rowSpacing, so hidden
 * rows contribute exactly nothing), keeping the vanilla layout intact for
 * normal worlds.
 *
 * <p>The Open Folder button sits on its own grid row under Load Buildplate and
 * is additionally hidden at init when the AWT Desktop API cannot browse
 * folders (headless JVMs, stripped launchers) — it is never shown there.
 *
 * <p>Visibility is re-evaluated from a {@link WorldCreator} listener: the
 * creator fires {@code update()} — and with it every listener — on every
 * change, including {@code setWorldType} from the World tab, so the Game tab
 * buttons appear and disappear live without re-entering the tab. The same
 * listener keeps the pending creation (size and picked ZIP) in sync with the UI.
 */
// GameTab is a private inner class; targeting it by name is the only way in.
@Mixin(targets = "net.minecraft.client.gui.screen.world.CreateWorldScreen$GameTab")
public abstract class CreateWorldScreenGameTabMixin extends GridScreenTab {
	@Unique
	private static final int[] APACE_SIZES = {8, 16, 32};
	@Unique
	private static final int APACE_DEFAULT_SIZE = 16;
	@Unique
	private static final Text APACE_SIZE_LABEL = Text.literal("Plate Size");
	@Unique
	private static final Text APACE_LOAD_LABEL = Text.literal("Load Buildplate…");
	@Unique
	private static final Text APACE_FOLDER_LABEL = Text.literal("Open Folder");

	// The vanilla Game tab rows are: world name (0), game mode (1), difficulty
	// (2), allow-cheats (3) — ours continue below. (The vanilla experiments row
	// only exists on non-stable versions, so rows 4/5/6 are free on 1.20.4.)
	@Unique
	private static final int APACE_SIZE_ROW = 4;
	@Unique
	private static final int APACE_LOAD_ROW = 5;
	@Unique
	private static final int APACE_FOLDER_ROW = 6;
	/** Matches the vanilla Game tab controls (game mode, difficulty, cheats). */
	@Unique
	private static final int APACE_BUTTON_WIDTH = 210;
	/** Hidden rows must contribute net zero: 20px button minus 2x14px margins. */
	@Unique
	private static final int APACE_HIDDEN_MARGIN = 14;

	@Unique
	private CyclingButtonWidget<Integer> apace$sizeButton;
	@Unique
	private Positioner apace$sizePositioner;
	@Unique
	private ButtonWidget apace$loadButton;
	@Unique
	private Positioner apace$loadPositioner;
	@Unique
	private ButtonWidget apace$folderButton;
	@Unique
	private Positioner apace$folderPositioner;
	/**
	 * Whether the system can open folders at all — false hides the button
	 * forever. Assigned in the init inject: mixin instance field initializers
	 * never run in the target class.
	 */
	@Unique
	private boolean apace$desktopSupported;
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

		// Own row below "Load Buildplate…" — the vanilla Game tab grid is a
		// single-column, centered grid (createAdder(1) + centered GridScreenTab),
		// so a split row's second column would permanently widen the grid (hidden
		// widgets still reserve layout space) and shift every vanilla control.
		// Failures to open are logged inside ApaceLibrary.openFolder(); nothing is
		// shown — the button is never even created visible on unsupported systems.
		this.apace$folderPositioner = this.grid.copyPositioner();
		this.apace$folderButton = this.grid.add(
				ButtonWidget.builder(APACE_FOLDER_LABEL, button -> ApaceLibrary.openFolder())
						.width(APACE_BUTTON_WIDTH)
						.build(),
				APACE_FOLDER_ROW, 0, this.apace$folderPositioner);

		this.apace$sizeButton.visible = false;
		this.apace$loadButton.visible = false;
		this.apace$folderButton.visible = false;
		this.apace$desktopSupported = ApaceLibrary.canOpenFolders();

		// update() fires on every creator change — setWorldType included — so
		// this also covers cycling the type on the World tab while the Game tab
		// is not the visible one.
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
		boolean buildplate = BuildplatePresets.isBuildplatePreset(worldType.preset());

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
		// The folder row only exists when the system can open folders at all;
		// on unsupported systems it stays collapsed even with the preset active.
		boolean folderVisible = buildplate && this.apace$desktopSupported;
		if (this.apace$folderButton != null) {
			this.apace$folderButton.visible = folderVisible;
			this.apace$collapse(this.apace$folderPositioner, folderVisible);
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
	 * Collapses a hidden button's grid row to zero net height so the vanilla
	 * layout keeps its original proportions. The row height is the widget height
	 * plus the top/bottom margins; a 20px button with 14px margins on each side
	 * measures -8px, which cancels out the 8px row spacing exactly (the Game tab
	 * grid uses the same 8px row spacing as the World tab).
	 */
	@Unique
	private void apace$collapse(@Nullable Positioner positioner, boolean visible) {
		if (positioner == null) {
			return;
		}
		if (visible) {
			positioner.margin(0);
		} else {
			positioner.marginTop(-APACE_HIDDEN_MARGIN).marginBottom(-APACE_HIDDEN_MARGIN);
		}
	}

	/** Static label helpers kept out of the mixin body for clarity. */
	private static final class ApaceSizeLabels {
		private ApaceSizeLabels() {
		}

		/** Rendered by the cycling button as "Plate Size: 16×16 · Medium". */
		private static Text label(int size) {
			String name = switch (size) {
				case 8 -> "Small";
				case 16 -> "Medium";
				default -> "Adventure";
			};
			return Text.literal(size + "×" + size + " · " + name);
		}
	}
}
