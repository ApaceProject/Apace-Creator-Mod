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
 * <p>The preset is a superflat generator that is void everywhere except a
 * single safety bedrock layer at the bottom of the world. It is registered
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
	 * Detection signature of the preset: a superflat generator whose only layer
	 * is bedrock and whose biome is {@code minecraft:the_void}. No vanilla
	 * superflat preset matches this (the vanilla "Void" preset uses a single
	 * air layer), so a plain void world keeps the v0.1 behavior.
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

	/** Same signature check on a bare overworld generator (also used by the UI side). */
	public static boolean isBuildplateGenerator(ChunkGenerator generator) {
		if (!(generator instanceof FlatChunkGenerator flatGenerator)) {
			return false;
		}
		FlatChunkGeneratorConfig config = flatGenerator.getConfig();
		List<FlatChunkGeneratorLayer> layers = config.getLayers();
		if (layers.size() != 1 || layers.get(0).getBlockState().getBlock() != Blocks.BEDROCK) {
			return false;
		}
		return config.getBiome().getKey().map(key -> key.equals(BiomeKeys.THE_VOID)).orElse(false);
	}

	/**
	 * Builds the Buildplate world preset in code — the exact equivalent of the
	 * former datapack JSON (one bedrock layer, void biome, vanilla overworld
	 * dimension type, no structure sets). Must be called with the creation
	 * screen's registry manager so the biome/dimension-type entries resolve
	 * against the same registries the world will be created with.
	 */
	public static WorldPreset buildPreset(DynamicRegistryManager.Immutable registries) {
		RegistryEntry<DimensionType> overworldType =
				registries.get(RegistryKeys.DIMENSION_TYPE).entryOf(DimensionTypes.OVERWORLD);
		RegistryEntry<Biome> voidBiome = registries.get(RegistryKeys.BIOME).entryOf(BiomeKeys.THE_VOID);
		FlatChunkGeneratorConfig config = new FlatChunkGeneratorConfig(Optional.empty(), voidBiome, List.of());
		config.getLayers().add(new FlatChunkGeneratorLayer(1, Blocks.BEDROCK));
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
	 * void with only the generator's safety bedrock layer at the very bottom of
	 * the world, so the world outside the plate stays empty. Must run on the
	 * server thread.
	 */
	public static void buildTemplate(ServerWorld world, int size) {
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		int minY = world.getBottomY() + 1; // The generator's safety bedrock at the bottom stays untouched.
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
	 * Applies the shared world setup for a buildplate world: world border exactly
	 * on the plate bounds (centered on 0,0), clear weather, morning (or night)
	 * time, spawn at the plate center one block above the ground, and the
	 * persisted {@link ApaceState}. The gamemode is never touched — the host
	 * plays with whatever they picked on the world creation screen. Must run on
	 * the server thread.
	 */
	public static void applyWorldSetup(MinecraftServer server, ServerWorld world, int size, int offset,
			boolean night) {
		WorldBorder border = world.getWorldBorder();
		border.setCenter(0.0D, 0.0D);
		// WorldBorder size is the diameter: center (0,0) with diameter = size makes
		// the playable area exactly the plate bounds.
		border.setSize(size);

		world.setTimeOfDay(night ? 18000L : 1000L);
		// Clear sky for the whole session (same call shape as vanilla "/weather
		// clear"; durations are tick counts).
		world.setWeather(600000, 0, false, false);
		world.setSpawnPos(new BlockPos(0, offset + 1, 0), 0.0f);

		ApaceState state = ApaceState.get(world);
		state.apply(size, offset, night, true);
		world.getPersistentStateManager().save();
	}
}
