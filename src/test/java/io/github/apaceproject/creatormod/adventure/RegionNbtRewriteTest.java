package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

/**
 * Chunk-NBT surgery for adventure exports, tested directly against hand-built
 * Anvil chunk compounds: command blocks become air, the chest cell becomes the
 * carrier block (also in sections the source chunk did not have), and block
 * entities of rewritten positions are dropped while neighbours survive.
 */
class RegionNbtRewriteTest {
	/** Blocks in one 16x16x16 chunk section. */
	private static final int SECTION_VOLUME = 16 * 16 * 16;
	private static final int MIN_PALETTE_BITS = 4;

	private static final String AIR = "minecraft:air";

	/** Anvil section voxel index: x fastest, then z, then y. */
	private static int voxel(int x, int y, int z) {
		return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
	}

	/** Builds one chunk NBT holding a single section with the given palette and voxels. */
	private static NbtCompound chunk(int sectionY, List<String> paletteIds, Map<Integer, Integer> voxels) {
		NbtCompound chunkNbt = new NbtCompound();
		NbtCompound section = new NbtCompound();
		section.putByte("Y", (byte) sectionY);
		NbtCompound blockStates = new NbtCompound();
		NbtList palette = new NbtList();
		for (String id : paletteIds) {
			NbtCompound entry = new NbtCompound();
			entry.putString("Name", id);
			palette.add(entry);
		}
		blockStates.put("palette", palette);
		int bits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(paletteIds.size() - 1));
		int valuesPerLong = 64 / bits;
		long mask = (1L << bits) - 1;
		int[] entries = new int[SECTION_VOLUME];
		voxels.forEach((index, paletteId) -> entries[index] = paletteId);
		long[] data = new long[SECTION_VOLUME / valuesPerLong];
		for (int i = 0; i < SECTION_VOLUME; i++) {
			data[i / valuesPerLong] |= ((long) entries[i] & mask) << ((i % valuesPerLong) * bits);
		}
		blockStates.putLongArray("data", data);
		section.put("block_states", blockStates);
		NbtList sections = new NbtList();
		sections.add(section);
		chunkNbt.put("sections", sections);
		return chunkNbt;
	}

	/** Decodes the palette entry name at one position, the way a vanilla reader would. */
	private static String blockAt(NbtCompound chunkNbt, BlockPos pos) {
		NbtList sections = chunkNbt.getList("sections", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < sections.size(); i++) {
			NbtCompound section = sections.getCompound(i);
			if (section.getByte("Y") != (pos.getY() >> 4)) {
				continue;
			}
			if (!section.contains("block_states", NbtElement.COMPOUND_TYPE)) {
				return AIR;
			}
			NbtCompound blockStates = section.getCompound("block_states");
			NbtList palette = blockStates.getList("palette", NbtElement.COMPOUND_TYPE);
			if (palette.size() == 1) {
				return palette.getCompound(0).getString("Name");
			}
			if (!blockStates.contains("data", NbtElement.LONG_ARRAY_TYPE)) {
				return AIR;
			}
			long[] data = blockStates.getLongArray("data");
			int bits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
			int valuesPerLong = 64 / bits;
			int index = voxel(pos.getX(), pos.getY(), pos.getZ());
			int longIndex = index / valuesPerLong;
			if (longIndex >= data.length) {
				return AIR;
			}
			int paletteId = (int) ((data[longIndex] >>> ((index % valuesPerLong) * bits)) & ((1L << bits) - 1));
			return palette.getCompound(paletteId).getString("Name");
		}
		return AIR;
	}

	private static NbtCompound blockEntity(String id, BlockPos pos) {
		NbtCompound be = new NbtCompound();
		be.putString("id", id);
		be.putInt("x", pos.getX());
		be.putInt("y", pos.getY());
		be.putInt("z", pos.getZ());
		return be;
	}

	private static boolean hasBlockEntity(NbtCompound chunkNbt, BlockPos pos) {
		NbtList blockEntities = chunkNbt.getList("block_entities", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < blockEntities.size(); i++) {
			NbtCompound be = blockEntities.getCompound(i);
			if (be.getInt("x") == pos.getX() && be.getInt("y") == pos.getY() && be.getInt("z") == pos.getZ()) {
				return true;
			}
		}
		return false;
	}

	@Test
	void setAirRewritesCommandBlocksToAir() {
		BlockPos commandBlock = new BlockPos(-3, 64, -3);
		Map<Integer, Integer> voxels = new HashMap<>();
		voxels.put(voxel(-3, 64, -3), 1); // command block
		voxels.put(voxel(-1, 64, -1), 3); // stone floor
		NbtCompound chunkNbt = chunk(4,
				List.of(AIR, "minecraft:command_block", "minecraft:cobblestone", "minecraft:stone"), voxels);

		RegionNbtRewrite.setAir(chunkNbt, List.of(commandBlock));

		assertEquals(AIR, blockAt(chunkNbt, commandBlock));
		assertEquals("minecraft:stone", blockAt(chunkNbt, new BlockPos(-1, 64, -1)), "neighbours survive");
	}

	@Test
	void setBlockForcesTheCarrierAtTheChestCell() {
		BlockPos chest = new BlockPos(-2, 64, -2);
		Map<Integer, Integer> voxels = new HashMap<>();
		voxels.put(voxel(-2, 64, -2), 2); // the cover block, as authored in the world
		voxels.put(voxel(-1, 64, -1), 3); // stone floor
		NbtCompound chunkNbt = chunk(4,
				List.of(AIR, "minecraft:command_block", "minecraft:cobblestone", "minecraft:stone"), voxels);

		RegionNbtRewrite.setBlock(chunkNbt, chest, BlockSpec.parse("minecraft:polished_andesite"));

		assertEquals("minecraft:polished_andesite", blockAt(chunkNbt, chest));
		assertEquals("minecraft:stone", blockAt(chunkNbt, new BlockPos(-1, 64, -1)), "neighbours survive");
	}

	@Test
	void setBlockCreatesItsSectionWhenMissing() {
		// The chest sits at Y=128 but the source chunk only has a section at Y=64.
		BlockPos chest = new BlockPos(2, 128, 2);
		NbtCompound chunkNbt = chunk(4, List.of(AIR, "minecraft:stone"), Map.of());

		RegionNbtRewrite.setBlock(chunkNbt, chest, BlockSpec.parse("minecraft:polished_andesite"));

		assertEquals("minecraft:polished_andesite", blockAt(chunkNbt, chest));
		// The fresh section is air everywhere else, and the old section is untouched.
		assertEquals(AIR, blockAt(chunkNbt, new BlockPos(3, 128, 3)));
		assertEquals(AIR, blockAt(chunkNbt, new BlockPos(2, 64, 2)));
	}

	@Test
	void setBlockAttachesTheSectionsListWhenTheChunkHadNone() {
		// A chunk NBT without a "sections" tag at all (defensive path).
		NbtCompound chunkNbt = new NbtCompound();
		BlockPos chest = new BlockPos(2, 64, 2);

		RegionNbtRewrite.setBlock(chunkNbt, chest, BlockSpec.parse("minecraft:polished_andesite"));

		assertEquals("minecraft:polished_andesite", blockAt(chunkNbt, chest));
		assertTrue(chunkNbt.contains("sections", NbtElement.LIST_TYPE));
	}

	@Test
	void setBlockNamespaceLessIdBecomesFullyQualified() {
		NbtCompound chunkNbt = new NbtCompound();
		RegionNbtRewrite.setBlock(chunkNbt, new BlockPos(2, 64, 2), BlockSpec.parse("polished_andesite"));
		NbtList palette = chunkNbt.getList("sections", NbtElement.COMPOUND_TYPE).getCompound(0)
				.getCompound("block_states").getList("palette", NbtElement.COMPOUND_TYPE);
		boolean hasQualified = false;
		for (int i = 0; i < palette.size(); i++) {
			hasQualified |= palette.getCompound(i).getString("Name").equals("minecraft:polished_andesite");
		}
		assertTrue(hasQualified, "palette ids must be fully qualified: " + palette);
	}

	@Test
	void removeBlockEntitiesDropsOnlyTheListedPositions() {
		NbtCompound chunkNbt = new NbtCompound();
		NbtList blockEntities = new NbtList();
		blockEntities.add(blockEntity("minecraft:command_block", new BlockPos(-3, 64, -3)));
		blockEntities.add(blockEntity("minecraft:command_block", new BlockPos(-3, 65, -3)));
		blockEntities.add(blockEntity("minecraft:chest", new BlockPos(4, 64, 4)));
		chunkNbt.put("block_entities", blockEntities);

		RegionNbtRewrite.removeBlockEntities(chunkNbt,
				Set.of(new BlockPos(-3, 64, -3), new BlockPos(-3, 65, -3)));

		assertFalse(hasBlockEntity(chunkNbt, new BlockPos(-3, 64, -3)));
		assertFalse(hasBlockEntity(chunkNbt, new BlockPos(-3, 65, -3)));
		assertTrue(hasBlockEntity(chunkNbt, new BlockPos(4, 64, 4)), "unrelated block entities survive");
	}

	@Test
	void removeBlockEntitiesToleratesMissingList() {
		NbtCompound chunkNbt = new NbtCompound();
		RegionNbtRewrite.removeBlockEntities(chunkNbt, Set.of(new BlockPos(0, 64, 0)));
		assertFalse(chunkNbt.contains("block_entities"));
	}
}
