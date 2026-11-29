package io.github.apaceproject.creatormod.util;

import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * The buildplate "corner barrier marker": a single {@code minecraft:barrier}
 * block placed on one of the four corner columns of the plate footprint, used
 * to choose the preview camera angle at export time.
 *
 * <p>The marker condition is strict: <b>exactly one</b> barrier block in the
 * whole plate area (columns {@code -size/2 .. size/2-1} on both axes, full
 * world height) <b>and</b> its X/Z must be one of the four corner columns
 * {@code (minX,minZ), (minX,maxZ), (maxX,minZ), (maxX,maxZ)} of the plate
 * footprint — which are inside the world border by definition. Y is
 * irrelevant; any height counts.
 *
 * <p>When the condition holds, the preview camera rotates in 90° steps so the
 * corner carrying the barrier is the corner nearest to the camera (see
 * {@link #cornerYaw(BlockPos)}), and the barrier itself is excluded from both
 * {@code preview.png} and the exported region data — importing the ZIP back
 * reproduces the plate without it (see {@code BuildplatePreview} and
 * {@code BuildplateExporter}).
 *
 * <p>When the condition does <b>not</b> hold (zero barriers, more than one, or
 * a single barrier anywhere else), nothing changes: the preview keeps its
 * fixed 45° corner view and barrier blocks are exported as ordinary content.
 */
public final class CornerBarrierMarker {
	/** Vanilla id of the marker block. */
	public static final String BARRIER_ID = "minecraft:barrier";

	private CornerBarrierMarker() {
	}

	/**
	 * Scans the plate area (columns {@code -size/2 .. size/2-1}, full height)
	 * for the marker. Runs on the server thread, like
	 * {@code BuildplatePreview#scanTopY}.
	 *
	 * @return the barrier block position when the marker condition holds
	 *         (exactly one barrier, on a corner column); {@code null} otherwise
	 */
	public static @Nullable BlockPos find(ServerWorld world, int size) {
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		int bottomY = world.getBottomY();
		int topY = world.getTopY(); // Exclusive.
		BlockPos marker = null;
		int barriers = 0;
		BlockPos.Mutable pos = new BlockPos.Mutable();
		scan:
		for (int x = plateMin; x <= plateMax; x++) {
			for (int z = plateMin; z <= plateMax; z++) {
				for (int y = bottomY; y < topY; y++) {
					if (world.getBlockState(pos.set(x, y, z)).isOf(Blocks.BARRIER)) {
						barriers++;
						if (barriers > 1) {
							break scan; // Not a marker: barriers are ordinary content.
						}
						// pos is mutable — copy the position.
						marker = pos.toImmutable();
					}
				}
			}
		}
		if (barriers != 1) {
			return null;
		}
		assert marker != null;
		if (!isCornerColumn(marker.getX(), marker.getZ(), plateMin, plateMax)) {
			return null; // Single barrier off the corners: ordinary content too.
		}
		return marker;
	}

	/** Whether a block column is one of the four plate footprint corners. */
	public static boolean isCornerColumn(int x, int z, int plateMin, int plateMax) {
		boolean xCorner = x == plateMin || x == plateMax;
		boolean zCorner = z == plateMin || z == plateMax;
		return xCorner && zCorner;
	}

	/**
	 * The preview camera yaw that puts the corner carrying the marker nearest
	 * to the camera: one of the four diagonal views 45°/135°/225°/315°.
	 *
	 * <p>Math: {@code BuildplatePreview#fitCamera} places the camera at
	 * {@code -look · distance} from the plate center (0, 0), so the camera's
	 * horizontal offset direction for a Minecraft yaw is
	 * {@code (sin(yaw), -cos(yaw))}. The marker corner (block center
	 * {@code (x+0.5, z+0.5)}) lies exactly on one of the four diagonals, so
	 * picking the candidate yaw whose camera direction best matches the corner
	 * direction is exact: {@code (maxX,minZ) → 45°}, {@code (maxX,maxZ) → 135°},
	 * {@code (minX,maxZ) → 225°}, {@code (minX,minZ) → 315°}.
	 */
	public static float cornerYaw(BlockPos marker) {
		double cornerX = marker.getX() + 0.5;
		double cornerZ = marker.getZ() + 0.5;
		float bestYaw = 45.0f;
		double bestDot = -Double.MAX_VALUE;
		for (float yaw : new float[]{45.0f, 135.0f, 225.0f, 315.0f}) {
			double radians = Math.toRadians(yaw);
			double dot = Math.sin(radians) * cornerX - Math.cos(radians) * cornerZ;
			if (dot > bestDot) {
				bestDot = dot;
				bestYaw = yaw;
			}
		}
		return bestYaw;
	}
}
