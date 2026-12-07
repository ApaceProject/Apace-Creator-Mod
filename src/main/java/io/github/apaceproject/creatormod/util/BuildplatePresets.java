package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.dimension.DimensionTypes;
import net.minecraft.world.gen.WorldPreset;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorConfig;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorLayer;
import org.jetbrains.annotations.Nullable;

/**
 * Constants and helpers for the {@code apace_creator:buildplate} world preset.
 *
 * <p>The preset is a superflat generator in a true-void configuration: it lays
 * no blocks at all (since 0.3.2 — a single air layer, mirroring the vanilla
 * Void superflat preset; 0.3.0/0.3.1 used a single bedrock safety plane at the
 * world bottom, which worlds of those versions keep). It is registered
 * <em>programmatically</em> (see {@link #buildPreset}) instead of through a
 * {@code worldgen/world_preset} datapack JSON: the mod deliberately does not
 * depend on Fabric API, and Fabric Loader itself does not expose mod
 * {@code data/} folders as datapacks — that is Fabric API's resource-loader
 * module. A JSON preset would therefore never be read by the game.
 *
 * <p>The plate ground itself is laid out by the mod on world start (see
 * {@link BuildplateWorldStart}): bedrock at Y=0, stone Y=1..4, dirt Y=5..9,
 * grass block at Y=10 — so the plate surface sits at {@link #PLATE_OFFSET} = 10,
 * which is the default metadata offset for worlds created with this preset.
 */
public final class BuildplatePresets {
	/** Y level of the grass surface the preset's world-start hook lays out. */
	public static final int PLATE_OFFSET = 10;

	/**
	 * Batch world-edit flags for {@code setBlockState}: notify listeners (so the
	 * client re-renders sections) plus force-state/skip neighbour reactions for
	 * speed — there is no need to schedule hundreds of thousands of block
	 * physics updates for a one-time operation.
	 */
	public static final int SET_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

	private BuildplatePresets() {
	}

	/**
	 * Detection signature of the preset: a superflat generator whose biome is
	 * {@code minecraft:the_void} and whose layer stack is one of the two
	 * Buildplate forms — the v0.3.0/0.3.1 signature (a single bedrock layer, the
	 * old bottom safety plane) or the v0.3.2 signature (a single air layer or no
	 * layers at all, the true-void config — see {@link #isBuildplateGenerator}).
	 * Worlds created with either version keep being recognized.
	 */
	public static boolean isBuildplateWorld(ServerWorld world) {
		return isBuildplateGenerator(world.getChunkManager().getChunkGenerator());
	}

	/**
	 * Whether the given world-preset registry entry is a Buildplate preset —
	 * either the programmatic one registered by this mod or (in a setup that
	 * also loads datapacks, e.g. with Fabric API present) a JSON preset with the
	 * same signature. Signature-based on purpose: the programmatic entry is a
	 * direct {@link RegistryEntry} without a registry key.
	 */
	public static boolean isBuildplatePreset(@Nullable RegistryEntry<WorldPreset> preset) {
		return preset != null && isBuildplatePreset(preset.value());
	}

	/** Same signature check on the preset value itself. */
	public static boolean isBuildplatePreset(@Nullable WorldPreset preset) {
		if (preset == null) {
			return false;
		}
		return preset.getOverworld().map(options -> isBuildplateGenerator(options.chunkGenerator())).orElse(false);
	}

	/**
	 * Same signature check on a bare overworld generator (also used by the UI
	 * side). Accepts both Buildplate generator forms:
	 * <ul>
	 * <li><b>v0.3.0/0.3.1</b> — a superflat generator with a single bedrock
	 * layer (the old bottom safety plane), or</li>
	 * <li><b>v0.3.2+</b> — a superflat generator whose layer stack is a single
	 * air layer (the vanilla Void superflat preset shape) or empty, so the
	 * generator itself lays no blocks.</li>
	 * </ul>
	 * In both cases the biome must be {@code minecraft:the_void}. Vanilla
	 * world-preset entries (normal, flat, large biomes, amplified, single biome)
	 * match neither form — the vanilla "flat" preset uses a plains biome and a
	 * bedrock+dirt+grass stack — so only Buildplate worlds hit this.
	 */
	public static boolean isBuildplateGenerator(ChunkGenerator generator) {
		if (!(generator instanceof FlatChunkGenerator flatGenerator)) {
			return false;
		}
		FlatChunkGeneratorConfig config = flatGenerator.getConfig();
		if (!isBuildplateLayerStack(config.getLayers())) {
			return false;
		}
		return config.getBiome().getKey().map(key -> key.equals(BiomeKeys.THE_VOID)).orElse(false);
	}

	/** The Buildplate layer stacks: the old single-bedrock form or the new single-air/empty form. */
	private static boolean isBuildplateLayerStack(List<FlatChunkGeneratorLayer> layers) {
		// v0.3.0/0.3.1: one bedrock layer at the world bottom.
		if (layers.size() == 1 && layers.get(0).getBlockState().getBlock() == Blocks.BEDROCK) {
			return true;
		}
		// v0.3.2: true void — one air layer (vanilla Void preset shape) or no layers;
		// either way the generator contributes no blocks and no bedrock plane.
		return layers.isEmpty()
				|| (layers.size() == 1 && layers.get(0).getBlockState().getBlock() == Blocks.AIR);
	}

	/**
	 * Builds the Buildplate world preset in code: a true-void superflat config —
	 * the layer shape of the vanilla Void superflat preset (one air layer) with
	 * a {@code minecraft:the_void} biome, the vanilla overworld dimension type
	 * and no structure sets. The generator lays no blocks anywhere: no bottom
	 * bedrock plane, all real content comes from the mod-built template
	 * ({@link #buildTemplate}) or an imported buildplate.
	 *
	 * <p>Mirrored from vanilla 1.20.4 {@code FlatLevelGeneratorPresets.Registrar#bootstrap}
	 * (CFR decompile, yarn 1.20.4+build.1):<br>
	 * {@code this.createAndRegister(THE_VOID, Blocks.BARRIER, BiomeKeys.THE_VOID,
	 * ImmutableSet.of(), true, false, new FlatChunkGeneratorLayer(1, Blocks.AIR));}
	 *
	 * <p>Unlike the vanilla preset this config deliberately leaves features and
	 * lakes disabled (the {@code enableFeatures()} call the vanilla preset makes
	 * is not mirrored): enabling features would pull in {@code the_void}'s
	 * {@code VOID_START_PLATFORM} placed feature and generate a floating stone
	 * disk below the spawn chunks — the preset must generate nothing at all.
	 *
	 * <p>Must be called with the creation screen's registry manager so the
	 * biome/dimension-type entries resolve against the same registries the world
	 * will be created with.
	 */
	public static WorldPreset buildPreset(DynamicRegistryManager.Immutable registries) {
		RegistryEntry<DimensionType> overworldType =
				registries.get(RegistryKeys.DIMENSION_TYPE).entryOf(DimensionTypes.OVERWORLD);
		RegistryEntry<Biome> voidBiome = registries.get(RegistryKeys.BIOME).entryOf(BiomeKeys.THE_VOID);
		FlatChunkGeneratorConfig config = new FlatChunkGeneratorConfig(Optional.empty(), voidBiome, List.of());
		config.getLayers().add(new FlatChunkGeneratorLayer(1, Blocks.AIR));
		config.updateLayerBlocks();
		return new WorldPreset(Map.of(DimensionOptions.OVERWORLD,
				new DimensionOptions(overworldType, new FlatChunkGenerator(config))));
	}

	/**
	 * Lays out the plate ground template on exactly the chosen plate bounds:
	 * every column with {@code plateMin <= x <= plateMax} and
	 * {@code plateMin <= z <= plateMax} gets the full ground stack (bedrock
	 * Y=0, stone Y=1..4, dirt Y=5..9, grass at {@link #PLATE_OFFSET}), and
	 * nothing at all is written outside those bounds — the Buildplate preset is
	 * a true void (the generator lays no blocks; 0.3.0/0.3.1 worlds keep their
	 * old bottom bedrock plane below), so the world outside the plate stays
	 * empty. Must run on the server thread.
	 */
	public static void buildTemplate(ServerWorld world, int size) {
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		// Leave the generator's own bottom layer untouched: an air layer in 0.3.2+
		// worlds, the old safety bedrock plane in 0.3.0/0.3.1 worlds.
		int minY = world.getBottomY() + 1;
		int maxY = world.getTopY() - 1;

		BlockState grass = Blocks.GRASS_BLOCK.getDefaultState();
		BlockState dirt = Blocks.DIRT.getDefaultState();
		BlockState stone = Blocks.STONE.getDefaultState();
		BlockState bedrock = Blocks.BEDROCK.getDefaultState();
		BlockState air = Blocks.AIR.getDefaultState();

		int changed = 0;
		for (int x = plateMin; x <= plateMax; x++) {
			for (int z = plateMin; z <= plateMax; z++) {
				for (int y = minY; y <= maxY; y++) {
					BlockState target = templateState(y, grass, dirt, stone, bedrock, air);
					BlockPos pos = new BlockPos(x, y, z);
					if (world.getBlockState(pos) != target) {
						world.setBlockState(pos, target, SET_FLAGS);
						changed++;
					}
				}
			}
		}
		// Debug level: a fresh void world only needs writes for the plate stack itself.
		ApaceCreatorModClient.LOGGER.debug("Buildplate template: {} blocks written (size {})", changed, size);
	}

	/** One column of the plate ground stack: bedrock@0, stone 1-4, dirt 5-9, grass@10, air elsewhere. */
	private static BlockState templateState(int y, BlockState grass, BlockState dirt,
			BlockState stone, BlockState bedrock, BlockState air) {
		if (y > PLATE_OFFSET || y < PLATE_OFFSET - 10) {
			return air;
		}
		if (y == PLATE_OFFSET) {
			return grass;
		}
		if (y == PLATE_OFFSET - 10) {
			return bedrock;
		}
		return y >= PLATE_OFFSET - 5 ? dirt : stone;
	}

	/**
	 * Finds a safe spawn position from the actual world state, so the host
	 * always spawns INSIDE the plate border and ON TOP of the plate — never
	 * under it and never inside blocks (the metadata offset can lie for
	 * imported plates, e.g. when the build sits on different ground or a
	 * structure occupies the center).
	 *
	 * <p>Search order: the exact plate center first, then Chebyshev rings
	 * outward (nearest column wins), clamped to the plate bounds (the border
	 * bounds, {@code -size/2 .. size/2-1}). A column qualifies when its topmost
	 * non-air block is a solid block with two air blocks above it — i.e. the
	 * player can stand there without suffocating. Columns whose surface sits
	 * exactly at {@code expectedOffset} (the plate ground: grass level for fresh
	 * templates, metadata offset for imports) win immediately, so the host lands
	 * on the plate ground rather than on top of a build; otherwise the nearest
	 * standable column of the ring order is used (e.g. a flat roof). Must run
	 * on the server thread, after the template build or the import settle pass.
	 *
	 * @return the spawn position (feet level, one above the surface), or
	 *         {@code null} when no standable column exists anywhere on the
	 *         plate — the caller falls back to the fixed plate-center spawn.
	 */
	public static @Nullable BlockPos findSafeSpawn(ServerWorld world, int size, int expectedOffset) {
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		int bottomY = world.getBottomY();
		int topY = world.getTopY(); // Exclusive.
		BlockPos nearestStandable = null;
		for (int ring = 0; ring <= size; ring++) {
			for (int dx = -ring; dx <= ring; dx++) {
				for (int dz = -ring; dz <= ring; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
						continue; // Ring edge only.
					}
					int x = dx;
					int z = dz;
					if (x < plateMin || x > plateMax || z < plateMin || z > plateMax) {
						continue; // Clamped: stays inside the border.
					}
					int top = topNonAirY(world, x, z, bottomY, topY);
					if (top == Integer.MIN_VALUE || top + 2 >= topY) {
						continue; // Empty void column, or no standing space within the world.
					}
					BlockPos floorPos = new BlockPos(x, top, z);
					if (!world.getBlockState(floorPos).isSolidBlock(world, floorPos)) {
						continue; // Fluids, plants and other non-standable surfaces.
					}
					BlockPos spawnPos = floorPos.up();
					if (!world.getBlockState(spawnPos).isAir()
							|| !world.getBlockState(spawnPos.up()).isAir()) {
						continue; // Blocked above (e.g. inside/under a structure): never suffocate.
					}
					if (top == expectedOffset) {
						return spawnPos; // The plate ground surface — always preferred.
					}
					if (nearestStandable == null) {
						nearestStandable = spawnPos;
					}
				}
			}
		}
		return nearestStandable;
	}

	/** Highest non-air Y in one column ({@code Integer.MIN_VALUE} for an empty column). */
	private static int topNonAirY(ServerWorld world, int x, int z, int bottomY, int topY) {
		BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int y = topY - 1; y >= bottomY; y--) {
			if (!world.getBlockState(pos.set(x, y, z)).isAir()) {
				return y;
			}
		}
		return Integer.MIN_VALUE;
	}

	/**
	 * Applies the shared world setup for a buildplate world: world border exactly
	 * on the plate bounds (centered on 0,0), clear weather, morning (or night)
	 * time, spawn at {@code spawnPos} (see {@link #findSafeSpawn}), and the
	 * persisted {@link ApaceState}. The gamemode is never touched — the host
	 * plays with whatever they picked on the world creation screen. Must run on
	 * the server thread.
	 */
	public static void applyWorldSetup(MinecraftServer server, ServerWorld world, int size, int offset,
			boolean night, BlockPos spawnPos) {
		WorldBorder border = world.getWorldBorder();
		border.setCenter(0.0D, 0.0D);
		// WorldBorder size is the diameter: center (0,0) with diameter = size makes
		// the playable area exactly the plate bounds.
		border.setSize(size);

		world.setTimeOfDay(night ? 18000L : 1000L);
		// The plate keeps its authored time forever (an Earth plate is a fixed
		// diorama): a night plate must not roll into daylight, where its undead
		// guardians would burn to death without a player ever touching them.
		world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
		// Clear sky for the whole session (same call shape as vanilla "/weather
		// clear"; durations are tick counts).
		world.setWeather(600000, 0, false, false);
		world.setSpawnPos(spawnPos, 0.0f);

		ApaceState state = ApaceState.get(world);
		state.apply(size, offset, night, true);
		world.getPersistentStateManager().save();
	}
}
