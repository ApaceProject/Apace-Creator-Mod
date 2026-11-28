package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceState;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.border.WorldBorder;

/**
 * Server-side world preparation for a buildplate: sets the world border, the
 * time of day and (optionally) rebuilds a clean plate ground. Must be run on
 * the integrated server thread.
 */
public final class BuildplatePrep {
	/**
	 * Batch world-edit flags for {@code setBlockState}: notify listeners (so the
	 * client re-renders sections) plus force-state/skip neighbour reactions for
	 * speed — there is no need to schedule hundreds of thousands of block
	 * physics updates for a one-time operation.
	 */
	private static final int SET_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

	/**
	 * Ground layers, relative to the surface {@code offset} (default 63):
	 * bedrock floor at offset-10, 4 stone (offset-9 .. offset-6),
	 * 5 dirt (offset-5 .. offset-1), grass block at offset.
	 */
	private static final int GROUND_DEPTH = 10;

	private BuildplatePrep() {
	}

	public static void prepare(MinecraftServer server, int size, int offset, boolean rebuildGround) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		if (world == null) {
			throw new IllegalStateException("The overworld is not available");
		}

		WorldBorder border = world.getWorldBorder();
		border.setCenter(0.0D, 0.0D);
		// WorldBorder size is the diameter: center (0,0) with diameter = size makes
		// the playable area exactly the plate bounds (blocks -size/2 .. size/2-1
		// have their centers inside the border), so no extra margin is needed.
		border.setSize(size);

		// Bright morning light for building.
		world.setTimeOfDay(1000L);

		if (rebuildGround) {
			rebuildGround(world, size, offset);
		}
	}

	/**
	 * Clears a 32x32 chunk-aligned area around the origin and lays the plate
	 * ground inside the plate bounds only.
	 *
	 * <p>The clearing area deliberately spans the full chunks -1..0 on both axes
	 * (32x32 columns) no matter how small the plate is: those are exactly the
	 * four chunks an export copies, so everything outside the plate bounds ends
	 * up as clean air in the exported buildplate instead of leftover terrain.
	 */
	private static void rebuildGround(ServerWorld world, int size, int offset) {
		int plateMinX = -size / 2;
		int plateMaxX = size / 2 - 1;
		int plateMinZ = -size / 2;
		int plateMaxZ = size / 2 - 1;

		// Cleared to the full world height (not just Y=127): mountains and trees
		// from normal world generation can reach far above 127 and would otherwise
		// be exported as floating islands above the plate.
		int minY = world.getBottomY();
		int maxY = world.getTopY() - 1;

		BlockState grass = Blocks.GRASS_BLOCK.getDefaultState();
		BlockState dirt = Blocks.DIRT.getDefaultState();
		BlockState stone = Blocks.STONE.getDefaultState();
		BlockState bedrock = Blocks.BEDROCK.getDefaultState();
		BlockState air = Blocks.AIR.getDefaultState();

		for (int chunkX = -1; chunkX <= 0; chunkX++) {
			for (int chunkZ = -1; chunkZ <= 0; chunkZ++) {
				// Work chunk by chunk so the edited volume stays bounded.
				for (int x = chunkX << 4; x < (chunkX + 1) << 4; x++) {
					for (int z = chunkZ << 4; z < (chunkZ + 1) << 4; z++) {
						boolean inPlate = x >= plateMinX && x <= plateMaxX && z >= plateMinZ && z <= plateMaxZ;
						for (int y = minY; y <= maxY; y++) {
							BlockState target = targetState(inPlate, y, offset, grass, dirt, stone, bedrock, air);
							BlockPos pos = new BlockPos(x, y, z);
							if (world.getBlockState(pos) != target) {
								world.setBlockState(pos, target, SET_FLAGS);
							}
						}
					}
				}
			}
		}
	}

	private static BlockState targetState(boolean inPlate, int y, int offset, BlockState grass, BlockState dirt,
			BlockState stone, BlockState bedrock, BlockState air) {
		if (!inPlate || y > offset || y < offset - GROUND_DEPTH) {
			return air;
		}
		if (y == offset) {
			return grass;
		}
		if (y >= offset - 5) {
			return dirt;
		}
		if (y >= offset - 9) {
			return stone;
		}
		return bedrock;
	}

	/**
	 * Persists the buildplate configuration into the world's persistent state.
	 * Must be called on the server thread after {@link #prepare}.
	 */
	public static void saveState(MinecraftServer server, int size, int offset, boolean night) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		if (world == null) {
			throw new IllegalStateException("The overworld is not available");
		}
		ApaceState state = ApaceState.get(world);
		state.apply(size, offset, night, true);
		world.getPersistentStateManager().save();
	}
}
