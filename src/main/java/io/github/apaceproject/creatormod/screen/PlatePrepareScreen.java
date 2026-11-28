package io.github.apaceproject.creatormod.screen;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import io.github.apaceproject.creatormod.util.BuildplatePrep;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CheckboxWidget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * World preparation screen: picks the plate size and (optionally) rebuilds a
 * clean plate ground, then applies everything to the current singleplayer
 * world on the server thread.
 */
public class PlatePrepareScreen extends Screen {
	private static final Text HELPER_TEXT = Text.literal("Turn this world into an Apace buildplate.");
	private static final Text SIZE_HEADING = Text.literal("Pick the plate size for this world.");
	private static final String[] SIZE_LABELS = {"8×8  Small", "16×16  Medium", "32×32  Adventure"};
	private static final int[] SIZES = {8, 16, 32};
	private static final String SELECTED_MARK = "✔ ";
	private static final String UNSELECTED_PAD = "    ";
	private static final Text REBUILD_LABEL = Text.literal("Rebuild clean plate ground");
	private static final Text[] REBUILD_HELP = {
			Text.literal("Clears the plate area and lays grass at Y=63"),
			Text.literal("(5 dirt below, stone, bedrock floor)."),
			Text.literal("Turn off to keep existing terrain.")
	};
	private static final Text APPLY_LABEL = Text.literal("Apply to this world");
	private static final Text WORKING_LABEL = Text.literal("Working…");
	private static final Text WORKING_STATUS = Text.literal("Preparing the plate area…");
	private static final Text DONE_STATUS = Text.literal("Done! Plate is ready — build inside the border.");

	private static final int SIZE_BUTTON_WIDTH = 104;
	private static final int SIZE_BUTTON_SPACING = 8;
	private static final int BUTTON_WIDTH = 200;
	private static final int BUTTON_HEIGHT = ButtonWidget.DEFAULT_HEIGHT;
	private static final int REBUILD_HELP_LINE_PITCH = 10;

	// DrawContext text calls take the color as a parameter (Text style colors are
	// not applied), so plain ARGB constants are used at draw time.
	private static final int TITLE_COLOR = 0xFFFFFF;
	private static final int HELPER_COLOR = 0xAAAAAA;
	private static final int HEADING_COLOR = 0xE0E0E0;
	private static final int HELP_COLOR = 0x909090;
	private static final int WORKING_STATUS_COLOR = HELPER_COLOR;

	private final Screen parent;
	private final MinecraftServer server;

	private int selectedSize = ApaceState.DEFAULT_SIZE;
	/** Whether the stored size has arrived; it is preselected once, if configured. */
	private boolean sizePreselected;
	private boolean rebuildGround = true;
	private boolean working;
	@Nullable
	private Text status;
	private int statusColor = HELPER_COLOR;
	@Nullable
	private ButtonWidget applyButton;
	@Nullable
	private ButtonWidget[] sizeButtons;

	public PlatePrepareScreen(Screen parent, MinecraftServer server) {
		super(Text.literal("Prepare Buildplate World"));
		this.parent = parent;
		this.server = server;
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int sizeRowY = this.sizeRowY();

		// Radio-style size selector: the selected entry gets a check mark prefix.
		this.sizeButtons = new ButtonWidget[SIZES.length];
		int rowStartX = centerX - (SIZES.length * SIZE_BUTTON_WIDTH + (SIZES.length - 1) * SIZE_BUTTON_SPACING) / 2;
		for (int i = 0; i < SIZES.length; i++) {
			final int size = SIZES[i];
			int x = rowStartX + i * (SIZE_BUTTON_WIDTH + SIZE_BUTTON_SPACING);
			this.sizeButtons[i] = this.addDrawableChild(ButtonWidget.builder(
					this.sizeLabel(size), btn -> this.selectSize(size))
					.dimensions(x, sizeRowY, SIZE_BUTTON_WIDTH, BUTTON_HEIGHT)
					.build());
		}

		this.addDrawableChild(this.buildRebuildCheckbox(centerX));

		this.applyButton = this.addDrawableChild(ButtonWidget.builder(APPLY_LABEL, btn -> this.apply())
				.dimensions(centerX - BUTTON_WIDTH / 2, this.applyY(), BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());
		if (this.working) {
			this.applyButton.setMessage(WORKING_LABEL);
			this.applyButton.active = false;
		}

		this.addDrawableChild(ButtonWidget.builder(ScreenTexts.BACK, btn -> this.close())
				.dimensions(centerX - BUTTON_WIDTH / 2, this.height - 27, BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());

		// Preselect the stored size if the world is already configured. The
		// persistent state lives on the (paused) integrated server, so read it there.
		if (!this.sizePreselected) {
			this.server.execute(() -> {
				ApaceState.Snapshot snapshot = ApaceState.get(this.server.getWorld(World.OVERWORLD)).snapshot();
				this.executor.execute(() -> {
					if (!this.sizePreselected && snapshot.configured()) {
						this.sizePreselected = true;
						this.selectSize(snapshot.size());
					}
				});
			});
		}
	}

	private CheckboxWidget buildRebuildCheckbox(int centerX) {
		TextRenderer textRenderer = this.textRenderer;
		// CheckboxWidget is [box + 4px gap + label] wide; center that whole block.
		int boxSize = textRenderer.fontHeight + 8;
		int totalWidth = boxSize + 4 + textRenderer.getWidth(REBUILD_LABEL);
		return CheckboxWidget.builder(REBUILD_LABEL, textRenderer)
				.pos(centerX - totalWidth / 2, this.checkboxY())
				.checked(this.rebuildGround)
				.callback((checkbox, checked) -> this.rebuildGround = checked)
				.build();
	}

	private Text sizeLabel(int size) {
		String label = SIZE_LABELS[indexOfSize(size)];
		return Text.literal((size == this.selectedSize ? SELECTED_MARK : UNSELECTED_PAD) + label);
	}

	private static int indexOfSize(int size) {
		for (int i = 0; i < SIZES.length; i++) {
			if (SIZES[i] == size) {
				return i;
			}
		}
		return SIZES.length - 1;
	}

	private void selectSize(int size) {
		this.selectedSize = size;
		if (this.sizeButtons != null) {
			for (int i = 0; i < this.sizeButtons.length; i++) {
				this.sizeButtons[i].setMessage(this.sizeLabel(SIZES[i]));
			}
		}
	}

	/** Kicks off the server-side preparation; the button shows "Working…" until it finishes. */
	private void apply() {
		final int size = this.selectedSize;
		final int offset = ApaceState.DEFAULT_OFFSET;
		final boolean rebuild = this.rebuildGround;
		this.working = true;
		if (this.applyButton != null) {
			this.applyButton.setMessage(WORKING_LABEL);
			this.applyButton.active = false;
		}
		this.status = WORKING_STATUS;
		this.statusColor = WORKING_STATUS_COLOR;

		this.server.execute(() -> {
			try {
				BuildplatePrep.prepare(this.server, size, offset, rebuild);
				BuildplatePrep.saveState(this.server, size, offset, false);
				this.server.getPlayerManager().broadcast(Text.literal("Apace buildplate prepared: " + size + "×" + size
						+ " (blocks " + (-size / 2) + " to " + (size / 2 - 1) + " in x/z, ground Y=" + offset + ").")
						.formatted(Formatting.GREEN), false);
				this.server.getPlayerManager().broadcast(Text.literal(
						"Build inside the border, then choose Apace Buildplate → Export buildplate in the Esc menu.")
						.formatted(Formatting.GRAY), false);
				this.executor.execute(() -> this.onFinished(true, null));
			} catch (Exception e) {
				ApaceCreatorModClient.LOGGER.error("Buildplate preparation failed", e);
				final String error = e.toString();
				this.executor.execute(() -> this.onFinished(false, error));
			}
		});
	}

	private void onFinished(boolean success, @Nullable String error) {
		this.working = false;
		if (this.applyButton != null) {
			this.applyButton.setMessage(APPLY_LABEL);
			this.applyButton.active = true;
		}
		if (success) {
			this.status = DONE_STATUS;
			this.statusColor = Formatting.GREEN.getColorValue();
		} else {
			this.status = Text.literal("Preparation failed: " + error);
			this.statusColor = Formatting.RED.getColorValue();
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);
		int centerX = this.width / 2;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, centerX, this.titleY(), TITLE_COLOR);
		context.drawCenteredTextWithShadow(this.textRenderer, HELPER_TEXT, centerX, this.helperY(), HELPER_COLOR);
		context.drawCenteredTextWithShadow(this.textRenderer, SIZE_HEADING, centerX, this.headingY(), HEADING_COLOR);

		int helpY = this.rebuildHelpY();
		for (Text line : REBUILD_HELP) {
			context.drawCenteredTextWithShadow(this.textRenderer, line, centerX, helpY, HELP_COLOR);
			helpY += REBUILD_HELP_LINE_PITCH;
		}

		if (this.status != null) {
			context.drawCenteredTextWithShadow(this.textRenderer, this.status, centerX, this.statusY(), this.statusColor);
		}
		super.render(context, mouseX, mouseY, delta);
	}

	private int titleY() {
		return Math.max(16, this.height / 4 - 12);
	}

	private int helperY() {
		return this.titleY() + 14;
	}

	private int headingY() {
		return this.helperY() + 22;
	}

	private int sizeRowY() {
		return this.headingY() + 12;
	}

	private int checkboxY() {
		return this.sizeRowY() + BUTTON_HEIGHT + 8;
	}

	private int rebuildHelpY() {
		return this.checkboxY() + 28;
	}

	private int applyY() {
		return this.rebuildHelpY() + 2 * REBUILD_HELP_LINE_PITCH + 14;
	}

	private int statusY() {
		return this.applyY() + 26;
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parent);
		}
	}
}
