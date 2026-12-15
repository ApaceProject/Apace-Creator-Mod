package io.github.apaceproject.creatormod.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.PlateMetadata;
import io.github.apaceproject.creatormod.adventure.AdventureJson;
import io.github.apaceproject.creatormod.adventure.AdventureSpec;
import io.github.apaceproject.creatormod.adventure.RegionNbtRewrite;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.RegionFile;
import org.jetbrains.annotations.Nullable;

/**
 * Writes an Apace buildplate file ({@code <name>.buildplate} — a regular ZIP)
 * from the current singleplayer world.
 *
 * <p>Format contract (must match the Apace server importer):
 * <ul>
 *   <li>The file is a regular ZIP archive named {@code <name>.buildplate}
 *       (see {@link ApaceLibrary#BUILDPLATE_EXTENSION}); its entries are the
 *       same ones {@code .zip} exports carried.</li>
 *   <li>Exactly eight Anvil region files: {@code region/r.-1.-1.mca},
 *       {@code region/r.-1.0.mca}, {@code region/r.0.-1.mca}, {@code region/r.0.0.mca}
 *       and the same four under {@code entities/} — those are the region files
 *       covering chunks -1..0 on both axes, which is where every plate size
 *       (8/16/32) lives. This is the <b>clean playable plate</b>: command
 *       blocks stripped to air, the chest cell forced to its carrier, NoAI
 *       removed — the part the Apace panel imports to play.</li>
 *   <li>The same eight region files again under {@code authoring/region/} and
 *       {@code authoring/entities/}: the plate <b>exactly as built</b> (command
 *       blocks with their NBT untouched, corner marker barrier and the placed
 *       chest included) — the part the creator's own importer prefers, so an
 *       exported plate re-imports in the mod with all authoring intact.
 *       Readers that do not know the authoring part (the Apace panel, older
 *       mod versions) simply drop those unknown entries and read the clean
 *       part, so the two-part layout is fully backward compatible.</li>
 *   <li>A root {@code buildplate_metadata.json}:
 *       {@code {"version":1,"size":<8|16|32>,"offset":<int>,"night":<bool>}}
 *       plus the optional community fields ({@code name}, {@code description},
 *       {@code tags}, {@code type}, {@code price} — see {@link PlateMetadata}),
 *       each written only when set, so an export without any of them is
 *       byte-identical to a plain v1 file.</li>
 *   <li>Optionally a root {@code preview.png} — a 512×512 render of the whole
 *       plate written by {@link BuildplatePreview}. The format allows
 *       additional entries (extra data or future improvements); readers must
 *       ignore or drop unknown entries, so older ZIPs and preview-less exports
 *       stay fully compatible.</li>
 *   <li>Optionally a root {@code adventure.json} (see
 *       {@link AdventureJson#ZIP_ENTRY}) when an adventure is authored on the
 *       plate: the full adventure definition (name, author, rarity, chest,
 *       trigger rules). The authoring command blocks are an
 *       authoring tool only and never travel in the clean part: its region
 *       data is rewritten with every command block inside the plate turned to
 *       air and its block entity dropped (see {@link RegionNbtRewrite}), and
 *       the adventure chest cell is forced to its {@code carrier} block, so
 *       anything importing the file reproduces the playable plate without the
 *       authoring scaffolding (the untouched blocks live on in the
 *       {@code authoring/} part only).</li>
 *   <li>Entity region files are copied with every {@code NoAI} flag removed
 *       (see {@link #stripNoAi}): the mob freeze is runtime-only and never
 *       writes NBT, so this only affects mobs that carry {@code NoAI} from the
 *       author's own tools — exported mobs always enter Minecraft Earth with
 *       clean, normal AI.</li>
 *   <li>The plate is centered on (0,0) and spans {@code -size/2 .. size/2-1}
 *       in x and z; the ground surface sits at Y = offset.</li>
 *   <li>When a {@link CornerBarrierMarker corner barrier marker} is placed on
 *       the plate, that barrier block is excluded from the clean region data:
 *       the block becomes air in the exported chunk NBT, so importing the file
 *       back reproduces the plate without it. Without a marker, barrier blocks
 *       are exported like any other block. (The authoring part carries the
 *       marker either way — it reproduces the plate exactly as built.)</li>
 * </ul>
 *
 * <p>Every export lands in the dedicated exports folder
 * {@code .minecraft/Apace-Creator/Exports/} (created on demand) — the single
 * location defined in {@link ApaceLibrary#getExportsDir()}.
 *
 * <p>Chunk copying happens on plain {@link RegionFile} handles <em>after</em>
 * the caller forced a save+flush on the server thread, so the files on disk are
 * a consistent snapshot. The heavy file work runs on a worker thread; only the
 * preceding {@code server.saveAll(...)} must touch the server thread.
 */
public final class BuildplateExporter {
	/** Chunks per region file side (Anvil: 32x32 chunks per .mca). */
	private static final int REGION_CHUNKS = 32;
	/** Block ids per palette entry to bits, minimum 4 (Anvil block palette rule). */
	private static final int MIN_PALETTE_BITS = 4;
	/** Blocks in one 16x16x16 chunk section. */
	private static final int SECTION_VOLUME = 16 * 16 * 16;
	/** A fresh Anvil region file is an 8 KiB zeroed offset+timestamp header. */
	private static final int EMPTY_REGION_FILE_BYTES = 8192;
	private static final String AIR_ID = "minecraft:air";
	private static final int MAX_FILE_NAME_LENGTH = 60;

	private BuildplateExporter() {
	}

	/**
	 * @param size          plate edge length (8, 16 or 32), from the world's {@link io.github.apaceproject.creatormod.ApaceState}
	 * @param offset        ground surface Y written into the metadata
	 * @param night         whether the buildplate plays at night
	 * @param metadata      the plate's optional community metadata (name,
	 *                      description, tags, type, price — see
	 *                      {@link PlateMetadata}) written into the metadata
	 *                      JSON's optional fields; null exports the plain v1
	 *                      shape. Read from the world state on the server
	 *                      thread before this worker call
	 * @param previewFile   a finished {@code preview.png} to embed at the ZIP
	 *                      root (see {@link BuildplatePreview}); null or an
	 *                      unreadable path simply exports without a preview
	 * @param marker        the {@link CornerBarrierMarker} block position
	 *                      (excluded from the copied region data), or null when
	 *                      no marker is placed
	 * @param adventure     the authored adventure to embed as
	 *                      {@code adventure.json}, or null when the plate has no
	 *                      adventure; when it carries a chest, the chest cell is
	 *                      forced to the chest's carrier block in the region data
	 * @param commandBlocks  authoring command block positions inside the plate
	 *                      (see {@code AdventureAuthoring#findCommandBlocks});
	 *                      they are rewritten to air in the copied region data
	 *                      (with their block entities dropped), so no command
	 *                      block ever travels inside an exported buildplate
	 */
	public static Result export(MinecraftServer server, int size, int offset, boolean night,
			@Nullable PlateMetadata metadata, @Nullable Path previewFile, @Nullable BlockPos marker,
			@Nullable AdventureSpec adventure, List<BlockPos> commandBlocks) throws IOException {
		Path worldRoot = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
		String worldName = sanitizeFileName(worldRoot.getFileName().toString());

		// Every export lands in the dedicated exports folder (created on
		// demand by the accessor) — sibling of the import library folder.
		Path outputDir = ApaceLibrary.getExportsDir();
		Path zipPath = outputDir.resolve(worldName + "_" + size + ApaceLibrary.BUILDPLATE_EXTENSION);

		// Which chunks intersect the plate bounds, grouped by their region file.
		// For all plate sizes this resolves to the chunks (-1..0)x(-1..0), i.e.
		// exactly one relevant chunk per region file.
		Map<Long, List<ChunkPos>> chunksPerRegion = collectChunksPerRegion(size);

		Set<String> supported = SupportedBlocks.get();
		// Sorted for a stable warning list.
		Map<String, Integer> unsupportedBlocks = new TreeMap<>();
		int noAiStripped = 0;

		Path tempDir = Files.createTempDirectory("apace-buildplate");
		// The adventure JSON is plain text, so it can be serialized before the
		// region copying starts (the spec is immutable data).
		String adventureJson = adventure == null ? null : AdventureJson.write(adventure);
		// The clean plate (region/ + entities/): command blocks stripped, chest
		// cell forced to the carrier, NoAI removed — what the Apace panel
		// imports to play the plate.
		// The authoring part (authoring/region/ + authoring/entities/): the
		// plate exactly as built (command blocks with their NBT, corner marker,
		// the placed chest) — what the creator's own importer prefers, so an
		// exported plate re-imports here with all authoring intact.
		try {
			Path regionDir = tempDir.resolve("region");
			Path entitiesDir = tempDir.resolve("entities");
			Path authoringRegionDir = tempDir.resolve("authoring").resolve("region");
			Path authoringEntitiesDir = tempDir.resolve("authoring").resolve("entities");
			for (Map.Entry<Long, List<ChunkPos>> entry : chunksPerRegion.entrySet()) {
				long regionKey = entry.getKey();
				int regionX = (int) (regionKey >> 32);
				int regionZ = (int) (regionKey & 0xFFFFFFFFL);
				copyRegion(worldRoot.resolve("region"), regionDir, regionX, regionZ, entry.getValue(), true,
						unsupportedBlocks, supported, marker, false, adventure, commandBlocks);
				noAiStripped += copyRegion(worldRoot.resolve("entities"), entitiesDir, regionX, regionZ, entry.getValue(),
						false, unsupportedBlocks, supported, null, true, null, List.of());
				copyRegion(worldRoot.resolve("region"), authoringRegionDir, regionX, regionZ, entry.getValue(),
						false, unsupportedBlocks, supported, null, false, null, List.of());
				copyRegion(worldRoot.resolve("entities"), authoringEntitiesDir, regionX, regionZ, entry.getValue(),
						false, unsupportedBlocks, supported, null, false, null, List.of());
			}
			writeZip(tempDir, zipPath, size, offset, night, metadata, previewFile, adventureJson);
		} finally {
			deleteRecursively(tempDir);
		}

		if (adventure != null) {
			ApaceCreatorModClient.LOGGER.info("Embedded adventure '{}' ({}, {} rule(s)) as {}; stripped {} command block(s) from the region data",
					adventure.name(), adventure.rarity().id(), adventure.rules().size(),
					AdventureJson.ZIP_ENTRY, commandBlocks.size());
		} else if (!commandBlocks.isEmpty()) {
			ApaceCreatorModClient.LOGGER.info("Stripped {} command block(s) from the exported region data (no adventure authored)",
					commandBlocks.size());
		}
		if (noAiStripped > 0) {
			ApaceCreatorModClient.LOGGER.info(
					"Removed NoAI from {} exported mob(s) — exported mobs always keep clean AI for Minecraft Earth",
					noAiStripped);
		}
		if (metadata != null && !metadata.isPublishable()) {
			ApaceCreatorModClient.LOGGER.info(
					"Exported without full community metadata — missing: {} (local use stays fine)",
					String.join(", ", metadata.missingPublicationFields()));
		}
		ApaceCreatorModClient.LOGGER.info("Exported buildplate {} (size {}, offset {}, night {})",
				zipPath, size, offset, night);
		return new Result(zipPath, unsupportedBlocks, noAiStripped,
				adventure == null ? null : adventure.name(), commandBlocks.size());
	}

	/** @param adventureName the embedded adventure's name, or null when the plate carries no adventure */
	public record Result(Path zipFile, Map<String, Integer> unsupportedBlocks, int noAiStripped,
			@Nullable String adventureName, int commandBlocksStripped) {
	}

	/**
	 * Groups the chunks whose block column range intersects the plate bounds
	 * {@code [-size/2, size/2-1]} by the region file holding them
	 * ({@code region = chunk >> 5}).
	 */
	private static Map<Long, List<ChunkPos>> collectChunksPerRegion(int size) {
		int minChunkX = (-size / 2) >> 4;
		int maxChunkX = (size / 2 - 1) >> 4;
		int minChunkZ = (-size / 2) >> 4;
		int maxChunkZ = (size / 2 - 1) >> 4;
		Map<Long, List<ChunkPos>> chunksPerRegion = new LinkedHashMap<>();
		for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
			for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
				// Key by packed long: region coordinates.
				long regionKey = packRegion(chunkX >> 5, chunkZ >> 5);
				chunksPerRegion.computeIfAbsent(regionKey, key -> new ArrayList<>()).add(new ChunkPos(chunkX, chunkZ));
			}
		}
		return chunksPerRegion;
	}

	private static long packRegion(int regionX, int regionZ) {
		return ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
	}

	/**
	 * Copies the given chunks from one source region file into a fresh
	 * destination region file under {@code destDir}. Chunks missing in the
	 * source are simply left out. If the whole source file is missing (fresh
	 * worlds may not have generated an {@code entities} file yet), a valid
	 * empty region file (8 KiB zeroed header) is written instead so the ZIP
	 * always contains all eight entries.
	 *
	 * @param excludedBlock a block position to rewrite to air in the copied
	 *                       chunk NBT (the corner barrier marker), or null
	 * @param stripNoAi     whether to remove {@code NoAI} from the copied
	 *                       entity NBT (true for the entity region files); see
	 *                       {@link #stripNoAi}
	 * @param adventure     the authored adventure whose chest cell is forced to
	 *                       the carrier block in the copied chunk NBT, or null;
	 *                       block regions only (never the entity regions)
	 * @param commandBlocks  authoring command block positions to rewrite to air
	 *                       (with their block entities dropped); block regions
	 *                       only
	 * @return the number of stripped {@code NoAI} flags (0 unless
	 *         {@code stripNoAi})
	 */
	// Package-private so the adventure rewrite (command blocks to air, chest cell
	// to its carrier) can be tested against real region files without a server.
	static int copyRegion(Path sourceDir, Path destDir, int regionX, int regionZ, List<ChunkPos> chunks,
			boolean scanBlocks, Map<String, Integer> unsupportedBlocks, Set<String> supportedBlocks,
			@Nullable BlockPos excludedBlock, boolean stripNoAi, @Nullable AdventureSpec adventure,
			List<BlockPos> commandBlocks) throws IOException {
		Files.createDirectories(destDir);
		String fileName = "r." + regionX + "." + regionZ + ".mca";
		Path sourceFile = sourceDir.resolve(fileName);
		Path destFile = destDir.resolve(fileName);
		int stripped = 0;

		if (!Files.exists(sourceFile)) {
			Files.write(destFile, new byte[EMPTY_REGION_FILE_BYTES]);
			return 0;
		}

		try (RegionFile source = new RegionFile(sourceFile, sourceDir, false);
				RegionFile dest = new RegionFile(destFile, destDir, false)) {
			for (ChunkPos chunk : chunks) {
				// Returns null when the chunk has no data in this region file.
				try (DataInputStream in = source.getChunkInputStream(chunk)) {
					if (in == null) {
						continue;
					}
					// The stream yields plain (already decompressed) chunk NBT.
				NbtCompound chunkNbt = NbtIo.readCompound(in);
				if (excludedBlock != null && chunk.x == excludedBlock.getX() >> 4
						&& chunk.z == excludedBlock.getZ() >> 4) {
					excludeBlockFromChunk(chunkNbt, excludedBlock);
				}
				if (adventure != null || !commandBlocks.isEmpty()) {
					rewriteAdventure(chunkNbt, chunk, adventure, commandBlocks);
				}
				if (stripNoAi) {
					stripped += stripNoAi(chunkNbt);
				}
					if (scanBlocks) {
						scanChunkForUnsupportedBlocks(chunkNbt, unsupportedBlocks, supportedBlocks);
					}
					try (DataOutputStream out = dest.getChunkOutputStream(chunk)) {
						NbtIo.writeCompound(chunkNbt, out);
					}
				}
			}
		}
		return stripped;
	}

	/**
	 * Rewrites the copied chunk NBT for an authored adventure (see
	 * {@link RegionNbtRewrite}): every authoring command block inside this
	 * chunk becomes air with its block entity dropped, and the adventure chest
	 * cell becomes the chest's carrier block — so the exported region data
	 * carries the playable plate without any authoring scaffolding. Pure NBT
	 * work on the copied compound; the source world on disk is never touched.
	 */
	private static void rewriteAdventure(NbtCompound chunkNbt, ChunkPos chunk, @Nullable AdventureSpec adventure,
			List<BlockPos> commandBlocks) {
		List<BlockPos> inChunk = new ArrayList<>();
		Set<BlockPos> inChunkEntities = new HashSet<>();
		for (BlockPos pos : commandBlocks) {
			if (pos.getX() >> 4 == chunk.x && pos.getZ() >> 4 == chunk.z) {
				inChunk.add(pos);
				inChunkEntities.add(pos);
			}
		}
		if (!inChunk.isEmpty()) {
			RegionNbtRewrite.setAir(chunkNbt, inChunk);
			RegionNbtRewrite.removeBlockEntities(chunkNbt, inChunkEntities);
		}
		if (adventure != null && adventure.chest() != null) {
			BlockPos chestPos = new BlockPos(adventure.chest().pos().x(), adventure.chest().pos().y(),
					adventure.chest().pos().z());
			if (chestPos.getX() >> 4 == chunk.x && chestPos.getZ() >> 4 == chunk.z) {
				RegionNbtRewrite.setBlock(chunkNbt, chestPos, adventure.chest().carrier());
				// A command block never sits on the chest cell, but if the author
				// did place one there the chest carrier wins: drop its entity too.
				RegionNbtRewrite.removeBlockEntities(chunkNbt, Set.of(chestPos));
			}
		}
	}

	/**
	 * Removes every {@code NoAI} flag from one copied <em>entity</em> chunk's
	 * NBT ({@code Entities} list). The mod's mob freeze is runtime-only and
	 * never writes NBT, so this only matches mobs that carry {@code NoAI} from
	 * the author's own tools (e.g. {@code /summon} with NBT): the buildplate
	 * contract is that mobs enter Minecraft Earth with clean, normal AI.
	 *
	 * @return the number of entities the flag was removed from
	 */
	static int stripNoAi(NbtCompound chunkNbt) {
		NbtList entities = chunkNbt.getList("Entities", NbtElement.COMPOUND_TYPE);
		int stripped = 0;
		for (int i = 0; i < entities.size(); i++) {
			NbtCompound entity = entities.getCompound(i);
			if (entity.contains("NoAI", NbtElement.BYTE_TYPE)) {
				entity.remove("NoAI");
				stripped++;
			}
		}
		return stripped;
	}

	/**
	 * Rewrites one block (the corner barrier marker) to air in the copied chunk
	 * NBT, so the exported region data — and anything importing it back —
	 * reproduces the plate without that block. Pure NBT work: the source world
	 * on disk is never touched (the caller just flushed it with
	 * {@code saveAll}), and the marker scan ran against that same snapshot, so
	 * the block is expected to be here; a mismatch is only warned about and
	 * leaves the chunk unchanged (worst case: the marker travels with the
	 * export like an ordinary block).
	 */
	private static void excludeBlockFromChunk(NbtCompound chunkNbt, BlockPos block) {
		int sectionY = block.getY() >> 4;
		NbtList sections = chunkNbt.getList("sections", NbtElement.COMPOUND_TYPE);
		for (int sectionIndex = 0; sectionIndex < sections.size(); sectionIndex++) {
			NbtCompound section = sections.getCompound(sectionIndex);
			if (section.getByte("Y") != sectionY || !section.contains("block_states")) {
				continue; // Sections holding no blocks cannot hold the marker.
			}
			NbtCompound blockStates = section.getCompound("block_states");
			if (replaceBlockWithAir(blockStates, block)) {
				ApaceCreatorModClient.LOGGER.info(
						"Excluded the corner barrier marker at {} from the exported region data",
						block.toShortString());
			} else {
				ApaceCreatorModClient.LOGGER.warn(
						"Could not exclude the corner barrier marker at {} from the exported chunk NBT; it is exported as an ordinary block",
						block.toShortString());
			}
			return; // The block lives in exactly one section.
		}
		ApaceCreatorModClient.LOGGER.warn(
				"No chunk section found for the corner barrier marker at {}; it is exported as an ordinary block",
				block.toShortString());
	}

	/**
	 * Re-decodes a section's packed palette data, swaps the marker position's
	 * palette entry to air and re-encodes it. The palette keeps its entries
	 * (an entry that becomes unused is legal Anvil — the vanilla reader treats
	 * the palette as a plain lookup table); air is appended to the palette when
	 * absent, and the bit width then grows if needed, which is why the whole
	 * data array is re-packed instead of patched in place.
	 *
	 * @return whether the block was replaced; false on any structural surprise
	 */
	private static boolean replaceBlockWithAir(NbtCompound blockStates, BlockPos block) {
		NbtList palette = blockStates.getList("palette", NbtElement.COMPOUND_TYPE);
		int paletteSize = palette.size();
		if (paletteSize == 0) {
			return false;
		}

		int barrierIndex = -1;
		int airIndex = -1;
		for (int i = 0; i < paletteSize; i++) {
			// Palette "Name" is the plain block id; state properties live in "Properties".
			String id = stripStateSuffix(palette.getCompound(i).getString("Name"));
			if (CornerBarrierMarker.BARRIER_ID.equals(id)) {
				barrierIndex = i;
			} else if (AIR_ID.equals(id)) {
				airIndex = i;
			}
		}
		if (barrierIndex < 0) {
			return false; // Marker not on disk in this chunk — snapshot mismatch.
		}

		// Anvil section voxel index: x fastest, then z, then y.
		int targetIndex = (block.getY() & 15) << 8 | (block.getZ() & 15) << 4 | (block.getX() & 15);

		// A section whose palette has a single entry stores no data array; every
		// one of its blocks is palette entry 0. A 4096-block all-barrier section
		// contradicts the marker precondition (exactly one barrier), so this is
		// malformed for our purposes — leave it alone.
		if (paletteSize == 1 || !blockStates.contains("data", NbtElement.LONG_ARRAY_TYPE)) {
			return false;
		}

		long[] data = blockStates.getLongArray("data");
		int bits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
		int valuesPerLong = 64 / bits;
		if (targetIndex / valuesPerLong >= data.length) {
			return false; // Defensive: truncated data array.
		}
		long mask = (1L << bits) - 1;
		int[] entries = new int[SECTION_VOLUME];
		for (int i = 0; i < SECTION_VOLUME; i++) {
			int longIndex = i / valuesPerLong;
			entries[i] = longIndex < data.length
					? (int) ((data[longIndex] >>> ((i % valuesPerLong) * bits)) & mask)
					: 0;
		}
		if (entries[targetIndex] != barrierIndex) {
			return false; // Not the barrier here — snapshot mismatch.
		}

		// Ensure an air palette entry exists (appending may grow the bit width).
		if (airIndex < 0) {
			NbtCompound air = new NbtCompound();
			air.putString("Name", AIR_ID);
			palette.add(air);
			airIndex = paletteSize;
			paletteSize++;
		}
		entries[targetIndex] = airIndex;

		int newBits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
		int newValuesPerLong = 64 / newBits;
		long newMask = (1L << newBits) - 1;
		long[] packed = new long[(SECTION_VOLUME + newValuesPerLong - 1) / newValuesPerLong];
		for (int i = 0; i < SECTION_VOLUME; i++) {
			packed[i / newValuesPerLong] |= ((long) entries[i] & newMask) << ((i % newValuesPerLong) * newBits);
		}
		blockStates.putLongArray("data", packed);
		return true;
	}

	/**
	 * Collects Minecraft Earth-unsupported block ids (with occurrence counts)
	 * from a chunk's section palettes. Only palette ids are compared with the
	 * supported set; the packed {@code data} long array is decoded with the
	 * standard Anvil bit layout to get real per-block counts.
	 */
	private static void scanChunkForUnsupportedBlocks(NbtCompound chunkNbt, Map<String, Integer> unsupportedBlocks,
			Set<String> supportedBlocks) {
		NbtList sections = chunkNbt.getList("sections", NbtElement.COMPOUND_TYPE);
		for (int sectionIndex = 0; sectionIndex < sections.size(); sectionIndex++) {
			NbtCompound section = sections.getCompound(sectionIndex);
			if (!section.contains("block_states")) {
				continue; // Fully empty (air) section.
			}
			NbtCompound blockStates = section.getCompound("block_states");
			NbtList palette = blockStates.getList("palette", NbtElement.COMPOUND_TYPE);
			int paletteSize = palette.size();
			if (paletteSize == 0) {
				continue;
			}

			String[] ids = new String[paletteSize];
			boolean hasUnsupported = false;
			for (int i = 0; i < paletteSize; i++) {
				// Palette "Name" is the plain block id; state properties live in "Properties".
				ids[i] = stripStateSuffix(palette.getCompound(i).getString("Name"));
				if (!AIR_ID.equals(ids[i]) && !supportedBlocks.contains(ids[i])) {
					hasUnsupported = true;
				}
			}
			if (!hasUnsupported) {
				continue;
			}

			// A section whose palette has a single entry stores no data array;
			// every one of its blocks is palette entry 0.
			if (paletteSize == 1 || !blockStates.contains("data")) {
				countUnsupported(unsupportedBlocks, supportedBlocks, ids[0], SECTION_VOLUME);
				continue;
			}

			long[] data = blockStates.getLongArray("data");
			int bits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
			int valuesPerLong = 64 / bits;
			long mask = (1L << bits) - 1;
			for (int i = 0; i < SECTION_VOLUME; i++) {
				int longIndex = i / valuesPerLong;
				if (longIndex >= data.length) {
					break; // Defensive: truncated data array.
				}
				int paletteId = (int) ((data[longIndex] >>> ((i % valuesPerLong) * bits)) & mask);
				if (paletteId >= paletteSize) {
					continue; // Defensive: out-of-range index.
				}
				countUnsupported(unsupportedBlocks, supportedBlocks, ids[paletteId], 1);
			}
		}
	}

	private static void countUnsupported(Map<String, Integer> unsupportedBlocks, Set<String> supportedBlocks,
			String id, int count) {
		if (!AIR_ID.equals(id) && !supportedBlocks.contains(id)) {
			unsupportedBlocks.merge(id, count, Integer::sum);
		}
	}

	/** Palette names are plain ids, but strip a "[...]" state suffix just in case. */
	private static String stripStateSuffix(String id) {
		int bracket = id.indexOf('[');
		return bracket < 0 ? id : id.substring(0, bracket);
	}

	/**
	 * Packs the prepared region files — both parts: the clean playable plate
	 * ({@code region/}, {@code entities/}) and the authoring copy
	 * ({@code authoring/region/}, {@code authoring/entities/}) — plus the
	 * metadata JSON (v1 core and the optional community fields), the optional
	 * adventure JSON and the optional preview into the final ZIP.
	 */
	// Package-private so the metadata embedding can be tested against real ZIPs.
	static void writeZip(Path tempDir, Path zipPath, int size, int offset, boolean night,
			@Nullable PlateMetadata metadata, @Nullable Path previewFile, @Nullable String adventureJson)
			throws IOException {
		Path regionDir = tempDir.resolve("region");
		Path entitiesDir = tempDir.resolve("entities");
		Path authoringRegionDir = tempDir.resolve("authoring").resolve("region");
		Path authoringEntitiesDir = tempDir.resolve("authoring").resolve("entities");
		try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath), StandardCharsets.UTF_8)) {
			int[] regions = {-1, 0};
			for (int regionX : regions) {
				for (int regionZ : regions) {
					String fileName = "r." + regionX + "." + regionZ + ".mca";
					putFile(zip, regionDir.resolve(fileName), "region/" + fileName);
					putFile(zip, entitiesDir.resolve(fileName), "entities/" + fileName);
					putFile(zip, authoringRegionDir.resolve(fileName), "authoring/region/" + fileName);
					putFile(zip, authoringEntitiesDir.resolve(fileName), "authoring/entities/" + fileName);
				}
			}
			zip.putNextEntry(new ZipEntry("buildplate_metadata.json"));
			zip.write(metadataJson(size, offset, night, metadata).getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
			if (adventureJson != null) {
				zip.putNextEntry(new ZipEntry(AdventureJson.ZIP_ENTRY));
				zip.write(adventureJson.getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
			if (previewFile != null && Files.isRegularFile(previewFile) && Files.size(previewFile) > 0) {
				zip.putNextEntry(new ZipEntry(BuildplatePreview.ZIP_ENTRY));
				try (InputStream in = Files.newInputStream(previewFile)) {
					in.transferTo(zip);
				}
				zip.closeEntry();
			}
		}
	}

	private static void putFile(ZipOutputStream zip, Path file, String entryName) throws IOException {
		if (!Files.exists(file)) {
			throw new IllegalStateException("Expected prepared region file is missing: " + file);
		}
		zip.putNextEntry(new ZipEntry(entryName));
		try (InputStream in = Files.newInputStream(file)) {
			in.transferTo(zip);
		}
		zip.closeEntry();
	}

	/**
	 * Compact, key order as consumed by the Apace server: version, size,
	 * offset, night — then the optional community fields (name, description,
	 * tags, type, price, recommendedItems), each written only when set, so an
	 * export without any of them stays a byte-identical v1 file. The version
	 * stays {@code 1}: the community fields extend the same v1 object, and
	 * unknown or missing JSON properties never break importers (the panel's
	 * v1 parser ignores them).
	 */
	static String metadataJson(int size, int offset, boolean night, @Nullable PlateMetadata metadata) {
		JsonObject root = new JsonObject();
		root.addProperty("version", 1);
		root.addProperty("size", size);
		root.addProperty("offset", offset);
		root.addProperty("night", night);
		if (metadata != null) {
			if (metadata.name() != null) {
				root.addProperty("name", metadata.name());
			}
			if (metadata.description() != null) {
				root.addProperty("description", metadata.description());
			}
			if (!metadata.tags().isEmpty()) {
				JsonArray tags = new JsonArray();
				metadata.tags().forEach(tags::add);
				root.add("tags", tags);
			}
			if (metadata.type() != null) {
				root.addProperty("type", metadata.type().id());
			}
			if (metadata.price() != null) {
				root.addProperty("price", metadata.price());
			}
			if (!metadata.recommendedItems().isEmpty()) {
				JsonArray recommended = new JsonArray();
				for (PlateMetadata.RecommendedItem item : metadata.recommendedItems()) {
					JsonObject entry = new JsonObject();
					entry.addProperty("id", item.id());
					entry.addProperty("count", item.count());
					recommended.add(entry);
				}
				root.add("recommendedItems", recommended);
			}
		}
		return root.toString();
	}

	public static String targetFileName(String worldName, int size) {
		return sanitizeFileName(worldName) + "_" + size + ApaceLibrary.BUILDPLATE_EXTENSION;
	}

	private static String sanitizeFileName(String name) {
		String sanitized = name.replaceAll("[^A-Za-z0-9-_]", "_");
		if (sanitized.length() > MAX_FILE_NAME_LENGTH) {
			sanitized = sanitized.substring(0, MAX_FILE_NAME_LENGTH);
		}
		return sanitized;
	}

	private static void deleteRecursively(Path dir) {
		try {
			Files.walk(dir)
					.sorted(Comparator.reverseOrder())
					.forEach(path -> {
						try {
							Files.delete(path);
						} catch (IOException e) {
							ApaceCreatorModClient.LOGGER.warn("Could not delete temp file {}", path, e);
						}
					});
		} catch (IOException e) {
			ApaceCreatorModClient.LOGGER.warn("Could not clean up temp dir {}", dir, e);
		}
	}
}
