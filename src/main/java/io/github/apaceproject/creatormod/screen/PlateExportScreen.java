package io.github.apaceproject.creatormod.screen;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import io.github.apaceproject.creatormod.PlateMetadata;
import io.github.apaceproject.creatormod.PlateMetadataState;
import io.github.apaceproject.creatormod.adventure.AdventureAuthoring;
import io.github.apaceproject.creatormod.adventure.AdventureCheck;
import io.github.apaceproject.creatormod.adventure.AdventureRuntime;
import io.github.apaceproject.creatormod.adventure.AdventureSpec;
import io.github.apaceproject.creatormod.util.ApaceLibrary;
import io.github.apaceproject.creatormod.util.BuildplateExporter;
import io.github.apaceproject.creatormod.util.BuildplatePreview;
import io.github.apaceproject.creatormod.util.CornerBarrierMarker;
import io.github.apaceproject.creatormod.util.PlatePreviewTextures;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CheckboxWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Buildplate export screen: reviews the configured plate, tweaks the ground
 * level and the night flag, then writes the Apace buildplate ZIP and shows
 * where it landed.
 *
 * <p>The export sequence runs {@code server.saveAll(false, true, false)} on the
 * server thread (so all chunks are flushed to disk), renders a {@code preview.png}
 * of the whole plate (see {@code BuildplatePreview} — a dedicated camera render,
 * never a screenshot of the player's screen), and then performs the heavy region
 * file copying on a worker thread, keeping this screen responsive.
 *
 * <p>The screen also shows the plate's community metadata (description, tags,
 * type, price — the {@code /buildplate} values that travel in the exported
 * metadata JSON). While description, tags or type are unset it shows a yellow
 * warning naming exactly what is missing: community publication waits for
 * them, the export itself does not — the file works locally without them.
 */
public class PlateExportScreen extends Screen {
	private static final Text OFFSET_LABEL = Text.literal("Ground surface Y:");
	private static final Text NIGHT_LABEL = Text.literal("Night buildplate");
	private static final Text EXPORT_LABEL = Text.literal("Export Buildplate");
	private static final Text EXPORTING_LABEL = Text.literal("Exporting…");
	private static final Text SAVING_STATUS = Text.literal("Saving world…");
	private static final Text EXPORTING_STATUS = Text.literal("Exporting buildplate…");
	private static final Text OFFSET_ERROR = Text.literal("Enter a number between 0 and 200.");
	private static final Text WARNING_HEADING = Text.literal("Unsupported blocks (become air):");
	private static final Text SUCCESS_HEADING = Text.literal("Buildplate exported.");
	/** One line summarizing the adventure that went into the ZIP. */
	private static final Text ADVENTURE_NONE_TEXT = Text.literal("No adventure embedded.");
	/** While a playtest runs the command blocks are hidden from the world — the export refuses. */
	private static final Text PLAYTEST_ACTIVE_TEXT = Text.literal(
			"Adventure playtest running — /adventure stop before exporting (the command blocks are hidden while it runs)");
	/** Shown (green) when description, tags and type are all set for publishing. */
	private static final Text PUBLISH_READY_TEXT = Text.literal("Ready to publish.");

	/** Readability cap for the unsupported-blocks list. */
	private static final int MAX_WARNING_ENTRIES = 10;
	private static final int WARNING_LINE_PITCH = 10;
	/** The community metadata block: one line each for description, tags, and type · price. */
	private static final int METADATA_LINES = 3;
	private static final int METADATA_LINE_PITCH = 10;
	/** Reserved publication line: the (possibly missing) warning. */
	private static final int PUBLICATION_BLOCK_PITCH = 16;
	private static final int OFFSET_FIELD_WIDTH = 50;
	private static final int BUTTON_HEIGHT = ButtonWidget.DEFAULT_HEIGHT;
	private static final int WIDE_BUTTON_WIDTH = 200;
	private static final int OFFSET_MIN = ApaceState.MIN_OFFSET;
	private static final int OFFSET_MAX = ApaceState.MAX_OFFSET;
	/** Side of the square preview thumbnail shown after a successful export. */
	private static final int PREVIEW_DISPLAY_SIZE = 96;
	private static final int PREVIEW_MARGIN = 8;

	// Plain ARGB colors: DrawContext text calls take the color as a parameter.
	private static final int TITLE_COLOR = 0xFFFFFF;
	private static final int TEXT_COLOR = 0xE0E0E0;
	private static final int HELPER_COLOR = 0xAAAAAA;
	private static final int WARNING_COLOR = 0xFFAA00;
	private static final int SUCCESS_COLOR = 0x55FF55;
	private static final int ERROR_COLOR = 0xFF5555;

	private final Screen parent;
	private final MinecraftServer server;
	private final ApaceState.Snapshot state;
	/** World folder name, used for the target file name preview. */
	private final String worldName;

	private int exportOffset;
	private boolean offsetValid = true;
	private boolean night;
	private boolean exporting;
	@Nullable
	private Text status;
	private int statusColor = HELPER_COLOR;
	@Nullable
	private Path exportedZip;
	private Map<String, Integer> unsupportedBlocks = new TreeMap<>();
	/**
	 * The authored adventure's status, always visible while exporting: what
	 * will travel in the ZIP — read from the (paused) integrated server the
	 * same way the hub reads the plate state (server.execute + executor).
	 */
	@Nullable
	private AdventureCheck.Precheck adventurePrecheck;

	/**
	 * Whether an adventure playtest is armed or starting right now (see
	 * {@link AdventureRuntime#isPlaytestActive}): while it runs the world
	 * scan sees no command blocks, so the precheck line would lie and the
	 * export refuses.
	 */
	private boolean playtestActive;
	/**
	 * The plate's community metadata (description, tags, type, price — the
	 * {@code /buildplate} values), fetched from the integrated server the
	 * same way as the adventure status; null until it arrives.
	 */
	@Nullable
	private PlateMetadata plateMetadata;
	/** Summary of the adventure embedded in the last export, or a hint line when none. */
	private Text adventureStatus = ADVENTURE_NONE_TEXT;
	/**
	 * Preview thumbnail textures of the exported ZIP; created on success and
	 * released when the screen goes away — no GL textures outlive the screen.
	 */
	@Nullable
	private PlatePreviewTextures previews;

	@Nullable
	private TextFieldWidget offsetField;
	@Nullable
	private CheckboxWidget nightCheckbox;
	@Nullable
	private ButtonWidget exportButton;

	public PlateExportScreen(Screen parent, MinecraftServer server, ApaceState.Snapshot state) {
		super(Text.literal("Export Buildplate"));
		this.parent = parent;
		this.server = server;
		this.state = state;
		this.exportOffset = state.offset();
		this.night = state.night();
		this.worldName = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize()
				.getFileName().toString();
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;

		// Editable ground level (Y) with a label left of the field.
		int labelWidth = this.textRenderer.getWidth(OFFSET_LABEL);
		int rowX = centerX - (labelWidth + 8 + OFFSET_FIELD_WIDTH) / 2;
		this.offsetField = new TextFieldWidget(this.textRenderer, rowX + labelWidth + 8,
				this.offsetRowY(), OFFSET_FIELD_WIDTH, BUTTON_HEIGHT, OFFSET_LABEL);
		this.offsetField.setMaxLength(4);
		this.offsetField.setText(String.valueOf(this.exportOffset));
		this.offsetField.setChangedListener(this::onOffsetChanged);
		this.offsetField.active = !this.exporting;
		this.addDrawableChild(this.offsetField);

		TextRenderer textRenderer = this.textRenderer;
		int boxSize = textRenderer.fontHeight + 8;
		int nightCheckboxX = centerX - (boxSize + 4 + textRenderer.getWidth(NIGHT_LABEL)) / 2;
		CheckboxWidget checkbox = CheckboxWidget.builder(NIGHT_LABEL, textRenderer)
				.pos(nightCheckboxX, this.nightCheckboxY())
				.checked(this.night)
				.callback((checkboxWidget, checked) -> this.night = checked)
				.build();
		checkbox.active = !this.exporting;
		this.nightCheckbox = this.addDrawableChild(checkbox);

		this.exportButton = this.addDrawableChild(ButtonWidget.builder(EXPORT_LABEL, btn -> this.export())
				.dimensions(centerX - WIDE_BUTTON_WIDTH / 2, this.exportButtonY(), WIDE_BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());
		if (this.exporting) {
			this.exportButton.setMessage(EXPORTING_LABEL);
			this.exportButton.active = false;
		} else {
			this.exportButton.active = this.offsetValid;
		}

		// The bottom row is one wide Back button; revealing the exports folder
		// lives in the buildplate library (it opens its own folder).
		this.addDrawableChild(ButtonWidget.builder(ScreenTexts.BACK, btn -> this.close())
				.dimensions(centerX - WIDE_BUTTON_WIDTH / 2, this.height - 27, WIDE_BUTTON_WIDTH, BUTTON_HEIGHT)
				.build());

		// The authored adventure's status and the plate's community metadata
		// come from the (paused) integrated server — the exact scan
		// /adventure check runs, plus the /buildplate values that travel in
		// the metadata JSON — and are published back to this screen when
		// they arrive (see ApaceMenuScreen).
		this.server.execute(() -> {
			AdventureAuthoring.Scan scan = AdventureAuthoring.scan(this.server);
			ServerWorld overworld = this.server.getWorld(World.OVERWORLD);
			PlateMetadata metadata = overworld == null ? PlateMetadata.EMPTY
					: PlateMetadataState.get(overworld).metadata();
			boolean playtestActive = AdventureRuntime.isPlaytestActive(this.server);
			this.executor.execute(() -> {
				this.adventurePrecheck = AdventureCheck.decide(scan.spec(), scan.problems().size());
				this.plateMetadata = metadata;
				this.playtestActive = playtestActive;
			});
		});
	}

	private void onOffsetChanged(String text) {
		String trimmed = text.trim();
		boolean valid = false;
		int value = this.exportOffset;
		if (!trimmed.isEmpty()) {
			try {
				value = Integer.parseInt(trimmed);
				valid = value >= OFFSET_MIN && value <= OFFSET_MAX;
			} catch (NumberFormatException ignored) {
				// Non-numeric input keeps the button disabled.
			}
		}
		this.exportOffset = value;
		this.offsetValid = valid;
		if (this.exportButton != null && !this.exporting) {
			this.exportButton.active = valid;
		}
	}

	/**
	 * Full export sequence: save+flush on the server thread, then a preview
	 * render of the plate ({@link BuildplatePreview} — teleport the camera,
	 * wait for chunk streaming, grab, crop, restore everything) and the heavy
	 * region file copying on a worker thread. The preview never fails the
	 * export: any error only means the ZIP is written without preview.png.
	 * A {@link CornerBarrierMarker} (exactly one barrier on a plate corner
	 * column), when present, is scanned after the save: it rotates the preview
	 * camera so its corner faces the camera and is excluded from both the
	 * preview and the exported region data.
	 */
	private void export() {
		if (this.exporting || !this.offsetValid) {
			return;
		}
		final int size = this.state.size();
		final int offset = this.exportOffset;
		final boolean night = this.night;

		// Preview camera constants captured on the render thread, before
		// anything moves (the server task needs them to frame the plate).
		final UUID playerId;
		final BuildplatePreview.RenderSetup renderSetup;
		if (this.client != null && this.client.player != null) {
			playerId = this.client.player.getUuid();
			renderSetup = new BuildplatePreview.RenderSetup(this.client.player.getStandingEyeHeight(),
					this.client.options.getFov().getValue(),
					this.client.getFramebuffer().textureWidth,
					this.client.getFramebuffer().textureHeight);
		} else {
			playerId = null;
			renderSetup = BuildplatePreview.RenderSetup.FALLBACK;
		}
		// Temp file the preview render writes to before the ZIP embeds it.
		Path previewFile = null;
		try {
			previewFile = Files.createTempFile("apace-creator-preview", ".png");
		} catch (IOException e) {
			ApaceCreatorModClient.LOGGER.warn(
					"Could not create the preview temp file; exporting without preview.png", e);
		}
		final Path previewPath = previewFile;

		this.exporting = true;
		if (this.exportButton != null) {
			this.exportButton.setMessage(EXPORTING_LABEL);
			this.exportButton.active = false;
		}
		if (this.offsetField != null) {
			this.offsetField.active = false;
		}
		if (this.nightCheckbox != null) {
			this.nightCheckbox.active = false;
		}
		this.setStatus(SAVING_STATUS, HELPER_COLOR);

		this.server.execute(() -> {
			try {
				// An armed playtest (or a start that is about to arm) removes
				// the authoring command blocks from the world — the rules
				// exist only inside the playtest session. Exporting now would
				// embed adventure.json without its rules and the authoring
				// copy without the blocks, so refuse: /adventure stop restores
				// the authoring world first.
				if (AdventureRuntime.isPlaytestActive(this.server)) {
					this.deletePreviewQuietly(previewPath);
					this.executor.execute(() -> this.onExportFailed(
							"an adventure playtest is running — /adventure stop first, otherwise the hidden"
									+ " command blocks' rules cannot be embedded in adventure.json"));
					return;
				}
				// Flush all chunks to disk so the region files are a consistent
				// snapshot before they are copied.
				this.server.saveAll(false, true, false);
			} catch (Exception e) {
				ApaceCreatorModClient.LOGGER.error("World save before buildplate export failed", e);
				this.deletePreviewQuietly(previewPath);
				this.executor.execute(() -> this.onExportFailed(e.toString()));
				return;
			}
			// The corner barrier marker (preview camera angle + export
			// exclusion) is scanned against the same just-flushed snapshot as
			// the region copy below reads. Never fails the export: a failed
			// scan only means a fixed 45° preview and no exclusion.
			BlockPos marker = null;
			try {
				ServerWorld overworld = this.server.getWorld(World.OVERWORLD);
				if (overworld != null) {
					marker = CornerBarrierMarker.find(overworld, size);
				}
			} catch (Throwable t) {
				ApaceCreatorModClient.LOGGER.warn("Corner barrier marker scan failed; ignoring the marker", t);
				marker = null;
			}
				final BlockPos markerFinal = marker;
				// The authored adventure is compiled from the same flushed
				// snapshot: the /adventure set metadata plus the DSL statements
				// in the plate's command blocks (see AdventureAuthoring). Unlike
				// the marker scan this CAN fail the export — a broken adventure
				// statement must not silently ship — and the author gets the
				// same parse error /adventure start would print.
				AdventureSpec adventure = null;
				List<BlockPos> commandBlocks = List.of();
				try {
					AdventureAuthoring.Built built = AdventureAuthoring.build(this.server);
					if (built.spec() != null) {
						List<String> problems = AdventureAuthoring.validate(
								this.server.getWorld(World.OVERWORLD), built.spec());
						if (!problems.isEmpty()) {
							throw new IllegalArgumentException(
									"Adventure has problems: " + String.join("; ", problems));
						}
						adventure = built.spec();
					}
					// Command blocks are authoring scaffolding: they are
					// stripped from the exported region data even when no
					// adventure is built (command blocks never travel).
					commandBlocks = built.commandBlocks().stream()
							.map(AdventureAuthoring.CommandBlock::pos)
							.toList();
				} catch (IllegalArgumentException e) {
					this.deletePreviewQuietly(previewPath);
					this.executor.execute(() -> this.onExportFailed("Adventure error: " + e.getMessage()));
					return;
				}
				final AdventureSpec adventureFinal = adventure;
				final List<BlockPos> commandBlocksFinal = commandBlocks;
				// The plate's community metadata (name, description, tags,
				// type, price) travels in the metadata JSON — read it from the
				// world state on this server thread, like the adventure above.
				ServerWorld metadataWorld = this.server.getWorld(World.OVERWORLD);
				final PlateMetadata metadataFinal = metadataWorld == null ? PlateMetadata.EMPTY
						: PlateMetadataState.get(metadataWorld).metadata();
				BuildplatePreview.Session session = null;
			if (previewPath != null) {
				// Arm the preview capture on the server thread (player
				// teleport + daytime + border). Never fails the export.
				try {
					ServerWorld overworld = this.server.getWorld(World.OVERWORLD);
					if (overworld != null) {
						int topY = BuildplatePreview.scanTopY(overworld, size);
						session = BuildplatePreview.begin(this.server, playerId, size, offset, topY,
								renderSetup, previewPath, markerFinal, commandBlocksFinal);
					}
				} catch (Throwable t) {
					ApaceCreatorModClient.LOGGER.warn(
							"Preview capture setup failed; exporting without preview.png", t);
					session = null;
				}
			}
			final BuildplatePreview.Session sessionFinal = session;
			Util.getMainWorkerExecutor().execute(() -> {
				Path preview = null;
				try {
					if (sessionFinal != null) {
						// Waits for the render-thread grab (or times out), and
						// restores player/time/weather/border either way.
						BuildplatePreview.await(sessionFinal);
						if (sessionFinal.isPreviewWritten()) {
							preview = previewPath;
						}
					}
					BuildplateExporter.Result result = BuildplateExporter.export(this.server, size, offset,
							night, metadataFinal, preview, markerFinal, adventureFinal, commandBlocksFinal);
					this.executor.execute(() -> this.onExportSucceeded(result));
				} catch (Exception e) {
					ApaceCreatorModClient.LOGGER.error("Buildplate export failed", e);
					this.executor.execute(() -> this.onExportFailed(e.toString()));
				} finally {
					this.deletePreviewQuietly(previewPath);
				}
			});
		});
	}

	/** Deletes the preview temp file, ignoring absence and IO errors (best effort). */
	private void deletePreviewQuietly(@Nullable Path previewPath) {
		if (previewPath == null) {
			return;
		}
		try {
			Files.deleteIfExists(previewPath);
		} catch (IOException e) {
			ApaceCreatorModClient.LOGGER.warn("Could not delete the preview temp file {}", previewPath, e);
		}
	}

	private void onExportSucceeded(BuildplateExporter.Result result) {
		this.exporting = false;
		this.exportedZip = result.zipFile();
		this.unsupportedBlocks = result.unsupportedBlocks();
		if (result.adventureName() != null) {
			StringBuilder text = new StringBuilder("Adventure '").append(result.adventureName())
					.append("' embedded as adventure.json");
			if (result.commandBlocksStripped() > 0) {
				text.append(" — ").append(result.commandBlocksStripped())
						.append(" authoring command block(s) stripped from the plate");
			}
			this.adventureStatus = Text.literal(text.append(".").toString());
		} else {
			this.adventureStatus = ADVENTURE_NONE_TEXT;
		}
		if (this.previews == null) {
			this.previews = new PlatePreviewTextures();
		}
		this.setStatus(SUCCESS_HEADING, SUCCESS_COLOR);
		this.clearAndInit(); // Re-fetches the adventure status and shows the warnings.
	}

	private void onExportFailed(String error) {
		this.exporting = false;
		this.setStatus(Text.literal("Export failed: " + error), ERROR_COLOR);
		this.clearAndInit(); // Re-enables the inputs.
	}

	private void setStatus(Text status, int color) {
		this.status = status;
		this.statusColor = color;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);
		int centerX = this.width / 2;
		context.drawCenteredTextWithShadow(this.textRenderer, this.title, centerX, this.titleY(), TITLE_COLOR);

		// Summary block: size, ground level and time of day.
		context.drawCenteredTextWithShadow(this.textRenderer, this.summaryLine(), centerX, this.summaryY(), TEXT_COLOR);

		// Label left of the offset field, vertically centered against it.
		int labelWidth = this.textRenderer.getWidth(OFFSET_LABEL);
		int rowX = centerX - (labelWidth + 8 + OFFSET_FIELD_WIDTH) / 2;
		context.drawTextWithShadow(this.textRenderer, OFFSET_LABEL, rowX, this.offsetRowY() + 6, TEXT_COLOR);

		String fileName = BuildplateExporter.targetFileName(this.worldName, this.state.size());
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Will be saved as: " + fileName),
				centerX, this.fileNameY(), HELPER_COLOR);

		// The authored adventure that travels in the ZIP — always visible:
		// green when it is complete, gray when the plate ships without one,
		// yellow with the /adventure check pointer when authoring has
		// problems. Fetched from the server; empty until it arrives.
		if (this.playtestActive) {
			// The scan cannot see the command blocks while a playtest runs
			// (the playtest removed them from the world), so the regular
			// line would misleadingly say "No adventure" — say what is
			// actually going on instead.
			context.drawCenteredTextWithShadow(this.textRenderer, PLAYTEST_ACTIVE_TEXT,
					centerX, this.adventureLineY(), WARNING_COLOR);
		} else if (this.adventurePrecheck != null) {
			context.drawCenteredTextWithShadow(this.textRenderer,
					Text.literal(AdventureCheck.screenStatusLine(this.adventurePrecheck)),
					centerX, this.adventureLineY(), this.adventureStatusColor());
		}

		// Community metadata block: the values that travel in the metadata
		// JSON for community publishing — set values in plain text, unset
		// ones dimmed. The publication warning below names exactly what is
		// still missing; the export itself never waits for them.
		if (this.plateMetadata != null) {
			PlateMetadata metadata = this.plateMetadata;
			int y = this.metadataY();
			context.drawCenteredTextWithShadow(this.textRenderer, this.descriptionLine(metadata), centerX, y,
					metadata.description() == null ? HELPER_COLOR : TEXT_COLOR);
			context.drawCenteredTextWithShadow(this.textRenderer, this.tagsLine(metadata), centerX, y + 10,
					metadata.tags().isEmpty() ? HELPER_COLOR : TEXT_COLOR);
			context.drawCenteredTextWithShadow(this.textRenderer, this.typePriceLine(metadata), centerX, y + 20,
					TEXT_COLOR);
			this.renderPublicationStatus(context, centerX, this.publicationY());
		}

		if (!this.offsetValid && !this.exporting) {
			context.drawCenteredTextWithShadow(this.textRenderer, OFFSET_ERROR,
					centerX, this.offsetRowY() + BUTTON_HEIGHT + 3, ERROR_COLOR);
		}

		if (this.status != null) {
			context.drawCenteredTextWithShadow(this.textRenderer, this.status, centerX, this.statusY(), this.statusColor);
		}
		if (this.exportedZip != null) {
			// Result block: the file name and the (game-dir-relative) exports
			// folder — no absolute paths in the UI. The library screen opens
			// its folder for anything file-explorer-ish.
			String resultName = this.exportedZip.getFileName().toString();
			context.drawCenteredTextWithShadow(this.textRenderer,
					Text.literal("Saved as " + resultName + " in " + ApaceLibrary.EXPORTS_DISPLAY_PATH),
					centerX, this.statusY() + 10, HELPER_COLOR);
			// Whether an adventure went into this ZIP (or a hint how to add one).
			context.drawCenteredTextWithShadow(this.textRenderer, this.adventureStatus,
					centerX, this.statusY() + 20,
					this.adventureStatus == ADVENTURE_NONE_TEXT ? HELPER_COLOR : SUCCESS_COLOR);

			// The preview.png that went into the ZIP, read back from the file
			// itself — proof of exactly what was embedded.
			Identifier preview = this.previews == null ? null : this.previews.get(this.exportedZip);
			if (preview != null) {
				int px = this.width - PREVIEW_DISPLAY_SIZE - PREVIEW_MARGIN;
				int py = PREVIEW_MARGIN + 4;
				context.drawTexture(preview, px, py, PREVIEW_DISPLAY_SIZE, PREVIEW_DISPLAY_SIZE,
						0.0F, 0.0F, BuildplatePreview.OUTPUT_SIZE, BuildplatePreview.OUTPUT_SIZE,
						BuildplatePreview.OUTPUT_SIZE, BuildplatePreview.OUTPUT_SIZE);
				context.drawBorder(px, py, PREVIEW_DISPLAY_SIZE, PREVIEW_DISPLAY_SIZE, 0x66FFFFFF);
			}
		}

		this.renderWarnings(context, centerX, this.warningsY());
		super.render(context, mouseX, mouseY, delta);
	}

	/** "Plate size 16×16 · ground Y=10 · daytime" (or "night"). */
	private Text summaryLine() {
		return Text.literal("Plate size " + this.state.size() + "×" + this.state.size()
				+ " · ground Y=" + this.exportOffset
				+ " · " + (this.night ? "night" : "daytime"));
	}

	// --- the community metadata block ---------------------------------------

	/** "Description: <text>" (or "(unset)"), clipped to the screen width. */
	private Text descriptionLine(PlateMetadata metadata) {
		String value = metadata.description();
		return Text.literal(this.clip("Description: " + (value == null ? "(unset)" : value)));
	}

	/** "Tags: parkour, pvp" (or "(unset)"), clipped to the screen width. */
	private Text tagsLine(PlateMetadata metadata) {
		return Text.literal(this.clip("Tags: "
				+ (metadata.tags().isEmpty() ? "(unset)" : String.join(", ", metadata.tags()))));
	}

	/** "Type: adventure · Price: 120 rubies" (either may be "(unset)"). */
	private Text typePriceLine(PlateMetadata metadata) {
		String type = metadata.type() == null ? "(unset)" : metadata.type().id();
		String price = metadata.price() == null ? "(unset)" : metadata.price() + " rubies";
		return Text.literal(this.clip("Type: " + type + " · Price: " + price));
	}

	/**
	 * The publication verdict: green when description, tags and type are set,
	 * otherwise the yellow warning naming exactly the missing values plus the
	 * gray note that exporting for local use stays allowed.
	 */
	private void renderPublicationStatus(DrawContext context, int centerX, int y) {
		List<String> missing = this.plateMetadata.missingPublicationFields();
		if (missing.isEmpty()) {
			context.drawCenteredTextWithShadow(this.textRenderer, PUBLISH_READY_TEXT, centerX, y, SUCCESS_COLOR);
			return;
		}
		context.drawCenteredTextWithShadow(this.textRenderer,
				Text.literal(this.clip("Missing for publishing: " + String.join(", ", missing))),
				centerX, y, WARNING_COLOR);
	}

	/**
	 * One centered line clipped to the screen width (16 px margin), with an
	 * ellipsis where it had to shrink — free text like the description may be
	 * longer than the screen.
	 */
	private String clip(String value) {
		int maxWidth = this.width - 16;
		if (this.textRenderer.getWidth(value) <= maxWidth) {
			return value;
		}
		while (!value.isEmpty() && this.textRenderer.getWidth(value + "…") > maxWidth) {
			value = value.substring(0, value.length() - 1);
		}
		return value + "…";
	}

	private void renderWarnings(DrawContext context, int centerX, int startY) {
		if (this.unsupportedBlocks.isEmpty()) {
			return;
		}
		int y = startY;
		context.drawCenteredTextWithShadow(this.textRenderer, WARNING_HEADING, centerX, y, WARNING_COLOR);
		y += WARNING_LINE_PITCH;

		int bottomLimit = this.height - 34;
		int maxEntries = Math.max(0, Math.min(MAX_WARNING_ENTRIES, (bottomLimit - y) / WARNING_LINE_PITCH));
		List<Map.Entry<String, Integer>> entries = new ArrayList<>(this.unsupportedBlocks.entrySet());
		int shown = 0;
		int x = centerX - 130;
		if (maxEntries > 0) {
			for (Map.Entry<String, Integer> entry : entries) {
				if (shown >= maxEntries) {
					break;
				}
				context.drawTextWithShadow(this.textRenderer,
						Text.literal("  " + entry.getKey() + " × " + entry.getValue()), x, y, WARNING_COLOR);
				shown++;
				y += WARNING_LINE_PITCH;
			}
			int hidden = entries.size() - shown;
			if (hidden > 0) {
				context.drawTextWithShadow(this.textRenderer,
						Text.literal("  …and " + hidden + " more"), x, y, WARNING_COLOR);
			}
		}
	}

	/** The color of the adventure status line: green, gray or yellow. */
	private int adventureStatusColor() {
		return switch (this.adventurePrecheck.status()) {
			case OK -> SUCCESS_COLOR;
			case NONE -> HELPER_COLOR;
			case PROBLEMS -> WARNING_COLOR;
		};
	}

	private int titleY() {
		return Math.max(16, this.height / 4 - 12);
	}

	private int summaryY() {
		return this.titleY() + 16;
	}

	private int offsetRowY() {
		return this.summaryY() + 18;
	}

	private int nightCheckboxY() {
		return this.offsetRowY() + 26;
	}

	private int fileNameY() {
		return this.nightCheckboxY() + 26;
	}

	private int adventureLineY() {
		return this.fileNameY() + 12;
	}

	/** The community metadata block: description, tags, type · price. */
	private int metadataY() {
		return this.adventureLineY() + 12;
	}

	/** The publication verdict line (or the missing-values warning). */
	private int publicationY() {
		return this.metadataY() + METADATA_LINES * METADATA_LINE_PITCH;
	}

	private int exportButtonY() {
		return this.publicationY() + PUBLICATION_BLOCK_PITCH;
	}

	private int statusY() {
		return this.exportButtonY() + 24;
	}

	private int warningsY() {
		// Below the result block (status + "Saved as" + adventure line).
		return this.statusY() + 34;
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
		// release the preview texture and its image.
		if (this.previews != null) {
			this.previews.close();
			this.previews = null;
		}
		super.removed();
	}
}
