package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.gen.WorldPreset;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorConfig;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorLayer;
import org.jetbrains.annotations.Nullable;

/**
 * Constants and server-side helpers for the datapack-defined
 * {@code apace_creator:buildplate} world preset.
 *
 * <p>The preset (see {@code data/apace_creator/worldgen/world_preset/buildplate.json}
 * in the mod jar) is a superflat generator that is void everywhere except a
 * single safety bedrock layer at the bottom of the world. The plate ground
 * itself is laid out by the mod on world start (see {@link BuildplateWorldStart}):
 * bedrock at Y=0, stone Y=1..4, dirt Y=5..9, grass block at Y=10 — so the plate
 * surface sits at {@link #PLATE_OFFSET} = 10, which is the default metadata
 * offset for worlds created with this preset.
 */
public final class BuildplatePresets {
	public static final Identifier PRESET_ID = new Identifier(ApaceCreatorModClient.MOD_ID, "buildplate");
	public static final RegistryKey<WorldPreset> PRESET_KEY = RegistryKey.of(RegistryKeys.WORLD_PRESET, PRESET_ID);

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
		ChunkGenerator generator = world.getChunkManager().getChunkGenerator();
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

	/** Whether the given world-preset registry entry is our buildplate preset. */
	public static boolean isSelectedPreset(@Nullable RegistryEntry<WorldPreset> preset) {
		return preset != null
				&& preset.getKey().map(key -> key.getValue().equals(PRESET_ID)).orElse(false);
	}

	/**
	 * Lays out the plate ground template inside the four chunks around the
	 * origin. Columns inside the plate bounds get the full ground stack
	 * (bedrock Y=0, stone, dirt, grass at {@link #PLATE_OFFSET}); everything
	 * else is cleared to air, keeping only the generator's safety bedrock layer
	 * at the very bottom of the world. Must run on the server thread.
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
		for (int chunkX = -1; chunkX <= 0; chunkX++) {
			for (int chunkZ = -1; chunkZ <= 0; chunkZ++) {
				for (int x = chunkX << 4; x < (chunkX + 1) << 4; x++) {
					for (int z = chunkZ << 4; z < (chunkZ + 1) << 4; z++) {
						boolean inPlate = x >= plateMin && x <= plateMax && z >= plateMin && z <= plateMax;
						for (int y = minY; y <= maxY; y++) {
							BlockState target = templateState(inPlate, y, grass, dirt, stone, bedrock, air);
							BlockPos pos = new BlockPos(x, y, z);
							if (world.getBlockState(pos) != target) {
								world.setBlockState(pos, target, SET_FLAGS);
								changed++;
							}
						}
					}
				}
			}
		}
		// Debug level: a fresh void world only needs writes for the plate stack itself.
		ApaceCreatorModClient.LOGGER.debug("Buildplate template: {} blocks written (size {})", changed, size);
	}

	private static BlockState templateState(boolean inPlate, int y, BlockState grass, BlockState dirt,
			BlockState stone, BlockState bedrock, BlockState air) {
		if (y > PLATE_OFFSET || y < PLATE_OFFSET - 10) {
			return air;
		}
		if (y == PLATE_OFFSET) {
			return grass;
		}
		if (!inPlate) {
			return air;
		}
		if (y == PLATE_OFFSET - 10) {
			return bedrock;
		}
		return y >= PLATE_OFFSET - 5 ? dirt : stone;
	}

	/**
	 * Applies the shared world setup for a buildplate world: world border exactly
	 * on the plate bounds (centered on 0,0), morning (or night) time, spawn at the
	 * plate center one block above the ground, and the persisted {@link ApaceState}.
	 * Must run on the server thread.
	 */
	public static void applyWorldSetup(MinecraftServer server, ServerWorld world, int size, int offset,
			boolean night) {
		WorldBorder border = world.getWorldBorder();
		border.setCenter(0.0D, 0.0D);
		// WorldBorder size is the diameter: center (0,0) with diameter = size makes
		// the playable area exactly the plate bounds, same as the prepare screen.
		border.setSize(size);

		world.setTimeOfDay(night ? 18000L : 1000L);
		world.setSpawnPos(new BlockPos(0, offset + 1, 0), 0.0f);

		ApaceState state = ApaceState.get(world);
		state.apply(size, offset, night, true);
		world.getPersistentStateManager().save();
	}
}
