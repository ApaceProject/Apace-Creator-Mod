package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import io.github.apaceproject.creatormod.BuildplatePendingCreation;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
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
	/**
	 * The site's Creator Mod page — the adventures documentation, with the
	 * interactive trigger builder. Points at the stable site on purpose: the
	 * page goes live there when the current dev-site redesign merges to main.
	 */
	private static final String ADVENTURES_DOCS_URL = "https://apaceproject.github.io/mod.html";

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
			BlockPos spawn;
			List<Text> messages;
			if (zipPath != null) {
				BuildplateImport.Result result = BuildplateImport.inject(server, overworld, zipPath,
						pending.zipName() == null ? "buildplate" : pending.zipName());
				size = result.size();
				offset = result.offset();
				night = result.night();
				// The import's settle pass has run inside inject(): the world state is
				// final, so the spawn can be derived from it now (the metadata offset
				// can lie — builds may sit higher/lower or cover the plate center).
				spawn = resolveSpawn(overworld, size, offset);
				messages = new ArrayList<>();
				messages.add(Text.literal(
						"Buildplate '" + result.plateName() + "' (" + result.size() + "×" + result.size()
						+ ") ready. Build inside the border, then open the Game Menu (Esc) → Export. Spawn at "
						+ coords(spawn) + ".")
						.formatted(Formatting.GREEN));
				if (result.adventure() != null) {
					messages.add(Text.literal(
							"Adventure '" + result.adventure().name() + "' (" + result.adventure().rarity().id()
							+ ", " + result.adventure().rules().size() + " rule(s)) imported — "
							+ "/adventure start playtests it, /adventure set edits it.")
							.formatted(Formatting.AQUA));
				}
			} else {
				offset = BuildplatePresets.PLATE_OFFSET;
				night = false;
				BuildplatePresets.buildTemplate(overworld, size);
				spawn = resolveSpawn(overworld, size, offset);
				messages = List.of(Text.literal(
						"Buildplate " + size + "×" + size + " ready. Build inside the border, then open the Game Menu (Esc) → Export. Spawn at "
								+ coords(spawn) + ".")
						.formatted(Formatting.GREEN));
			}

			BuildplatePresets.applyWorldSetup(server, overworld, size, offset, night, spawn);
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
				BlockPos spawn = resolveSpawn(overworld, size, BuildplatePresets.PLATE_OFFSET);
				BuildplatePresets.applyWorldSetup(server, overworld, size, BuildplatePresets.PLATE_OFFSET,
						false, spawn);
				publishMessages(server, List.of(Text.literal(
						"Buildplate setup failed: " + e + " — a clean empty plate was created instead.")
						.formatted(Formatting.RED)));
			} catch (Exception fallbackError) {
				ApaceCreatorModClient.LOGGER.error("Buildplate world start fallback failed too", fallbackError);
			}
		}
	}

	/**
	 * Spawn from the actual world state (see {@link BuildplatePresets#findSafeSpawn});
	 * falls back to the fixed plate-center spawn only if no standable column exists.
	 */
	private static BlockPos resolveSpawn(ServerWorld overworld, int size, int offset) {
		BlockPos spawn = BuildplatePresets.findSafeSpawn(overworld, size, offset);
		if (spawn == null) {
			ApaceCreatorModClient.LOGGER.warn(
					"No standable spawn column found on the plate (size {}, offset {}) — using the plate center",
					size, offset);
			return new BlockPos(0, offset + 1, 0);
		}
		ApaceCreatorModClient.LOGGER.info("Spawn set to {} (size {}, offset {})",
				coords(spawn), size, offset);
		return spawn;
	}

	/** Human-readable "x, y, z" for chat messages and logs. */
	private static String coords(BlockPos pos) {
		return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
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

	/**
	 * Chat hint for every join of a buildplate world — freshly created or
	 * re-entered: where to learn building adventures for the plate. Called
	 * from {@code PlayerManagerMixin} right after the held-back world-start
	 * messages, so on a fresh world the player sees the setup lines first,
	 * then this.
	 */
	public static void sendAdventuresHint(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		ServerWorld overworld = server == null ? null : server.getWorld(World.OVERWORLD);
		if (overworld == null || !BuildplatePresets.isBuildplateWorld(overworld)) {
			return; // Not a buildplate world: no hint.
		}
		player.sendMessage(adventuresHint(), false);
	}

	/**
	 * The hint line itself: gray lead-in, then the aqua, clickable link to
	 * the site's documentation page (short label, full URL on click).
	 */
	static Text adventuresHint() {
		return Text.literal("You can learn how to create adventures here: ")
				.formatted(Formatting.GRAY)
				.append(Text.literal("apaceproject.github.io/mod.html")
						.styled(style -> style
								.withColor(Formatting.AQUA)
								.withUnderline(true)
								.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, ADVENTURES_DOCS_URL))
								.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
										Text.literal("Open the Creator Mod documentation")))));
	}
}
