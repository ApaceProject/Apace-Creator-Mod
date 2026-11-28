package io.github.apaceproject.creatormod.screen;

import io.github.apaceproject.creatormod.ApaceState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * The Apace hub screen, opened from the pause menu ("Apace Buildplate" button)
 * or from the title screen. Shows the current plate status and links to the
 * buildplate library and the export screen.
 *
 * <p>Buildplate worlds are created through the world creation screen (Buildplate
 * world type); the hub only manages the current world's export.
 */
public class ApaceMenuScreen extends Screen {
	private static final Text HELPER_TEXT = Text.literal(
			"Create a buildplate world from the world creation screen (Buildplate world type).");
	private static final Text HELPER_TEXT_2 = Text.literal(
			"Build it, then export it for your Apace server.");
	private static final Text NOT_CONFIGURED_TEXT = Text.literal("Not a configured buildplate world");
	private static final Text EXPORT_LABEL = Text.literal("Export buildplate (.zip)");
	private static final Text EXPORT_DISABLED_TOOLTIP = Text.literal("Create a Buildplate world first");
	private static final Text LIBRARY_LABEL = Text.literal("Open Buildplate library");
	private static final Text WORLDS_LABEL = Text.literal("New singleplayer world…");
	private static final Text[] FOOTNOTES = {
			Text.literal("Build only inside the plate bounds."),
			Text.literal("Blocks outside are not part of the buildplate.")
	};

	private static final int BUTTON_WIDTH = 200;
	private static final int BUTTON_HEIGHT = ButtonWidget.DEFAULT_HEIGHT;
	private static final int BUTTON_SPACING = 4;
	/** Vanilla text colors: white for the title, gray for helper text, green for the status. */
	private static final int TITLE_COLOR = 0xFFFFFF;
	private static final int HELPER_COLOR = 0xAAAAAA;
	private static final int FOOTNOTE_COLOR = 0x808080;

	private final Screen parent;
	/**
	 * True when opened from the in-game pause menu. The pause menu already has
	 * its own "Save and Quit to Title" row, so the "New singleplayer world…"
	 * shortcut is hidden in that context — quitting the current world from a
	 * submenu would be surprising.
	 */
	private final boolean inGame;

	@Nullable
	private ApaceState.Snapshot plateState;
	@Nullable
	private ButtonWidget exportButton;

	public ApaceMenuScreen(Screen parent, boolean inGame) {
		super(Text.literal("Apace Creator Mod"));
		this.parent = parent;
		this.inGame = inGame;
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int buttonsY = this.buttonsY();
		MinecraftClient client = this.client;
		IntegratedServer server = client == null ? null : client.getServer();

		this.exportButton = this.addDrawableChild(new DisabledTooltipButton(
				centerX - BUTTON_WIDTH / 2, buttonsY, BUTTON_WIDTH, BUTTON_HEIGHT,
				EXPORT_LABEL,
				btn -> client.setScreen(new PlateExportScreen(this, server, this.plateState)),
				EXPORT_DISABLED_TOOLTIP));
		this.refreshExportButton();

		this.addDrawableChild(ButtonWidget.builder(LIBRARY_LABEL,
				btn -> client.setScreen(new ApaceLibraryScreen(this, false, entry -> {
				})))
				.dimensions(centerX - BUTTON_WIDTH / 2,
						buttonsY + (BUTTON_HEIGHT + BUTTON_SPACING), BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());

		if (!this.inGame) {
			this.addDrawableChild(ButtonWidget.builder(WORLDS_LABEL,
					btn -> CreateWorldScreen.create(client, this))
					.dimensions(centerX - BUTTON_WIDTH / 2,
							buttonsY + 2 * (BUTTON_HEIGHT + BUTTON_SPACING), BUTTON_WIDTH, BUTTON_HEIGHT)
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
		context.drawCenteredTextWithShadow(this.textRenderer, HELPER_TEXT, centerX, this.helperY(), HELPER_COLOR);
		context.drawCenteredTextWithShadow(this.textRenderer, HELPER_TEXT_2, centerX, this.helperY() + 10, HELPER_COLOR);

		Text status = this.statusText();
		int statusColor = this.plateState != null && this.plateState.configured()
				? Formatting.GREEN.getColorValue()
				: HELPER_COLOR;
		context.drawCenteredTextWithShadow(this.textRenderer, status, centerX, this.statusY(), statusColor);

		int footnoteY = this.footnotesY();
		for (Text footnote : FOOTNOTES) {
			context.drawCenteredTextWithShadow(this.textRenderer, footnote, centerX, footnoteY, FOOTNOTE_COLOR);
			footnoteY += 10;
		}
		super.render(context, mouseX, mouseY, delta);
	}

	private Text statusText() {
		if (this.plateState != null && this.plateState.configured()) {
			ApaceState.Snapshot state = this.plateState;
			return Text.literal("Plate: " + state.size() + "×" + state.size()
					+ ", ground Y=" + state.offset()
					+ ", night: " + (state.night() ? "yes" : "no")
					+ ", border set");
		}
		return NOT_CONFIGURED_TEXT;
	}

	private int titleY() {
		return Math.max(16, this.height / 4 - 12);
	}

	private int helperY() {
		return this.titleY() + 14;
	}

	private int statusY() {
		return this.helperY() + 32;
	}

	private int buttonsY() {
		return this.statusY() + 22;
	}

	private int footnotesY() {
		int rows = this.inGame ? 2 : 3;
		return this.buttonsY() + rows * (BUTTON_HEIGHT + BUTTON_SPACING) + 14;
	}

	@Override
	public void close() {
		// Return to whatever opened the hub (usually the pause menu) instead of
		// closing the whole screen stack.
		if (this.client != null) {
			this.client.setScreen(this.parent);
		}
	}
}
