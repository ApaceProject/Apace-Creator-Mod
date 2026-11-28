package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import io.github.apaceproject.creatormod.BuildplatePendingCreation;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * World-start hook for worlds created with the {@code apace_creator:buildplate}
 * preset (see {@code IntegratedServerMixin}): on the integrated server's first
 * tick of a pending creation, lays out the plate ground template or injects a
 * picked buildplate ZIP, then sets border, spawn, time and the persisted
 * {@link ApaceState}.
 *
 * <p>Runs exactly once per created world: the pending creation is consumed on
 * the first tick, and worlds are never re-prepared afterwards (rejoining a
 * configured world is a no-op, so player builds survive). Status messages are
 * held back until the host player actually connects
 * (see {@code PlayerManagerMixin}).
 */
public final class BuildplateWorldStart {
	@Nullable
	private static volatile List<Text> pendingMessages;

	private BuildplateWorldStart() {
	}

	/** Called on the integrated server thread for every server tick. Cheap when idle. */
	public static void onServerTick(MinecraftServer server) {
		if (BuildplatePendingCreation.peek() == null) {
			return; // Fast path: not creating a world through the mod right now.
		}
		ServerWorld overworld = server.getWorld(World.OVERWORLD);
		if (overworld == null) {
			return; // Defensive: worlds are always loaded by the first tick; wait one more.
		}
		BuildplatePendingCreation.Pending pending = BuildplatePendingCreation.consume();
		if (pending == null) {
			return;
		}

		try {
			if (!BuildplatePresets.isBuildplateWorld(overworld)) {
				// The world was created with a different world type (or the detection
				// could not match): fall back gracefully to plain v0.1 behavior.
				ApaceCreatorModClient.LOGGER.info(
						"Pending buildplate creation discarded: the overworld does not use the apace_creator:buildplate generator");
				return;
			}
			ApaceState state = ApaceState.get(overworld);
			if (state.isConfigured()) {
				// Never touch an already configured (or re-entered) world.
				ApaceCreatorModClient.LOGGER.info(
						"Pending buildplate creation skipped: this world is already configured");
				return;
			}
		} catch (Exception e) {
			// Detection is defensive by design: never break a world load over it.
			ApaceCreatorModClient.LOGGER.warn(
					"Pending buildplate creation discarded: preset detection failed", e);
			return;
		}

		applyPending(server, overworld, pending);
	}

	private static void applyPending(MinecraftServer server, ServerWorld overworld,
			BuildplatePendingCreation.Pending pending) {
		long startedAt = System.currentTimeMillis();
		int size = pending.size();
		Path zipPath = pending.zipPath();
		try {
			int offset;
			boolean night;
			List<Text> messages;
			if (zipPath != null) {
				BuildplateImport.Result result = BuildplateImport.inject(server, overworld, zipPath,
						pending.zipName() == null ? "buildplate" : pending.zipName());
				size = result.size();
				offset = result.offset();
				night = result.night();
				messages = List.of(
						Text.literal("Buildplate '" + result.plateName() + "' loaded (size " + result.size()
								+ ", ground Y=" + result.offset() + ").").formatted(Formatting.GREEN),
						Text.literal("Blocks set: " + result.blocksSet()
								+ ", block entities: " + result.blockEntities()
								+ ", entities: " + result.entities() + ".").formatted(Formatting.GRAY));
			} else {
				offset = BuildplatePresets.PLATE_OFFSET;
				night = false;
				BuildplatePresets.buildTemplate(overworld, size);
				messages = List.of(
						Text.literal("Buildplate world ready: " + size + "×" + size
								+ " (ground Y=" + BuildplatePresets.PLATE_OFFSET + ", border set).")
								.formatted(Formatting.GREEN),
						Text.literal("Build inside the border, then choose Apace Buildplate → Export buildplate in the Esc menu.")
								.formatted(Formatting.GRAY));
			}

			BuildplatePresets.applyWorldSetup(server, overworld, size, offset, night);
			// Flush everything to disk right away so the freshly prepared world is safe.
			server.saveAll(false, true, false);

			ApaceCreatorModClient.LOGGER.info("Buildplate world start finished in {} ms (size {}, offset {})",
					System.currentTimeMillis() - startedAt, size, offset);
			publishMessages(server, messages);
		} catch (Exception e) {
			ApaceCreatorModClient.LOGGER.error("Buildplate world start failed", e);
			try {
				// Fall back to a clean template world so the creation is still usable.
				BuildplatePresets.buildTemplate(overworld, size);
				BuildplatePresets.applyWorldSetup(server, overworld, size, BuildplatePresets.PLATE_OFFSET, false);
				publishMessages(server, List.of(Text.literal(
						"Buildplate setup failed: " + e + " — a clean empty plate was created instead.")
						.formatted(Formatting.RED)));
			} catch (Exception fallbackError) {
				ApaceCreatorModClient.LOGGER.error("Buildplate world start fallback failed too", fallbackError);
			}
		}
	}

	private static void publishMessages(MinecraftServer server, List<Text> messages) {
		if (server.getPlayerManager().getCurrentPlayerCount() > 0) {
			for (Text message : messages) {
				server.getPlayerManager().broadcast(message, false);
			}
			return;
		}
		// The host player joins a few ticks after the server starts; hold the
		// messages until the connect hook delivers them (PlayerManagerMixin).
		pendingMessages = messages;
	}

	/** Called when a player connects (server thread); delivers held-back messages once. */
	public static void deliverPendingMessages(ServerPlayerEntity player) {
		List<Text> messages = pendingMessages;
		if (messages == null) {
			return;
		}
		pendingMessages = null;
		for (Text message : messages) {
			player.sendMessage(message, false);
		}
	}
}
