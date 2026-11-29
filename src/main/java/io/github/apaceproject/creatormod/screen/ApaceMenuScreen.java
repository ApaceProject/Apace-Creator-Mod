package io.github.apaceproject.creatormod.screen;

import io.github.apaceproject.creatormod.ApaceState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * The Apace hub screen: one clean place for everything Buildplate.
 *
 * <p>Opened from the pause menu of a singleplayer world (via the "Apace
 * Buildplate" button) or from the title screen. It shows the current world's
 * buildplate status and exactly three actions: export the current buildplate,
 * open the buildplate library, and go back. On the title screen (no world
 * open) the export action stays visible but disabled with a tooltip, and the
 * "New singleplayer world…" shortcut replaces the in-world flow.
 */
public class ApaceMenuScreen extends Screen {
	private static final Text EXPORT_LABEL = Text.literal("Export Buildplate (.buildplate)");
	private static final Text LIBRARY_LABEL = Text.literal("Open Buildplate library");
	private static final Text WORLDS_LABEL = Text.literal("New singleplayer world…");
	private static final Text EXPORT_TOOLTIP_NOT_BUILDPLATE = Text.literal(
			"This is not a Buildplate world. Create one from the world creation screen (World tab → Buildplate).");
	private static final Text EXPORT_TOOLTIP_NOT_SINGLEPLAYER = Text.literal(
			"Exporting works in singleplayer worlds only.");
	private static final Text EXPORT_TOOLTIP_TITLE_SCREEN = Text.literal(
			"Open or create a Buildplate world first.");
	private static final Text STATUS_NOT_BUILDPLATE = Text.literal("Not a Buildplate world");
	private static final Text TITLE_SCREEN_INTRO = Text.literal(
			"Build Buildplate worlds in singleplayer and export them for your Apace server.");

	private static final int BUTTON_WIDTH = 200;
	private static final int BUTTON_HEIGHT = ButtonWidget.DEFAULT_HEIGHT;
	/** Same button pitch as the vanilla pause menu rows. */
	private static final int BUTTON_SPACING = 24;
	// Plain ARGB colors: DrawContext text calls take the color as a parameter.
	private static final int TITLE_COLOR = 0xFFFFFF;
	private static final int HELPER_COLOR = 0xAAAAAA;

	private final Screen parent;
	/**
	 * True when opened from the pause menu of a running world; false on the
	 * title screen (no world open).
	 */
	private final boolean inGame;

	@Nullable
	private ApaceState.Snapshot plateState;
	@Nullable
	private DisabledTooltipButton exportButton;

	public ApaceMenuScreen(Screen parent, boolean inGame) {
		super(Text.literal("Apace Buildplate"));
		this.parent = parent;
		this.inGame = inGame;
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int buttonsY = this.buttonsY();
		MinecraftClient client = this.client;
		IntegratedServer server = client == null ? null : client.getServer();

		// Action 1: export the current world's buildplate. Disabled — with a
		// clear tooltip — whenever there is nothing exportable around.
		this.exportButton = this.addDrawableChild(new DisabledTooltipButton(
				centerX - BUTTON_WIDTH / 2, buttonsY, BUTTON_WIDTH, BUTTON_HEIGHT,
				EXPORT_LABEL,
				btn -> client.setScreen(new PlateExportScreen(this, server, this.plateState)),
				this.exportDisabledTooltip()));
		this.refreshExportButton();

		// Action 2: the buildplate library (works with or without a world open).
		this.addDrawableChild(ButtonWidget.builder(LIBRARY_LABEL,
				btn -> client.setScreen(new ApaceLibraryScreen(this, false, entry -> {
				})))
				.dimensions(centerX - BUTTON_WIDTH / 2,
						buttonsY + BUTTON_SPACING, BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());

		// Action 3: on the title screen, jump straight into world creation;
		// in a world the pause menu already offers quitting.
		if (!this.inGame) {
			this.addDrawableChild(ButtonWidget.builder(WORLDS_LABEL,
					btn -> CreateWorldScreen.create(client, this))
					.dimensions(centerX - BUTTON_WIDTH / 2,
							buttonsY + 2 * BUTTON_SPACING, BUTTON_WIDTH, BUTTON_HEIGHT)
					.build());
		}

		this.addDrawableChild(ButtonWidget.builder(ScreenTexts.BACK, btn -> this.close())
				.dimensions(centerX - BUTTON_WIDTH / 2, this.height - 27, BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());

		// The plate state lives on the (paused) integrated server; read it there
		// and publish the snapshot back to this screen.
		if (server != null) {
			server.execute(() -> {
				ApaceState.Snapshot snapshot = ApaceState.get(server.getWorld(World.OVERWORLD)).snapshot();
				this.executor.execute(() -> {
					this.plateState = snapshot;
					this.refreshExportButton();
				});
			});
		} else {
			this.plateState = null;
			this.refreshExportButton();
		}
	}

	private Text exportDisabledTooltip() {
		if (!this.inGame) {
			return EXPORT_TOOLTIP_TITLE_SCREEN;
		}
		if (this.client != null && !this.client.isIntegratedServerRunning()) {
			return EXPORT_TOOLTIP_NOT_SINGLEPLAYER;
		}
		return EXPORT_TOOLTIP_NOT_BUILDPLATE;
	}

	private void refreshExportButton() {
		if (this.exportButton != null) {
			this.exportButton.active = this.plateState != null && this.plateState.configured();
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);
		int centerX = this.width / 2;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, centerX, this.titleY(), TITLE_COLOR);

		Text status = this.statusText();
		int statusColor = this.plateState != null && this.plateState.configured()
				? Formatting.GREEN.getColorValue()
				: HELPER_COLOR;
		context.drawCenteredTextWithShadow(this.textRenderer, status, centerX, this.statusY(), statusColor);
		super.render(context, mouseX, mouseY, delta);
	}

	/** One-line status header, e.g. "Buildplate world · 16×16 · border on". */
	private Text statusText() {
		if (this.plateState != null && this.plateState.configured()) {
			ApaceState.Snapshot state = this.plateState;
			return Text.literal("Buildplate world · " + state.size() + "×" + state.size() + " · border on");
		}
		if (this.inGame) {
			return STATUS_NOT_BUILDPLATE;
		}
		return TITLE_SCREEN_INTRO;
	}

	private int titleY() {
		return Math.max(20, this.height / 4 - 32);
	}

	private int statusY() {
		return this.titleY() + 20;
	}

	private int buttonsY() {
		return this.statusY() + 28;
	}

	@Override
	public void close() {
		// Return to whatever opened the hub (usually the pause menu or the
		// title screen) instead of closing the whole screen stack.
		if (this.client != null) {
			this.client.setScreen(this.parent);
		}
	}
}
