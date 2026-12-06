package io.github.apaceproject.creatormod.adventure;

import java.util.Set;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;

/**
 * Chunk-NBT surgery for adventure exports: rewrites blocks to air (command
 * blocks are stripped from the exported region data) and forces a block spec
 * at a position (the adventure chest cell always exports as its carrier
 * block). Pure NBT work on the copied chunk compounds, mirroring the corner
 * barrier marker exclusion in {@code BuildplateExporter}.
 */
public final class RegionNbtRewrite {
	private static final int SECTION_VOLUME = 16 * 16 * 16;
	private static final int MIN_PALETTE_BITS = 4;
	private static final String AIR_ID = "minecraft:air";

	private RegionNbtRewrite() {
	}

	/** Rewrites every listed position to air in the copied chunk NBT. */
	public static void setAir(NbtCompound chunkNbt, Iterable<BlockPos> positions) {
		for (BlockPos pos : positions) {
			setBlock(chunkNbt, pos, BlockSpec.air());
		}
	}

	/** Forces the given block spec at one position in the copied chunk NBT. */
	public static void setBlock(NbtCompound chunkNbt, BlockPos pos, BlockSpec spec) {
		NbtCompound entry = paletteEntry(spec);
		NbtList sections = chunkNbt.getList("sections", NbtElement.COMPOUND_TYPE);
		boolean sectionsAttached = chunkNbt.contains("sections", NbtElement.LIST_TYPE);
		NbtCompound section = findSection(sections, pos.getY() >> 4);
		if (section == null) {
			section = new NbtCompound();
			section.putByte("Y", (byte) (pos.getY() >> 4));
			NbtCompound blockStates = new NbtCompound();
			NbtList palette = new NbtList();
			palette.add(airEntry());
			palette.add(entry);
			blockStates.put("palette", palette);
			blockStates.putLongArray("data", new long[SECTION_VOLUME / (64 / bitsFor(2))]);
			section.put("block_states", blockStates);
			sections.add(section);
			if (!sectionsAttached) {
				// getList returned a detached list when the chunk had no
				// "sections" yet — attach it or the new section is lost.
				chunkNbt.put("sections", sections);
			}
		}
		NbtCompound blockStates = section.getCompound("block_states");
		if (!section.contains("block_states", NbtElement.COMPOUND_TYPE)) {
			section.put("block_states", blockStates);
		}
		int voxelIndex = (pos.getY() & 15) << 8 | (pos.getZ() & 15) << 4 | (pos.getX() & 15);
		forceEntryAt(blockStates, entry, voxelIndex);
	}

	/** Removes block entity data (e.g. command blocks turned to air) for the positions. */
	public static void removeBlockEntities(NbtCompound chunkNbt, Set<BlockPos> positions) {
		if (positions.isEmpty()) {
			return;
		}
		NbtList blockEntities = chunkNbt.getList("block_entities", NbtElement.COMPOUND_TYPE);
		NbtList kept = new NbtList();
		for (int i = 0; i < blockEntities.size(); i++) {
			NbtCompound be = blockEntities.getCompound(i);
			BlockPos bePos = new BlockPos(be.getInt("x"), be.getInt("y"), be.getInt("z"));
			if (!positions.contains(bePos)) {
				kept.add(be);
			}
		}
		if (kept.size() != blockEntities.size()) {
			chunkNbt.put("block_entities", kept);
		}
	}

	private static NbtCompound findSection(NbtList sections, int sectionY) {
		for (int i = 0; i < sections.size(); i++) {
			NbtCompound section = sections.getCompound(i);
			if (section.getByte("Y") == sectionY) {
				return section;
			}
		}
		return null;
	}

	private static void forceEntryAt(NbtCompound blockStates, NbtCompound entry, int voxelIndex) {
		NbtList palette = blockStates.getList("palette", NbtElement.COMPOUND_TYPE);
		int paletteSize = palette.size();
		if (paletteSize == 0) {
			palette.add(airEntry());
			paletteSize = 1;
		}
		int entryIndex = paletteIndexOf(palette, entry);
		if (entryIndex < 0) {
			palette.add(entry);
			entryIndex = paletteSize;
			paletteSize++;
		}
		int bits = bitsFor(paletteSize);
		int valuesPerLong = 64 / bits;
		long mask = (1L << bits) - 1;
		int[] entries = new int[SECTION_VOLUME];
		if (paletteSize > 1 || blockStates.contains("data", NbtElement.LONG_ARRAY_TYPE)) {
			long[] data = blockStates.contains("data", NbtElement.LONG_ARRAY_TYPE)
					? blockStates.getLongArray("data") : new long[0];
			for (int i = 0; i < SECTION_VOLUME; i++) {
				int longIndex = i / valuesPerLong;
				entries[i] = longIndex < data.length
						? (int) ((data[longIndex] >>> ((i % valuesPerLong) * bits)) & mask) : 0;
			}
		}
		entries[voxelIndex] = entryIndex;
		long[] packed = new long[(SECTION_VOLUME + valuesPerLong - 1) / valuesPerLong];
		for (int i = 0; i < SECTION_VOLUME; i++) {
			packed[i / valuesPerLong] |= ((long) entries[i] & mask) << ((i % valuesPerLong) * bits);
		}
		blockStates.putLongArray("data", packed);
	}

	private static int paletteIndexOf(NbtList palette, NbtCompound entry) {
		for (int i = 0; i < palette.size(); i++) {
			NbtCompound candidate = palette.getCompound(i);
			if (candidate.getString("Name").equals(entry.getString("Name"))
					&& candidate.getCompound("Properties").equals(entry.getCompound("Properties"))) {
				return i;
			}
		}
		return -1;
	}

	private static int bitsFor(int paletteSize) {
		return Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
	}

	private static NbtCompound airEntry() {
		NbtCompound entry = new NbtCompound();
		entry.putString("Name", AIR_ID);
		return entry;
	}

	private static NbtCompound paletteEntry(BlockSpec spec) {
		NbtCompound entry = new NbtCompound();
		// Region palettes always carry fully-qualified ids; a namespace-less
		// spec (e.g. "cobblestone") means the default minecraft namespace.
		entry.putString("Name", spec.id().contains(":") ? spec.id() : "minecraft:" + spec.id());
		if (!spec.properties().isEmpty()) {
			NbtCompound properties = new NbtCompound();
			spec.properties().forEach(properties::putString);
			entry.put("Properties", properties);
		}
		return entry;
	}
}
