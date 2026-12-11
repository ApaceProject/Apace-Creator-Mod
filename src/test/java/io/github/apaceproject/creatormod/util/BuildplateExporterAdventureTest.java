package io.github.apaceproject.creatormod.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.apaceproject.creatormod.PlateMetadata;
import io.github.apaceproject.creatormod.adventure.Action;
import io.github.apaceproject.creatormod.adventure.AdventureJson;
import io.github.apaceproject.creatormod.adventure.AdventureSpec;
import io.github.apaceproject.creatormod.adventure.BlockSpec;
import io.github.apaceproject.creatormod.adventure.ChestSpec;
import io.github.apaceproject.creatormod.adventure.Condition;
import io.github.apaceproject.creatormod.adventure.Pos;
import io.github.apaceproject.creatormod.adventure.Rarity;
import io.github.apaceproject.creatormod.adventure.Rule;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The adventure part of the export flow against real region files and ZIPs:
 * {@code copyRegion} strips the authoring command blocks (air + dropped block
 * entities) and forces the chest's carrier block at the chest cell even without
 * an adventure, and {@code writeZip} embeds {@code adventure.json} as a valid,
 * round-trippable document only when an adventure exists — plus the metadata
 * JSON's optional community fields, which round-trip through the import-side
 * parser ({@link ApaceLibrary#readMetadata}) and stay absent when unset.
 */
class BuildplateExporterAdventureTest {
	private static final String AIR = "minecraft:air";
	private static final Set<String> SUPPORTED = Set.of(AIR, "minecraft:command_block",
			"minecraft:cobblestone", "minecraft:stone", "minecraft:polished_andesite");
	private static final int SECTION_VOLUME = 16 * 16 * 16;
	private static final int MIN_PALETTE_BITS = 4;

	// The authored plate: a command block lever rule and a placed chest (the
	// author marks it with /adventure set chest while looking at it).
	private static final BlockPos COMMAND_BLOCK = new BlockPos(-3, 64, -3);
	private static final BlockPos CHEST = new BlockPos(-2, 64, -2);
	private static final BlockPos MARKER = new BlockPos(-4, 64, -4);

	/** The shared "The Lever Cellar" spec (also used by the import-side test). */
	static AdventureSpec leverCellarSpec() {
		return new AdventureSpec(AdventureSpec.FORMAT, "test_lever_cellar", "The Lever Cellar",
				"KotPasztet", Rarity.RARE,
				new ChestSpec(new Pos(-2, 64, -2), BlockSpec.parse("minecraft:polished_andesite"),
						BlockSpec.parse("minecraft:cobblestone")),
				List.of(new Rule("cb_-3_64_-3",
						Condition.builder()
								.blockCell(new Pos(-3, 64, -3), BlockSpec.parse("minecraft:lever[powered=true]"))
								.build(),
						List.of(Action.chest()))));
	}

	// --- Anvil chunk helpers (mirroring the exporter's own encoding) -----------

	private static int voxel(int x, int y, int z) {
		return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
	}

	/** One chunk NBT: a section at Y=64 with the lever plate's blocks. */
	private static NbtCompound leverCellarChunk() {
		Map<Integer, Integer> voxels = new HashMap<>();
		voxels.put(voxel(-3, 64, -3), 1); // command block (authoring)
		voxels.put(voxel(-2, 64, -2), 2); // the chest as the author placed it
		voxels.put(voxel(-1, 64, -1), 3); // stone floor
		voxels.put(voxel(-4, 64, -4), 4); // corner barrier marker
		NbtCompound chunkNbt = new NbtCompound();
		NbtCompound section = new NbtCompound();
		section.putByte("Y", (byte) 4);
		NbtCompound blockStates = new NbtCompound();
		NbtList palette = new NbtList();
		for (String id : List.of(AIR, "minecraft:command_block", "minecraft:chest", "minecraft:stone",
				"minecraft:barrier")) {
			NbtCompound entry = new NbtCompound();
			entry.putString("Name", id);
			palette.add(entry);
		}
		blockStates.put("palette", palette);
		int bits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(5 - 1));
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

		NbtList blockEntities = new NbtList();
		NbtCompound commandEntity = new NbtCompound();
		commandEntity.putString("id", "minecraft:command_block");
		commandEntity.putInt("x", COMMAND_BLOCK.getX());
		commandEntity.putInt("y", COMMAND_BLOCK.getY());
		commandEntity.putInt("z", COMMAND_BLOCK.getZ());
		commandEntity.putString("Command",
				"adventure trigger when block.is(-3 64 -3, minecraft:lever[powered=true]) then chest.appear()");
		blockEntities.add(commandEntity);
		NbtCompound chestEntity = new NbtCompound();
		chestEntity.putString("id", "minecraft:chest");
		chestEntity.putInt("x", CHEST.getX());
		chestEntity.putInt("y", CHEST.getY());
		chestEntity.putInt("z", CHEST.getZ());
		blockEntities.add(chestEntity);
		NbtCompound strayEntity = new NbtCompound();
		strayEntity.putString("id", "minecraft:chest");
		strayEntity.putInt("x", 4);
		strayEntity.putInt("y", 64);
		strayEntity.putInt("z", 4);
		blockEntities.add(strayEntity);
		chunkNbt.put("block_entities", blockEntities);
		return chunkNbt;
	}

	private static String blockAt(NbtCompound chunkNbt, BlockPos pos) {
		NbtList sections = chunkNbt.getList("sections", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < sections.size(); i++) {
			NbtCompound section = sections.getCompound(i);
			if (section.getByte("Y") != (pos.getY() >> 4)) {
				continue;
			}
			NbtCompound blockStates = section.getCompound("block_states");
			NbtList palette = blockStates.getList("palette", NbtElement.COMPOUND_TYPE);
			long[] data = blockStates.getLongArray("data");
			int bits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
			int valuesPerLong = 64 / bits;
			int index = voxel(pos.getX(), pos.getY(), pos.getZ());
			int paletteId = (int) ((data[index / valuesPerLong] >>> ((index % valuesPerLong) * bits))
					& ((1L << bits) - 1));
			return palette.getCompound(paletteId).getString("Name");
		}
		return AIR;
	}

	private static boolean hasBlockEntity(NbtCompound chunkNbt, int x, int y, int z) {
		NbtList blockEntities = chunkNbt.getList("block_entities", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < blockEntities.size(); i++) {
			NbtCompound be = blockEntities.getCompound(i);
			if (be.getInt("x") == x && be.getInt("y") == y && be.getInt("z") == z) {
				return true;
			}
		}
		return false;
	}

	private static void writeChunk(Path dir, String fileName, ChunkPos chunk, NbtCompound chunkNbt)
			throws IOException {
		Files.createDirectories(dir);
		try (RegionFile region = new RegionFile(dir.resolve(fileName), dir, false);
				DataOutputStream out = region.getChunkOutputStream(chunk)) {
			NbtIo.writeCompound(chunkNbt, out);
		}
	}

	private static NbtCompound readChunk(Path dir, String fileName, ChunkPos chunk) throws IOException {
		try (RegionFile region = new RegionFile(dir.resolve(fileName), dir, false);
				DataInputStream in = region.getChunkInputStream(chunk)) {
			return NbtIo.readCompound(in);
		}
	}

	// --- copyRegion ------------------------------------------------------------

	@Test
	void copyRegionWithAdventureStripsCommandBlocksAndForcesTheCarrier(@TempDir Path tempDir) throws IOException {
		Path sourceDir = tempDir.resolve("source-region");
		Path destDir = tempDir.resolve("dest-region");
		writeChunk(sourceDir, "r.-1.-1.mca", new ChunkPos(-1, -1), leverCellarChunk());

		BuildplateExporter.copyRegion(sourceDir, destDir, -1, -1, List.of(new ChunkPos(-1, -1)), true,
				new TreeMap<>(), SUPPORTED, null, false, leverCellarSpec(), List.of(COMMAND_BLOCK));

		NbtCompound copied = readChunk(destDir, "r.-1.-1.mca", new ChunkPos(-1, -1));
		assertEquals(AIR, blockAt(copied, COMMAND_BLOCK), "command blocks never travel");
		assertFalse(hasBlockEntity(copied, COMMAND_BLOCK.getX(), COMMAND_BLOCK.getY(), COMMAND_BLOCK.getZ()),
				"the command block entity is dropped");
		assertEquals("minecraft:polished_andesite", blockAt(copied, CHEST),
				"the chest cell exports as its carrier block");
		assertFalse(hasBlockEntity(copied, CHEST.getX(), CHEST.getY(), CHEST.getZ()),
				"the placed chest's block entity is dropped with the carrier forced over it");
		assertEquals("minecraft:stone", blockAt(copied, new BlockPos(-1, 64, -1)), "the plate survives");
		assertTrue(hasBlockEntity(copied, 4, 64, 4), "unrelated block entities survive");
	}

	@Test
	void copyRegionWithoutAdventureStillStripsCommandBlocks(@TempDir Path tempDir) throws IOException {
		Path sourceDir = tempDir.resolve("source-region");
		Path destDir = tempDir.resolve("dest-region");
		writeChunk(sourceDir, "r.-1.-1.mca", new ChunkPos(-1, -1), leverCellarChunk());

		// No authored adventure (null) — but command blocks found on the plate
		// are still authoring scaffolding and never travel.
		BuildplateExporter.copyRegion(sourceDir, destDir, -1, -1, List.of(new ChunkPos(-1, -1)), true,
				new TreeMap<>(), SUPPORTED, null, false, null, List.of(COMMAND_BLOCK));

		NbtCompound copied = readChunk(destDir, "r.-1.-1.mca", new ChunkPos(-1, -1));
		assertEquals(AIR, blockAt(copied, COMMAND_BLOCK));
		assertFalse(hasBlockEntity(copied, COMMAND_BLOCK.getX(), COMMAND_BLOCK.getY(), COMMAND_BLOCK.getZ()));
		// Without an adventure the placed chest keeps exactly what the author
		// built — the block and its block entity.
		assertEquals("minecraft:chest", blockAt(copied, CHEST));
		assertTrue(hasBlockEntity(copied, CHEST.getX(), CHEST.getY(), CHEST.getZ()));
	}

	@Test
	void copyRegionVerbatimKeepsTheAuthoredCommandBlocksMarkerAndChest(@TempDir Path tempDir) throws IOException {
		Path sourceDir = tempDir.resolve("source-region");
		Path destDir = tempDir.resolve("authoring-region");
		writeChunk(sourceDir, "r.-1.-1.mca", new ChunkPos(-1, -1), leverCellarChunk());

		// The authoring part of the export: no rewriting at all — no
		// command-block stripping, no chest carrier, no marker exclusion, no
		// NoAI strip. The plate travels exactly as built, for re-import in
		// the mod and further editing.
		BuildplateExporter.copyRegion(sourceDir, destDir, -1, -1, List.of(new ChunkPos(-1, -1)), false,
				new TreeMap<>(), SUPPORTED, null, false, null, List.of());

		NbtCompound copied = readChunk(destDir, "r.-1.-1.mca", new ChunkPos(-1, -1));
		assertEquals("minecraft:command_block", blockAt(copied, COMMAND_BLOCK), "command blocks stay");
		assertEquals("adventure trigger when block.is(-3 64 -3, minecraft:lever[powered=true]) then chest.appear()",
				commandBlockEntityCommand(copied, COMMAND_BLOCK), "with their command NBT untouched");
		assertEquals("minecraft:chest", blockAt(copied, CHEST), "the placed chest stays as placed");
		assertTrue(hasBlockEntity(copied, CHEST.getX(), CHEST.getY(), CHEST.getZ()), "chest and all");
		assertEquals("minecraft:barrier", blockAt(copied, MARKER), "the corner barrier marker stays");
		assertEquals("minecraft:stone", blockAt(copied, new BlockPos(-1, 64, -1)), "the plate survives");
	}

	/** The "Command" tag of the command block entity at the position, or null. */
	private static String commandBlockEntityCommand(NbtCompound chunkNbt, BlockPos pos) {
		NbtList blockEntities = chunkNbt.getList("block_entities", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < blockEntities.size(); i++) {
			NbtCompound be = blockEntities.getCompound(i);
			if (be.getInt("x") == pos.getX() && be.getInt("y") == pos.getY() && be.getInt("z") == pos.getZ()) {
				return be.getString("Command");
			}
		}
		return null;
	}

	// --- writeZip ---------------------------------------------------------------

	/** Prepares a minimal temp dir with the sixteen region entries writeZip packs (both parts). */
	private static void prepareRegionDirs(Path tempDir) throws IOException {
		for (String folder : List.of("region", "entities", "authoring/region", "authoring/entities")) {
			Path dir = tempDir.resolve(folder);
			Files.createDirectories(dir);
			for (int regionX : new int[]{-1, 0}) {
				for (int regionZ : new int[]{-1, 0}) {
					Files.write(dir.resolve("r." + regionX + "." + regionZ + ".mca"), new byte[8192]);
				}
			}
		}
	}

	@Test
	void writeZipEmbedsARoundTrippableAdventureJson(@TempDir Path tempDir) throws IOException {
		prepareRegionDirs(tempDir);
		AdventureSpec adventure = leverCellarSpec();
		Path zipPath = tempDir.resolve("plate.buildplate");

		BuildplateExporter.writeZip(tempDir, zipPath, 16, 63, false, null, null, AdventureJson.write(adventure));

		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			assertNotNull(zip.getEntry(AdventureJson.ZIP_ENTRY), "adventure.json is embedded");
			assertNotNull(zip.getEntry("buildplate_metadata.json"));
			assertNotNull(zip.getEntry("region/r.-1.-1.mca"));
			assertNotNull(zip.getEntry("entities/r.0.0.mca"));
			assertNotNull(zip.getEntry("authoring/region/r.-1.-1.mca"), "the authoring block part is packed");
			assertNotNull(zip.getEntry("authoring/entities/r.0.0.mca"), "the authoring entity part is packed");
			assertEquals(18, zip.size(), "8 clean + 8 authoring region entries + metadata + adventure.json");
			assertNull(zip.getEntry("preview.png"), "no preview was supplied");
			ZipEntry entry = zip.getEntry(AdventureJson.ZIP_ENTRY);
			String json;
			try (var in = zip.getInputStream(entry)) {
				json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
			assertEquals(adventure, AdventureJson.parse(json), "the embedded adventure round-trips");
			assertEquals("{\"version\":1,\"size\":16,\"offset\":63,\"night\":false}",
					new String(zip.getInputStream(zip.getEntry("buildplate_metadata.json")).readAllBytes(),
							StandardCharsets.UTF_8));
		}
	}

	@Test
	void writeZipOmitsAdventureJsonWhenThereIsNone(@TempDir Path tempDir) throws IOException {
		prepareRegionDirs(tempDir);
		Path zipPath = tempDir.resolve("plate.buildplate");

		BuildplateExporter.writeZip(tempDir, zipPath, 16, 63, false, null, null, null);

		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			assertNull(zip.getEntry(AdventureJson.ZIP_ENTRY), "no adventure, no entry");
		}
	}

	@Test
	void writeZipEmbedsTheCommunityMetadata(@TempDir Path tempDir) throws IOException {
		prepareRegionDirs(tempDir);
		Path zipPath = tempDir.resolve("plate.buildplate");
		PlateMetadata metadata = new PlateMetadata("The Ruined Shrine",
				"A short atmospheric adventure in an overgrown shrine.",
				List.of("adventure", "exploration"), PlateMetadata.Type.ADVENTURE, 120);

		BuildplateExporter.writeZip(tempDir, zipPath, 32, 10, true, metadata, null, null);

		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			assertEquals("{\"version\":1,\"size\":32,\"offset\":10,\"night\":true,"
					+ "\"name\":\"The Ruined Shrine\","
					+ "\"description\":\"A short atmospheric adventure in an overgrown shrine.\","
					+ "\"tags\":[\"adventure\",\"exploration\"],"
					+ "\"type\":\"adventure\",\"price\":120}",
					new String(zip.getInputStream(zip.getEntry("buildplate_metadata.json")).readAllBytes(),
							StandardCharsets.UTF_8));
			// Round-trip through the import-side parser: every field survives.
			ApaceLibrary.Metadata parsed = ApaceLibrary.readMetadata(zip);
			assertNotNull(parsed, "the v2 metadata still parses for the import");
			assertEquals(metadata, parsed.plate(), "the community metadata round-trips");
		}
	}

	@Test
	void writeZipWritesOnlyTheSetCommunityFields(@TempDir Path tempDir) throws IOException {
		prepareRegionDirs(tempDir);
		Path zipPath = tempDir.resolve("plate.buildplate");

		BuildplateExporter.writeZip(tempDir, zipPath, 16, 63, false,
				new PlateMetadata("Named", null, List.of(), null, null), null, null);
		String json;

		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			json = new String(zip.getInputStream(zip.getEntry("buildplate_metadata.json")).readAllBytes(),
					StandardCharsets.UTF_8);
		}
		assertEquals("{\"version\":1,\"size\":16,\"offset\":63,\"night\":false,\"name\":\"Named\"}", json,
				"unset fields are simply absent, not null");
	}

	@Test
	void writeZipWithEmptyCommunityMetadataStaysTheV1Shape(@TempDir Path tempDir) throws IOException {
		prepareRegionDirs(tempDir);
		Path zipPath = tempDir.resolve("plate.buildplate");

		BuildplateExporter.writeZip(tempDir, zipPath, 16, 63, false, PlateMetadata.EMPTY, null, null);

		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			assertEquals("{\"version\":1,\"size\":16,\"offset\":63,\"night\":false}",
					new String(zip.getInputStream(zip.getEntry("buildplate_metadata.json")).readAllBytes(),
							StandardCharsets.UTF_8),
					"a plate without community metadata exports the plain v1 shape");
		}
	}
}
