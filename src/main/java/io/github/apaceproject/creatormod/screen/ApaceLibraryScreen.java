package io.github.apaceproject.creatormod.screen;

import io.github.apaceproject.creatormod.util.ApaceLibrary;
import io.github.apaceproject.creatormod.util.BuildplatePreview;
import io.github.apaceproject.creatormod.util.PlatePreviewTextures;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.AlwaysSelectedEntryListWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/**
 * The buildplate library: lists the Apace buildplate ZIPs inside
 * {@code .minecraft/Apace-Creator/Buildplates/} and lets the player pick one to
 * import into the world being created.
 *
 * <p>Picking an entry reports it back through the {@code onSelect} callback
 * (null when the player picks "None", i.e. no import). Invalid entries — no or
 * bad metadata, missing region files — are listed with the reason but cannot be
 * selected.
 */
public class ApaceLibraryScreen extends Screen {
	private static final Text NONE_LABEL = Text.literal("None — create an empty plate");
	private static final Text OPEN_FOLDER_LABEL = Text.literal("Open folder");
	private static final Text REFRESH_LABEL = Text.literal("Refresh");
	private static final Text SELECT_LABEL = Text.literal("Select");
	private static final Text SELECT_DISABLED_TOOLTIP = Text.literal("Pick a buildplate from the list first.");
	private static final Text EMPTY_TEXT = Text.literal("No buildplates here yet.");

	private static final int PAIRED_BUTTON_WIDTH = 98;
	private static final int BUTTON_HEIGHT = ButtonWidget.DEFAULT_HEIGHT;
	/** Side of the square preview thumbnail drawn before each entry's text. */
	private static final int THUMBNAIL_SIZE = 20;
	private static final int THUMBNAIL_TEXT_GAP = 6;

	// Plain ARGB colors: DrawContext text calls take the color as a parameter.
	private static final int TITLE_COLOR = 0xFFFFFF;
	private static final int HELPER_COLOR = 0xAAAAAA;
	private static final int NAME_COLOR = 0xFFFFFF;
	private static final int SUMMARY_COLOR = 0x909090;
	private static final int INVALID_COLOR = 0xFF5555;

	private final Screen parent;
	private final boolean hasPendingImport;
	private final Consumer<ApaceLibrary.@Nullable Entry> onSelect;

	@Nullable
	private PlateList list;
	@Nullable
	private DisabledTooltipButton selectButton;
	@Nullable
	private ButtonWidget openFolderButton;
	@Nullable
	private Text openFolderError;
	/**
	 * Preview thumbnail textures, created per listing and released when the
	 * screen goes away — no GL textures outlive the screen.
	 */
	@Nullable
	private PlatePreviewTextures previews;

	public ApaceLibraryScreen(Screen parent, boolean hasPendingImport,
			Consumer<ApaceLibrary.@Nullable Entry> onSelect) {
		super(Text.literal("Buildplate Library"));
		this.parent = parent;
		this.hasPendingImport = hasPendingImport;
		this.onSelect = onSelect;
	}

	@Override
	protected void init() {
		this.list = new PlateList();
		this.addDrawableChild(this.list);
		this.refreshList();

		int centerX = this.width / 2;
		this.openFolderButton = this.addDrawableChild(ButtonWidget.builder(OPEN_FOLDER_LABEL, btn -> this.openFolder())
				.dimensions(centerX - 102, this.height - 52, PAIRED_BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());
		this.addDrawableChild(ButtonWidget.builder(REFRESH_LABEL, btn -> this.refreshList())
				.dimensions(centerX + 4, this.height - 52, PAIRED_BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());

		this.selectButton = this.addDrawableChild(new DisabledTooltipButton(
				centerX - 102, this.height - 27, PAIRED_BUTTON_WIDTH, BUTTON_HEIGHT,
				SELECT_LABEL, btn -> this.select(), SELECT_DISABLED_TOOLTIP));
		this.addDrawableChild(ButtonWidget.builder(ScreenTexts.BACK, btn -> this.close())
				.dimensions(centerX + 4, this.height - 27, PAIRED_BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());

		this.refreshOpenFolderButton();
		this.refreshSelectButton();
	}

	private void refreshList() {
		// A fresh cache per listing: refreshed entries pick up changed
		// previews, and the old textures (if any) are released right away.
		if (this.previews != null) {
			this.previews.close();
		}
		this.previews = new PlatePreviewTextures();
		if (this.list == null) {
			return;
		}
		this.list.refreshEntries();
		this.refreshSelectButton();
	}

	private void refreshSelectButton() {
		if (this.selectButton == null || this.list == null) {
			return;
		}
		PlateList.Row row = this.list.getSelectedOrNull();
		this.selectButton.active = row != null && row.selectable();
	}

	private void select() {
		if (this.list == null) {
			return;
		}
		PlateList.Row row = this.list.getSelectedOrNull();
		if (row == null || !row.selectable()) {
			return;
		}
		this.onSelect.accept(row.entry);
		this.close();
	}

	private void openFolder() {
		if (ApaceLibrary.openFolder()) {
			return;
		}
		// Unsupported or failed — the helper logged the specifics; keep the
		// on-screen hint pointing at the (game-dir-relative) library location.
		this.openFolderError = Text.literal("Cannot open folders on this system — the library lives in "
				+ ApaceLibrary.DISPLAY_PATH + ".");
		this.refreshOpenFolderButton();
	}

	private void refreshOpenFolderButton() {
		if (this.openFolderButton != null) {
			this.openFolderButton.visible = this.openFolderError == null && ApaceLibrary.canOpenFolders();
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);
		int centerX = this.width / 2;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, centerX, 14, TITLE_COLOR);
		context.drawCenteredTextWithShadow(this.textRenderer, this.helperText(), centerX, 28, HELPER_COLOR);

		boolean empty = this.list == null || this.list.isEmpty();
		if (empty) {
			context.drawCenteredTextWithShadow(this.textRenderer, EMPTY_TEXT, centerX, 90, HELPER_COLOR);
			// Short relative hint only — absolute paths never go on screen; the
			// "Open folder" button below reveals the real location.
			context.drawCenteredTextWithShadow(this.textRenderer,
					Text.literal(ApaceLibrary.DISPLAY_PATH), centerX, 104, HELPER_COLOR);
		}
		if (this.openFolderError != null) {
			context.drawCenteredTextWithShadow(this.textRenderer, this.openFolderError, centerX, this.height - 64,
					INVALID_COLOR);
		}
		super.render(context, mouseX, mouseY, delta);
	}

	/** Header line: where the listed ZIPs live (short relative hint, no absolute path). */
	private Text helperText() {
		return Text.literal("Drop Apace buildplate .zip or .buildplate files into " + ApaceLibrary.DISPLAY_PATH);
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parent);
		}
	}

	@Override
	public void removed() {
		// Runs for every exit path (back, ESC, another screen, world close):
		// release the thumbnail textures and their images.
		if (this.previews != null) {
			this.previews.close();
			this.previews = null;
		}
		super.removed();
	}

	private class PlateList extends AlwaysSelectedEntryListWidget<PlateList.Row> {
		private PlateList() {
			super(MinecraftClient.getInstance(), ApaceLibraryScreen.this.width,
					ApaceLibraryScreen.this.height - 132, 48, 26);
		}

		void refreshEntries() {
			this.clearEntries();
			if (ApaceLibraryScreen.this.hasPendingImport) {
				this.addEntry(new Row(null)); // "None", clears a picked import.
			}
			List<ApaceLibrary.Entry> entries = ApaceLibrary.list();
			for (ApaceLibrary.Entry entry : entries) {
				this.addEntry(new Row(entry));
			}
		}

		boolean isEmpty() {
			return this.getEntryCount() == 0;
		}

		@Override
		public int getRowWidth() {
			return Math.min(360, ApaceLibraryScreen.this.width - 24);
		}

		@Override
		public void setSelected(@Nullable Row row) {
			super.setSelected(row);
			ApaceLibraryScreen.this.refreshSelectButton();
		}

		private final class Row extends AlwaysSelectedEntryListWidget.Entry<PlateList.Row> {
			/** Time of the last click, for the double-click-to-pick behavior. */
			private long lastClickTime;

			@Nullable
			private final ApaceLibrary.Entry entry;

			Row(@Nullable ApaceLibrary.Entry entry) {
				this.entry = entry;
			}

			boolean selectable() {
				return this.entry == null || this.entry.valid();
			}

			@Override
			public Text getNarration() {
				if (this.entry == null) {
					return NONE_LABEL;
				}
				return Text.literal(this.entry.plateName() + ": " + this.entry.summary());
			}

			/**
			 * Mouse selection with the vanilla world-list feel: the first click
			 * selects the row (same state the keyboard navigation drives), a
			 * second click within 250 ms picks it directly. Keyboard navigation
			 * keeps working unchanged — it shares the same selection state and
			 * the Select button.
			 */
			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int button) {
				if (button != 0) {
					return false;
				}
				PlateList.this.setSelected(this);
				if (Util.getMeasuringTimeMs() - this.lastClickTime < 250L && this.selectable()) {
					ApaceLibraryScreen.this.select();
					return true;
				}
				this.lastClickTime = Util.getMeasuringTimeMs();
				return true;
			}

			@Override
			public void render(DrawContext context, int index, int y, int x, int entryWidth, int entryHeight,
					int mouseX, int mouseY, boolean hovered, float delta) {
				int textX = ApaceLibraryScreen.this.width / 2 - PlateList.this.getRowWidth() / 2;
				if (this.entry == null) {
					context.drawTextWithShadow(ApaceLibraryScreen.this.textRenderer, NONE_LABEL, textX, y + 2,
							HELPER_COLOR);
					return;
				}
				// The plate preview thumbnail (whole 512x512 texture scaled
				// into a small square); entries without a preview keep the old
				// text-only row.
				PlatePreviewTextures previews = ApaceLibraryScreen.this.previews;
				Identifier preview = previews == null ? null : previews.get(this.entry.file());
				if (preview != null) {
					context.drawTexture(preview, textX, y + 3, THUMBNAIL_SIZE, THUMBNAIL_SIZE,
							0.0F, 0.0F, BuildplatePreview.OUTPUT_SIZE, BuildplatePreview.OUTPUT_SIZE,
							BuildplatePreview.OUTPUT_SIZE, BuildplatePreview.OUTPUT_SIZE);
					textX += THUMBNAIL_SIZE + THUMBNAIL_TEXT_GAP;
				}
				context.drawTextWithShadow(ApaceLibraryScreen.this.textRenderer,
						Text.literal(this.entry.plateName()), textX, y + 2, NAME_COLOR);
				context.drawTextWithShadow(ApaceLibraryScreen.this.textRenderer,
						Text.literal(this.entry.summary()), textX, y + 13,
						this.entry.valid() ? SUMMARY_COLOR : INVALID_COLOR);
			}
		}
	}
}
