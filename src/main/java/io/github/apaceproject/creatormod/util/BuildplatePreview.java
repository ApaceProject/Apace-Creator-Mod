package io.github.apaceproject.creatormod.util;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.mixin.GameRendererAccessor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.border.WorldBorder;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jetbrains.annotations.Nullable;

/**
 * Renders the {@code preview.png} image stored at the root of an exported
 * buildplate ZIP: a dedicated, framed render of the whole plate — not a
 * screenshot of the player's screen.
 *
 * <p>The flow is spread across three threads and is deliberately
 * failure-tolerant: <em>any</em> error in here only means the ZIP is written
 * without a preview, never a failed export.
 * <ol>
 *   <li><b>Server thread</b> (called from the export flow after
 *   {@code saveAll}): snapshots the state to restore later (player position /
 *   rotation, time of day, weather, world border), then teleports the host
 *   player to a camera position that frames the entire plate — a diagonal
 *   corner view ({@link #CAMERA_YAW} by default, or the corner carrying the
 *   {@link CornerBarrierMarker corner barrier marker} when one is placed),
 *   a 30° downward tilt (the requested "-30°" in graphics convention;
 *   Minecraft pitch is positive downwards), daytime (time 1000 + clear
 *   weather) and the world border pushed far out so its wall cannot appear
 *   in the frame. Imported (night) buildplates are previewed in daytime too,
 *   so previews stay consistent; everything is restored afterwards.</li>
 *   <li><b>Render thread</b> (hooked at the tail of
 *   {@code GameRenderer#renderWorld} — after the world and the hand are drawn,
 *   before the HUD and screens): after a warmup of a few frames (chunk
 *   streaming around the new camera position), hides the hand
 *   ({@code GameRenderer#setRenderHand}), the HUD
 *   ({@code GameOptions#hudHidden}), the block outline and the client-side
 *   gravity of the host player (mid-air camera must not drift), temporarily
 *   replaces the corner barrier marker block and every command block
 *   inside the plate with air in the <em>client</em> world (see
 *   {@link #hideClientChrome} for why the server world is not touched —
 *   command blocks are authoring scaffolding that never travels inside
 *   the exported clean plate, so the preview must not show them either),
 *   then grabs the framebuffer with
 *   {@link ScreenshotRecorder#takeScreenshot}.</li>
 *   <li><b>Worker thread</b>: projects the 8 corners of the plate bounding box
 *   world → screen (the frame's own projection matrix from
 *   {@code RenderSystem#getProjectionMatrix} plus the camera view rotation —
 *   exactly the transform the GPU used this frame), computes the crop
 *   rectangle, crops with padding, makes it square and rescales to 512×512
 *   with nearest-neighbor sampling, then writes the PNG. Finally the export
 *   ZIP writer picks the file up (see {@code BuildplateExporter}).</li>
 * </ol>
 *
 * <p>All hook points are verified against the yarn 1.20.4+build.1 decompiled
 * sources: {@code ScreenshotRecorder#takeScreenshot(Framebuffer)} (mirrored,
 * top-down rows), {@code GameRenderer#getCamera()},
 * {@code setRenderHand(boolean)}/the private {@code renderHand} and
 * {@code blockOutlineEnabled} fields, the public {@code GameOptions#hudHidden}
 * field, {@code ServerPlayNetworkHandler#requestTeleport} (the host client
 * applies teleports with prev == current, so there is no camera interpolation
 * lag), {@code WorldBorder#setSize/setCenter/getSize/getCenterX/getCenterZ},
 * {@code ServerWorld#setTimeOfDay/setWeather} and the public
 * {@code NativeImage} pixel API.
 */
public final class BuildplatePreview {
	/** ZIP root entry name of the preview image. */
	public static final String ZIP_ENTRY = "preview.png";
	/** Output is a square image of this size. */
	public static final int OUTPUT_SIZE = 512;

	/** Frames rendered between the teleport and the grab, so chunks stream in. */
	private static final int WARMUP_FRAMES = 15;
	/** How long the export worker waits for the capture before writing the ZIP without it. */
	private static final long COMPLETION_TIMEOUT_MS = 20000;
	/** Camera yaw for the default (marker-less) view: 45° looks at the plate from a corner. */
	private static final float CAMERA_YAW = 45.0f;
	/**
	 * Camera tilt: the requested "pitch ≈ −30°" in graphics convention
	 * (negative = downwards) is a positive pitch in Minecraft's convention,
	 * so the camera looks 30° down at the plate.
	 */
	private static final float CAMERA_PITCH = 30.0f;
	/** Extra distance margin over the exact bounding-sphere fit, on top of the crop padding. */
	private static final double FIT_MARGIN = 1.10;
	/** Padding around the projected plate corners, as a fraction of the larger span. */
	private static final float CROP_PADDING_FRACTION = 0.06f;
	private static final int MIN_CROP_SIDE = 16;
	/** Weather duration matches {@code BuildplatePresets#applyWorldSetup}. */
	private static final int CLEAR_WEATHER_TICKS = 600000;

	/** The active capture session, or null when idle. Only this volatile read runs on idle frames. */
	private static volatile @Nullable Session session;

	private BuildplatePreview() {
	}

	/**
	 * Render-side constants captured on the client thread before the export
	 * starts (they are needed on the server thread to place the camera).
	 */
	public record RenderSetup(float eyeHeight, double fovDegrees, int frameWidth, int frameHeight) {
		/** Conservative fallback (standing eye height, vanilla FOV, square frame). */
		public static final RenderSetup FALLBACK = new RenderSetup(1.62f, 70.0, 1024, 1024);
	}

	/** Everything needed to put the world back exactly as it was before the capture. */
	record SavedState(double x, double y, double z, float yaw, float pitch, long timeOfDay,
			boolean raining, boolean thundering, double borderCenterX, double borderCenterZ,
			double borderSize) {
	}

	/** One pending/completed preview capture. */
	public static final class Session {
		private final MinecraftServer server;
		private final Path outputFile;
		private final SavedState saved;
		private final double cameraX;
		private final double cameraY;
		private final double cameraZ;
		private final int size;
		private final int offset;
		private final int topY;
		private final UUID playerId;
		/**
		 * The corner barrier marker block position, or null when the export
		 * carries no marker (see {@link CornerBarrierMarker}). Immutable, so
		 * it is safe to hand across threads.
		 */
		private final @Nullable BlockPos marker;
		/**
		 * Command block positions inside the plate (see
		 * {@code AdventureAuthoring#findCommandBlocks}) — exactly the blocks the
		 * exporter strips from the clean plate. Immutable, handed from the
		 * server thread to the render thread.
		 */
		private final List<BlockPos> commandBlocks;
		private final CountDownLatch latch = new CountDownLatch(1);
		private final AtomicBoolean chromeRestored = new AtomicBoolean(false);
		private final AtomicBoolean worldRestored = new AtomicBoolean(false);

		// Render-thread-only bookkeeping (no cross-thread access).
		private boolean hideApplied;
		private boolean prevHudHidden;
		private boolean prevRenderHand;
		private boolean prevBlockOutline;
		private boolean prevNoGravity;
		/**
		 * Blocks replaced with air in the client world for the capture (the
		 * corner barrier marker plus every command block inside the plate),
		 * each with the state to put back; see {@link #hideClientChrome}.
		 * Copy-on-write so the rare cross-thread abort path can safely
		 * snapshot it.
		 */
		private final List<HiddenBlock> hiddenBlocks = new CopyOnWriteArrayList<>();
		private int warmupFrames;

		// Written by the render thread / server task, read by the export worker.
		private volatile boolean grabAttempted;
		private volatile boolean previewWritten;

		/** A client-side temporary block replacement: position + the state to restore afterwards. */
		private record HiddenBlock(BlockPos pos, BlockState restore) {
		}

		Session(MinecraftServer server, UUID playerId, Path outputFile, SavedState saved, double cameraX,
				double cameraY, double cameraZ, int size, int offset, int topY, @Nullable BlockPos marker,
				List<BlockPos> commandBlocks) {
			this.server = server;
			this.playerId = playerId;
			this.outputFile = outputFile;
			this.saved = saved;
			this.cameraX = cameraX;
			this.cameraY = cameraY;
			this.cameraZ = cameraZ;
			this.size = size;
			this.offset = offset;
			this.topY = topY;
			this.marker = marker;
			this.commandBlocks = List.copyOf(commandBlocks);
		}

		/** Whether the preview PNG exists and was written completely. */
		public boolean isPreviewWritten() {
			return this.previewWritten;
		}

		/** Whether a grab was already attempted (successfully or not). */
		public boolean isGrabAttempted() {
			return this.grabAttempted;
		}
	}

	/**
	 * Server-thread side of the capture: snapshot the world state, put the
	 * camera in place (teleport + daytime + clear weather + border out of the
	 * frame) and arm the render-thread hook. Returns the session the export
	 * flow should await, or null when no preview can be made (no host player).
	 *
	 * @param marker the {@link CornerBarrierMarker} position, or null when no
	 *               marker is placed — with a marker the camera rotates so the
	 *               corner carrying the barrier is nearest to the camera
	 *               (otherwise the default 45° corner view stays)
	 * @param commandBlocks command block positions inside the plate — exactly
	 *               the blocks the exporter strips from the clean plate; they
	 *               are hidden from the preview render (client world only)
	 */
	public static @Nullable Session begin(MinecraftServer server, UUID playerId, int size, int offset,
			int topY, RenderSetup setup, Path outputFile, @Nullable BlockPos marker,
			List<BlockPos> commandBlocks) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		ServerPlayerEntity player = playerId == null ? null : server.getPlayerManager().getPlayer(playerId);
		if (world == null || player == null) {
			return null;
		}

		float yaw = marker == null ? CAMERA_YAW : CornerBarrierMarker.cornerYaw(marker);
		if (marker != null) {
			ApaceCreatorModClient.LOGGER.info(
					"Corner barrier marker at {} — preview camera yaw {}°, marker hidden from the preview",
					marker.toShortString(), yaw);
		}
		double[] camera = fitCamera(size, offset, topY, setup, yaw);
		WorldBorder border = world.getWorldBorder();
		SavedState saved = new SavedState(
				player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch(),
				world.getTimeOfDay(), world.isRaining(), world.isThundering(),
				border.getCenterX(), border.getCenterZ(), border.getSize());

		// requestTeleport, not Entity#teleport: the packet reaches the host
		// client immediately even while the integrated server is paused (the
		// entity data tracker, by contrast, only syncs on server ticks).
		// The camera is the player's eye, so the feet position sits eyeHeight
		// below it.
		player.networkHandler.requestTeleport(camera[0], camera[1] - setup.eyeHeight(), camera[2],
				yaw, CAMERA_PITCH);
		// Consistent daytime previews (also for night plates); restored after the grab.
		world.setTimeOfDay(1000L);
		world.setWeather(CLEAR_WEATHER_TICKS, 0, false, false);
		// Push the border wall far out so it cannot appear inside the frame
		// (the camera sits outside the plate border on purpose). Border changes
		// are broadcast to players immediately, so this applies while paused.
		border.setSize(Math.max(4.0D * border.getSize(), 1000000.0D));

		Session s = new Session(server, playerId, outputFile, saved, camera[0], camera[1], camera[2],
				size, offset, topY, marker, commandBlocks);
		session = s;
		return s;
	}

	/**
	 * Blocks the export worker until the capture settles (image written or
	 * failed) or the timeout elapses, then makes sure everything is restored.
	 *
	 * @return whether the session completed in time
	 */
	public static boolean await(Session s) {
		boolean completed;
		try {
			completed = s.latch.await(COMPLETION_TIMEOUT_MS, TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			completed = false;
		}
		abort(s); // Safety net: no-op when the grab path already restored everything.
		return completed;
	}

	/**
	 * Deactivates the session and restores the client/world state. Safe to
	 * call from any thread and more than once (idempotent); the grab path
	 * triggers the same restore as part of its normal completion.
	 */
	public static void abort(@Nullable Session s) {
		if (s == null) {
			return;
		}
		s.grabAttempted = true;
		session = null;
		if (s.hideApplied && s.chromeRestored.compareAndSet(false, true)) {
			// Rare path (timeout before the grab frame): the grab never ran, so
			// the client chrome is still hidden. These are plain fields; a
			// one-off cross-thread write is acceptable for this cleanup.
			MinecraftClient client = MinecraftClient.getInstance();
			client.options.hudHidden = s.prevHudHidden;
			client.gameRenderer.setRenderHand(s.prevRenderHand);
			client.gameRenderer.setBlockOutlineEnabled(s.prevBlockOutline);
			if (client.player != null) {
				client.player.setNoGravity(s.prevNoGravity);
			}
			if (!s.hiddenBlocks.isEmpty()) {
				// The block replacements must go through the render
				// thread (they touch client world data and the renderer), so
				// unlike the plain chrome fields they are scheduled, not written.
				final List<Session.HiddenBlock> toRestore = List.copyOf(s.hiddenBlocks);
				s.hiddenBlocks.clear();
				client.execute(() -> {
					if (client.world != null) {
						for (Session.HiddenBlock hidden : toRestore) {
							client.world.setBlockState(hidden.pos(), hidden.restore(),
								Block.NOTIFY_ALL | Block.FORCE_STATE);
						}
					}
				});
			}
		}
		restoreWorld(s);
	}

	/**
	 * The render-thread hook, called at the tail of {@code GameRenderer#renderWorld}
	 * (world + hand drawn, HUD and screens not yet drawn — so the grabbed
	 * frame is pure world). Wakes up once armed, warms up for a few frames,
	 * then grabs exactly once.
	 */
	public static void onWorldRendered(MinecraftClient client) {
		Session s = session;
		if (s == null || s.grabAttempted) {
			return; // Fast path: one volatile read per idle frame.
		}
		try {
			if (!s.hideApplied) {
				hideClientChrome(client, s);
				return;
			}
			if (s.warmupFrames++ < WARMUP_FRAMES || client.world == null || client.player == null) {
				return;
			}
			// Single attempt, whatever happens below.
			s.grabAttempted = true;
			session = null;

			NativeImage shot = null;
			try {
				Framebuffer framebuffer = client.getFramebuffer();
				shot = ScreenshotRecorder.takeScreenshot(framebuffer);
				int[] crop = computeCrop(shot.getWidth(), shot.getHeight(),
						client.gameRenderer.getCamera(), s);
				if (crop != null) {
					final NativeImage image = shot;
					final int[] finalCrop = crop;
					shot = null; // Ownership moves to the worker below.
					Util.getIoWorkerExecutor().execute(() -> {
						try {
							cropAndWrite(image, finalCrop, s.outputFile);
							s.previewWritten = true;
						} catch (Throwable t) {
							ApaceCreatorModClient.LOGGER.warn(
									"Could not write the buildplate preview image", t);
						} finally {
							image.close();
							s.latch.countDown();
						}
					});
				} else {
					ApaceCreatorModClient.LOGGER.warn(
							"Buildplate preview crop could not be computed (a plate corner fell behind the camera?); skipping preview.png");
					s.latch.countDown();
				}
			} catch (Throwable t) {
				ApaceCreatorModClient.LOGGER.warn(
						"Buildplate preview capture failed; exporting without preview.png", t);
				if (shot != null) {
					shot.close();
				}
				s.latch.countDown();
			} finally {
				showClientChrome(client, s);
			}
			restoreWorld(s);
		} catch (Throwable t) {
			// The hook must never break world rendering.
			ApaceCreatorModClient.LOGGER.warn("Buildplate preview hook failed", t);
			s.grabAttempted = true;
			session = null;
			showClientChrome(client, s);
			s.latch.countDown();
			restoreWorld(s);
		}
	}

	/**
	 * Hides the pieces of client chrome that would end up inside the grabbed
	 * frame, and replaces the corner barrier marker block and every command
	 * block inside the plate with air in the client world so none of them
	 * appear in preview.png.
	 *
	 * <p>The replacements are deliberately <em>client-side only</em>. The export
	 * screen pauses the integrated server ({@code Screen#shouldPause} defaults
	 * to true), and a paused {@code IntegratedServer#tick} returns before
	 * {@code MinecraftServer#tick} — server block updates queue up in
	 * {@code ChunkHolder} and only flush to the client on world ticks. A
	 * server-side {@code setBlockState} would therefore not reach the renderer
	 * before the grab (and would needlessly edit the player's real world); the
	 * client world is what renders, so that is the one patched here.
	 *
	 * <p>Why hide command blocks: they are authoring scaffolding that never
	 * travels inside the exported clean plate (the exporter rewrites them
	 * to air, see {@code BuildplateExporter}) — the preview shows exactly
	 * the plate a player gets on import, so the blocks the player will
	 * never see must not sit on the thumbnail either. The hidden states are
	 * restored right after the grab, and the exported ZIP keeps its own copy
	 * of them in the authoring part. The server world (and its command block
	 * NBT) is never touched, so nothing has to be restored there.
	 */
	private static void hideClientChrome(MinecraftClient client, Session s) {
		s.prevHudHidden = client.options.hudHidden;
		GameRendererAccessor gameRendererAccessor = (GameRendererAccessor) client.gameRenderer;
		s.prevRenderHand = gameRendererAccessor.getRenderHand();
		s.prevBlockOutline = gameRendererAccessor.getBlockOutlineEnabled();
		s.prevNoGravity = client.player != null && client.player.hasNoGravity();
		client.options.hudHidden = true;
		client.gameRenderer.setRenderHand(false);
		client.gameRenderer.setBlockOutlineEnabled(false);
		if (client.player != null) {
			// The camera hovers in mid-air; without this the client-side
			// physics would pull the player (the camera) down during warmup.
			client.player.setNoGravity(true);
		}
		if (client.world != null) {
			if (s.marker != null) {
				BlockState markerState = client.world.getBlockState(s.marker);
				if (markerState.isOf(Blocks.BARRIER)) {
					// Flags 19 = NOTIFY_ALL | FORCE_STATE, exactly what vanilla's
					// own client block-update path (BlockUpdateS2CPacket#apply)
					// uses; it re-renders the block immediately, well within the
					// warmup frames.
					client.world.setBlockState(s.marker, Blocks.AIR.getDefaultState(),
						Block.NOTIFY_ALL | Block.FORCE_STATE);
					s.hiddenBlocks.add(new Session.HiddenBlock(s.marker, markerState));
				}
			}
			for (BlockPos pos : s.commandBlocks) {
				BlockState state = client.world.getBlockState(pos);
				if (isCommandBlock(state)) {
					client.world.setBlockState(pos, Blocks.AIR.getDefaultState(),
						Block.NOTIFY_ALL | Block.FORCE_STATE);
					s.hiddenBlocks.add(new Session.HiddenBlock(pos.toImmutable(), state));
				}
			}
		}
		s.hideApplied = true;
	}

	/** The three command block variants, mirroring {@code AdventureAuthoring#findCommandBlocks}. */
	private static boolean isCommandBlock(BlockState state) {
		return state.isOf(Blocks.COMMAND_BLOCK) || state.isOf(Blocks.CHAIN_COMMAND_BLOCK)
			|| state.isOf(Blocks.REPEATING_COMMAND_BLOCK);
	}

	/** Restores the client chrome (idempotent via {@code chromeRestored}). */
	private static void showClientChrome(MinecraftClient client, Session s) {
		if (!s.hideApplied || !s.chromeRestored.compareAndSet(false, true)) {
			return;
		}
		client.options.hudHidden = s.prevHudHidden;
		client.gameRenderer.setRenderHand(s.prevRenderHand);
		client.gameRenderer.setBlockOutlineEnabled(s.prevBlockOutline);
		if (client.player != null) {
			client.player.setNoGravity(s.prevNoGravity);
		}
		if (!s.hiddenBlocks.isEmpty()) {
			for (Session.HiddenBlock hidden : s.hiddenBlocks) {
				if (client.world != null) {
					client.world.setBlockState(hidden.pos(), hidden.restore(),
						Block.NOTIFY_ALL | Block.FORCE_STATE);
				}
			}
			s.hiddenBlocks.clear();
		}
	}

	/** Puts the world back (player, time, weather, border) on the server thread, once. */
	private static void restoreWorld(Session s) {
		if (!s.worldRestored.compareAndSet(false, true)) {
			return;
		}
		try {
			s.server.execute(() -> {
				try {
					ServerWorld world = s.server.getWorld(World.OVERWORLD);
					ServerPlayerEntity player = s.server.getPlayerManager().getPlayer(s.playerId);
					if (player != null) {
						player.networkHandler.requestTeleport(s.saved.x(), s.saved.y(), s.saved.z(),
								s.saved.yaw(), s.saved.pitch());
					}
					if (world != null) {
						world.setTimeOfDay(s.saved.timeOfDay());
						world.setWeather(CLEAR_WEATHER_TICKS, 0, s.saved.raining(), s.saved.thundering());
						WorldBorder border = world.getWorldBorder();
						border.setCenter(s.saved.borderCenterX(), s.saved.borderCenterZ());
						border.setSize(s.saved.borderSize());
					}
				} catch (Throwable t) {
					ApaceCreatorModClient.LOGGER.warn(
							"Could not restore the player/world state after the buildplate preview capture", t);
				}
			});
		} catch (Throwable t) {
			// A stopping server rejects new tasks; there is nothing left to restore then.
			ApaceCreatorModClient.LOGGER.info(
					"Buildplate preview restore not scheduled: {}", t.toString());
		}
	}

	/**
	 * Camera position that frames the whole plate: place the bounding sphere of
	 * the plate box exactly on the frustum edge of the narrower field of view,
	 * then add {@link #FIT_MARGIN}. Returns world-space {@code [x, y, z]} of
	 * the camera (the player's eye). Runs on the server thread — pure math.
	 *
	 * @param yaw the horizontal camera direction: {@link #CAMERA_YAW}, or the
	 *            corner-facing yaw picked by {@link CornerBarrierMarker#cornerYaw}
	 */
	private static double[] fitCamera(int size, int offset, int topY, RenderSetup setup, float yaw) {
		double minY = offset;
		double maxY = Math.max(offset + 1.0D, topY + 1.0D);
		double centerY = (minY + maxY) / 2.0D;
		// Half diagonal of the content box: horizontal ±size/2 around (0,0),
		// vertical from the ground surface to the topmost block.
		double height = maxY - minY;
		double radius = 0.5D * Math.sqrt((double) size * size + (double) size * size + height * height);

		double vFov = Math.toRadians(setup.fovDegrees());
		double aspect = Math.max(1.0D, (double) setup.frameWidth() / Math.max(1.0D, (double) setup.frameHeight()));
		double hFov = 2.0D * Math.atan(Math.tan(vFov / 2.0D) * aspect);
		double halfFov = Math.min(vFov, hFov) / 2.0D;
		double distance = radius / Math.max(0.05D, Math.sin(halfFov)) * FIT_MARGIN;

		// Minecraft look vector for the given yaw / pitch 30 (pitch positive = down):
		// x = -sin(yaw)·cos(pitch), y = -sin(pitch), z = cos(yaw)·cos(pitch).
		double yawRadians = Math.toRadians(yaw);
		double pitch = Math.toRadians(CAMERA_PITCH);
		double lookX = -Math.sin(yawRadians) * Math.cos(pitch);
		double lookY = -Math.sin(pitch);
		double lookZ = Math.cos(yawRadians) * Math.cos(pitch);
		// The plate center is the origin in x/z; the camera sits that look
		// direction behind the box center.
		return new double[]{-lookX * distance, centerY - lookY * distance, -lookZ * distance};
	}

	/**
	 * Projects the 8 corners of the plate content box with the exact matrices
	 * of this frame: the projection matrix currently set on RenderSystem (the
	 * one the GPU used, including FOV effects) times the camera view rotation
	 * (rotX(pitch)·rotY(yaw+180°) — the same order {@code GameRenderer#renderWorld}
	 * builds). Returns {@code [x0, y0, side]} of the padded square crop, or
	 * null when a corner falls behind the camera and the crop would be
	 * meaningless. Runs on the render thread.
	 */
	private static int @Nullable [] computeCrop(int frameWidth, int frameHeight, Camera camera, Session s) {
		Matrix4f projection = RenderSystem.getProjectionMatrix();
		if (projection == null) {
			return null;
		}
		// Same view rotation as GameRenderer#renderWorld lines: multiply
		// POSITIVE_X by pitch, then POSITIVE_Y by (yaw + 180).
		Matrix4f view = new Matrix4f()
				.rotateX(camera.getPitch() * ((float) Math.PI / 180.0F))
				.rotateY((camera.getYaw() + 180.0F) * ((float) Math.PI / 180.0F));
		Matrix4f viewProjection = new Matrix4f(projection).mul(view);

		double half = s.size / 2.0D;
		double minY = s.offset;
		double maxY = Math.max(s.offset + 1.0D, s.topY + 1.0D);
		Vec3d cameraPos = camera.getPos();

		float screenMinX = Float.MAX_VALUE;
		float screenMinY = Float.MAX_VALUE;
		float screenMaxX = -Float.MAX_VALUE;
		float screenMaxY = -Float.MAX_VALUE;
		Vector4f v = new Vector4f();
		for (int corner = 0; corner < 8; corner++) {
			double wx = (corner & 1) == 0 ? -half : half;
			double wz = (corner & 2) == 0 ? -half : half;
			double wy = (corner & 4) == 0 ? minY : maxY;
			v.set((float) (wx - cameraPos.x), (float) (wy - cameraPos.y), (float) (wz - cameraPos.z), 1.0F);
			viewProjection.transform(v);
			if (v.w <= 1.0E-4F) {
				return null; // Corner behind the camera — cannot crop reliably.
			}
			float sx = (v.x / v.w * 0.5F + 0.5F) * frameWidth;
			float sy = (1.0F - (v.y / v.w * 0.5F + 0.5F)) * frameHeight;
			screenMinX = Math.min(screenMinX, sx);
			screenMinY = Math.min(screenMinY, sy);
			screenMaxX = Math.max(screenMaxX, sx);
			screenMaxY = Math.max(screenMaxY, sy);
		}

		float span = Math.max(screenMaxX - screenMinX, screenMaxY - screenMinY);
		int pad = Math.max(8, (int) (span * CROP_PADDING_FRACTION));
		int x0 = Math.max(0, (int) Math.floor(screenMinX) - pad);
		int y0 = Math.max(0, (int) Math.floor(screenMinY) - pad);
		int x1 = Math.min(frameWidth, (int) Math.ceil(screenMaxX) + pad);
		int y1 = Math.min(frameHeight, (int) Math.ceil(screenMaxY) + pad);
		int width = x1 - x0;
		int height = y1 - y0;
		if (width < MIN_CROP_SIDE || height < MIN_CROP_SIDE) {
			return null;
		}

		// Square output: take the larger content side, clamped to the frame,
		// centered on the content.
		int side = Math.min(Math.max(width, height), Math.min(frameWidth, frameHeight));
		if (side < MIN_CROP_SIDE) {
			return null;
		}
		int centerX = x0 + width / 2;
		int centerY = y0 + height / 2;
		int cropX = Math.max(0, Math.min(centerX - side / 2, frameWidth - side));
		int cropY = Math.max(0, Math.min(centerY - side / 2, frameHeight - side));
		return new int[]{cropX, cropY, side};
	}

	/**
	 * Crops {@code [x0, y0, side]} from the grabbed frame and rescales it to
	 * {@link #OUTPUT_SIZE}×{@link #OUTPUT_SIZE} with nearest-neighbor
	 * sampling, then writes the PNG. Runs on the IO worker thread (pure CPU
	 * work on the NativeImage's in-memory pixels — no GL involved).
	 */
	private static void cropAndWrite(NativeImage source, int[] crop, Path outputFile) throws IOException {
		int x0 = crop[0];
		int y0 = crop[1];
		int side = crop[2];
		int sourceWidth = source.getWidth();
		int sourceHeight = source.getHeight();
		NativeImage output = new NativeImage(OUTPUT_SIZE, OUTPUT_SIZE, false);
		try {
			for (int y = 0; y < OUTPUT_SIZE; y++) {
				int sy = Math.min(sourceHeight - 1, y0 + (y * side) / OUTPUT_SIZE);
				for (int x = 0; x < OUTPUT_SIZE; x++) {
					int sx = Math.min(sourceWidth - 1, x0 + (x * side) / OUTPUT_SIZE);
					// getColor/setColor share the same packed format, so the
					// pixel round-trips unchanged; the PNG writer converts it.
					output.setColor(x, y, source.getColor(sx, sy));
				}
			}
			Files.createDirectories(outputFile.getParent());
			output.writeTo(outputFile);
		} finally {
			output.close();
		}
	}

	/** Topmost non-air block Y anywhere on the plate columns (≥ world bottom when empty). */
	public static int scanTopY(ServerWorld world, int size) {
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		int bottomY = world.getBottomY();
		int topY = world.getTopY(); // Exclusive.
		int top = bottomY;
		BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int x = plateMin; x <= plateMax; x++) {
			for (int z = plateMin; z <= plateMax; z++) {
				for (int y = topY - 1; y >= bottomY; y--) {
					if (!world.getBlockState(pos.set(x, y, z)).isAir()) {
						top = Math.max(top, y);
						break;
					}
				}
			}
		}
		return top;
	}
}
