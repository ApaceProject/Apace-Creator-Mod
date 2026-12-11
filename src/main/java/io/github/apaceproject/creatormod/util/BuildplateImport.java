package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.PlateMetadataState;
import io.github.apaceproject.creatormod.adventure.AdventureJson;
import io.github.apaceproject.creatormod.adventure.AdventureSpec;
import io.github.apaceproject.creatormod.adventure.AdventureState;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.fluid.FluidState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.storage.RegionFile;
import org.jetbrains.annotations.Nullable;

/**
 * Injects an Apace buildplate ZIP (the same format the export flow writes and
 * the Apace server consumes) into a freshly created, still empty Buildplate
 * world.
 *
 * <p>The four region files of the ZIP are read with plain {@link RegionFile}
 * handles and their chunk NBTs are decoded by hand: block states via palette +
 * bit-storage decode, block entities via {@link BlockEntity#createFromNbt} and
 * entities via {@link EntityType#loadEntityWithPassengers} — all applied into
 * the live server world, only inside the plate bounds. Must run on the server
 * thread (typically the integrated server's first tick).
 *
 * <p>The apply order mirrors vanilla structure placement
 * ({@code StructureTemplate#place}): all blocks are written first with updates
 * suppressed, then the block entities, then one deferred update pass re-derives
 * connection properties (fences, stairs, trapdoors), re-validates the
 * surroundings (supported plants, redstone) and schedules fluid ticks so water
 * re-settles — entities go last. Writing everything in one pass with neighbor
 * reactions would pop plants before their support exists and break fence
 * connections; skipping the update pass would freeze flowing water and leave
 * stale block connections.
 *
 * <p>Note: the chunk NBT is copied as-is, so the ZIP should have been produced
 * by the same Minecraft version (1.20.4). Older ZIPs may contain state or
 * entity formats the current version cannot decode; unknown palette entries
 * become air.
 *
 * <p>An optional root {@code adventure.json} entry (see {@link AdventureJson})
 * is read and stored in the new world's {@link AdventureState} — its rules are
 * the fallback when playtesting an imported plate with
 * {@code /adventure start}, and a re-export embeds it again.
 *
 * <p>The metadata's optional community fields (name, description, tags, type,
 * price) are stored in the new world's {@link PlateMetadataState} the same
 * way, so a re-export carries them again; plain v1 files without them import
 * exactly as before.
 *
 * <p>Region entries come in two halves: the clean playable plate
 * ({@code region/}, {@code entities/}) and the authoring copy the mod's own
 * exports carry ({@code authoring/region/}, {@code authoring/entities/} — the
 * plate as built, command blocks and placed chest intact). The import
 * <b>prefers the authoring part</b> when it exists, so an exported plate
 * re-imports with all authoring intact; older files without it fall back to
 * the clean part unchanged.
 */
public final class BuildplateImport {
	/** Blocks in one 16x16x16 chunk section. */
	private static final int SECTION_VOLUME = 16 * 16 * 16;
	/** Block ids per palette entry to bits, minimum 4 (Anvil block palette rule). */
	private static final int MIN_PALETTE_BITS = 4;
	private static final List<String> REGION_FILE_NAMES =
			List.of("r.-1.-1.mca", "r.-1.0.mca", "r.0.-1.mca", "r.0.0.mca");

	private BuildplateImport() {
	}

	/**
	 * Phase 1 placement flags: force the block into the chunk with no neighbor
	 * reactions and no client re-render, so nothing pops mid-import (mirrors the
	 * vanilla structure placement's {@code flags} write in
	 * {@code StructureTemplate#place}, which also carries neither
	 * {@link Block#NOTIFY_NEIGHBORS} nor {@link Block#NOTIFY_LISTENERS}).
	 */
	private static final int PLACE_FLAGS = Block.FORCE_STATE;
	/**
	 * Phase 2 re-set flags — vanilla's deferred update shape from
	 * {@code StructureTemplate#place}: {@code flags & ~Block.NOTIFY_NEIGHBORS
	 * | Block.FORCE_STATE} over a {@code flags} int that carries
	 * {@link Block#NOTIFY_LISTENERS}. Neighbor updates are delivered explicitly
	 * via {@code world.updateNeighbors} instead.
	 */
	private static final int UPDATE_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

	public record Result(String plateName, int size, int offset, boolean night,
			int blocksSet, int blockEntities, int entities, @Nullable AdventureSpec adventure) {
	}

	/**
	 * Reads the optional {@code adventure.json} entry of the buildplate ZIP
	 * (raw UTF-8 text); null when the plate carries no adventure. The parsed
	 * and stored document lives in {@link AdventureState} — see
	 * {@link #inject}.
	 */
	static @Nullable String readAdventureJson(ZipFile zip) throws IOException {
		ZipEntry entry = zip.getEntry(AdventureJson.ZIP_ENTRY);
		if (entry == null) {
			return null;
		}
		try (var in = zip.getInputStream(entry)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	public static Result inject(MinecraftServer server, ServerWorld world, Path zipPath,
			String plateName) throws IOException {
		long startedAt = System.currentTimeMillis();
		ApaceLibrary.Metadata metadata;
		@Nullable String adventureJson;
		Path tempDir = Files.createTempDirectory("apace-buildplate-import");
		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			ApaceLibrary.Metadata parsed = ApaceLibrary.readMetadata(zip);
			if (parsed == null) {
				throw new IOException("Buildplate ZIP has no valid " + ApaceLibrary.METADATA_FILE);
			}
			metadata = parsed;
			adventureJson = readAdventureJson(zip);
			// Copy the region files out of the ZIP so they can be opened as
			// ordinary RegionFiles; a buildplate ZIP is at most a few megabytes.
			extractRegionEntries(zip, "region", tempDir.resolve("region"));
			extractRegionEntries(zip, "entities", tempDir.resolve("entities"));
		}

		int size = metadata.size();
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		int blocksSet = 0;
		int blockEntities = 0;
		int entities = 0;

		try {
			// Every plate size (8/16/32) lives entirely in the chunks -1..0 on both axes.
			List<BlockPos> changedPositions = new ArrayList<>();

			// Phase 1: write ALL blocks with updates suppressed so nothing pops
			// or disconnects while its neighbors are not placed yet.
			for (int chunkX = -1; chunkX <= 0; chunkX++) {
				for (int chunkZ = -1; chunkZ <= 0; chunkZ++) {
					blocksSet += applyChunkBlocks(world, tempDir.resolve("region"),
							new ChunkPos(chunkX, chunkZ), plateMin, plateMax, changedPositions);
				}
			}

			// Phase 2a: block entities, after every block is in place (vanilla
			// structure placement also reads the NBT after the block write).
			for (int chunkX = -1; chunkX <= 0; chunkX++) {
				for (int chunkZ = -1; chunkZ <= 0; chunkZ++) {
					blockEntities += applyChunkBlockEntities(world, tempDir.resolve("region"),
							new ChunkPos(chunkX, chunkZ), plateMin, plateMax);
				}
			}

			// Phase 2b: one deferred update pass over every changed position.
			settleWorldUpdates(world, changedPositions);

			// Entities last.
			for (int chunkX = -1; chunkX <= 0; chunkX++) {
				for (int chunkZ = -1; chunkZ <= 0; chunkZ++) {
					entities += spawnChunkEntities(world, tempDir.resolve("entities"),
							new ChunkPos(chunkX, chunkZ), plateMin, plateMax);
				}
			}
		} finally {
			deleteRecursively(tempDir);
		}

		// The adventure document is stored per world so the imported plate can be
		// re-playtested (/adventure start) and re-exported; a broken one never
		// fails the plate import — the terrain above already went in.
		@Nullable AdventureSpec adventure = null;
		if (adventureJson != null) {
			try {
				adventure = AdventureJson.parse(adventureJson);
				AdventureState.get(world).setImportedAdventure(adventureJson, adventure);
			} catch (IllegalArgumentException e) {
				ApaceCreatorModClient.LOGGER.warn(
						"Buildplate ZIP has an invalid {} — imported the plate without the adventure: {}",
						AdventureJson.ZIP_ENTRY, e.getMessage());
				adventure = null;
			}
		}

		// The file's optional community metadata (name, description, tags, type,
		// price) is stored the same way — a re-export carries it again. A file
		// without any of it (plain v1) stores nothing; the fields were already
		// tolerated by the lenient metadata parse above.
		if (!metadata.plate().isEmpty()) {
			PlateMetadataState.get(world).setImported(metadata.plate());
			ApaceCreatorModClient.LOGGER.info("Stored the imported plate's community metadata ({} tag(s))",
					metadata.plate().tags().size());
		}

		long millis = System.currentTimeMillis() - startedAt;
		ApaceCreatorModClient.LOGGER.info(
				"Imported buildplate '{}' (size {}, offset {}): {} blocks, {} block entities, {} entities{}, {} ms",
				plateName, size, metadata.offset(), blocksSet, blockEntities, entities,
				adventure == null ? "" : " (adventure '" + adventure.name() + "')", millis);
		return new Result(plateName, size, metadata.offset(), metadata.night(), blocksSet, blockEntities,
				entities, adventure);
	}

	/**
	 * Copies one region folder's four region files out of the ZIP, preferring
	 * the {@code authoring/} copy of each file when the ZIP carries one (the
	 * plate as built) and falling back to the clean root-level entry otherwise
	 * (older exports without an authoring part).
	 */
	// Package-private so the authoring preference is unit-testable.
	static void extractRegionEntries(ZipFile zip, String sourceDirName, Path destDir) throws IOException {
		Files.createDirectories(destDir);
		for (String fileName : REGION_FILE_NAMES) {
			ZipEntry entry = preferredRegionEntry(zip, sourceDirName, fileName);
			if (entry == null) {
				throw new IOException("Buildplate ZIP is missing " + sourceDirName + "/" + fileName);
			}
			try (var in = zip.getInputStream(entry)) {
				Files.copy(in, destDir.resolve(fileName));
			}
		}
	}

	/**
	 * The entry to import for one region file: {@code authoring/<dir>/<file>}
	 * when present, else the clean {@code <dir>/<file>}, else null.
	 */
	static @Nullable ZipEntry preferredRegionEntry(ZipFile zip, String sourceDirName, String fileName) {
		ZipEntry authoring = zip.getEntry("authoring/" + sourceDirName + "/" + fileName);
		return authoring != null ? authoring : zip.getEntry(sourceDirName + "/" + fileName);
	}

	/**
	 * Phase 2 of the import: a single deferred update pass over every changed
	 * position, mirroring the {@code !shouldUpdateNeighbors()} branch of
	 * {@code StructureTemplate#place}:
	 * <ul>
	 * <li>{@link Block#postProcessState} re-runs the block's own
	 * {@code getStateForNeighborUpdate} against its (now fully placed) 6
	 * neighbors, so fences, stairs, trapdoors and other connection-property
	 * blocks adopt their correct states;</li>
	 * <li>{@code world.updateNeighbors(pos, block)} re-validates the
	 * surrounding blocks — supported plants are confirmed by their already
	 * placed support instead of popping, redstone resolves against the finished
	 * layout;</li>
	 * <li>{@code world.updateComparators} refreshes comparator outputs around
	 * the freshly placed containers;</li>
	 * <li>fluids get a vanilla-rate tick scheduled
	 * ({@code world.scheduleFluidTick(pos, fluid, fluid.getTickRate(world))},
	 * the delay {@code FlowableFluid} itself uses) so water levels re-settle.</li>
	 * </ul>
	 */
	private static void settleWorldUpdates(ServerWorld world, List<BlockPos> changedPositions) {
		for (BlockPos pos : changedPositions) {
			BlockState placed = world.getBlockState(pos);
			BlockState processed = Block.postProcessState(placed, world, pos);
			if (processed != placed) {
				world.setBlockState(pos, processed, UPDATE_FLAGS);
			}
			world.updateNeighbors(pos, processed.getBlock());
			world.updateComparators(pos, processed.getBlock());
			FluidState fluid = processed.getFluidState();
			if (!fluid.isEmpty()) {
				// Vanilla rate: FlowableFluid schedules with getTickRate(world) (5 ticks for water).
				world.scheduleFluidTick(pos, fluid.getFluid(), fluid.getFluid().getTickRate(world));
			}
		}
	}

	/** Reads one chunk's block states from the ZIP and writes them into the live world. */
	private static int applyChunkBlocks(ServerWorld world, Path regionDir, ChunkPos chunkPos,
			int plateMin, int plateMax, List<BlockPos> changedPositions) throws IOException {
		NbtCompound chunkNbt = readChunkNbt(regionDir, chunkPos);
		if (chunkNbt == null) {
			return 0;
		}
		int bottomY = world.getBottomY();
		int topY = world.getTopY();
		int changed = 0;

		NbtList sections = chunkNbt.getList("sections", NbtElement.COMPOUND_TYPE);
		for (int sectionIndex = 0; sectionIndex < sections.size(); sectionIndex++) {
			NbtCompound section = sections.getCompound(sectionIndex);
			if (!section.contains("block_states", NbtElement.COMPOUND_TYPE)) {
				continue; // Fully empty (air) section.
			}
			NbtCompound blockStates = section.getCompound("block_states");
			NbtList palette = blockStates.getList("palette", NbtElement.COMPOUND_TYPE);
			int paletteSize = palette.size();
			if (paletteSize == 0) {
				continue;
			}
			BlockState[] states = new BlockState[paletteSize];
			for (int i = 0; i < paletteSize; i++) {
				states[i] = stateFromPaletteEntry(palette.getCompound(i));
			}

			int sectionBaseY = section.getByte("Y") << 4;
			int startY = Math.max(sectionBaseY, bottomY);
			int endY = Math.min(sectionBaseY + 16, topY);
			if (startY >= endY) {
				continue;
			}

			// A section whose palette has a single entry stores no data array;
			// every one of its blocks is palette entry 0.
			long[] data = paletteSize == 1 ? null : blockStates.contains("data", NbtElement.LONG_ARRAY_TYPE)
					? blockStates.getLongArray("data")
					: null;
			if (paletteSize > 1 && data == null) {
				continue; // Defensive: malformed section, skip instead of guessing.
			}

			for (int y = startY; y < endY; y++) {
				int sectionY = y - sectionBaseY;
				for (int z = 0; z < 16; z++) {
					int worldZ = chunkPos.z * 16 + z;
					if (worldZ < plateMin || worldZ > plateMax) {
						continue; // Only inside the plate bounds.
					}
					for (int x = 0; x < 16; x++) {
						int worldX = chunkPos.x * 16 + x;
						if (worldX < plateMin || worldX > plateMax) {
							continue;
						}
						// Anvil section voxel index: x fastest, then z, then y.
						int index = sectionY * 256 + z * 16 + x;
						BlockState target = data == null ? states[0] : states[paletteIndex(data, index, paletteSize)];
						if (target == null) {
							continue;
						}
						BlockPos pos = new BlockPos(worldX, y, worldZ);
						if (world.getBlockState(pos) != target) {
							// Phase 1 write: no neighbor reactions, no re-render.
							world.setBlockState(pos, target, PLACE_FLAGS);
							changedPositions.add(pos.toImmutable());
							changed++;
						}
					}
				}
			}
		}
		return changed;
	}

	/** Re-attaches one chunk's block entities (chests with contents, signs, …). */
	private static int applyChunkBlockEntities(ServerWorld world, Path regionDir, ChunkPos chunkPos,
			int plateMin, int plateMax) throws IOException {
		NbtCompound chunkNbt = readChunkNbt(regionDir, chunkPos);
		if (chunkNbt == null) {
			return 0;
		}
		int loaded = 0;
		NbtList blockEntities = chunkNbt.getList("block_entities", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < blockEntities.size(); i++) {
			NbtCompound beNbt = blockEntities.getCompound(i);
			BlockPos pos = new BlockPos(beNbt.getInt("x"), beNbt.getInt("y"), beNbt.getInt("z"));
			if (pos.getX() < plateMin || pos.getX() > plateMax
					|| pos.getZ() < plateMin || pos.getZ() > plateMax) {
				continue;
			}
			BlockState state = world.getBlockState(pos);
			BlockEntity blockEntity = BlockEntity.createFromNbt(pos, state, beNbt);
			if (blockEntity == null) {
				ApaceCreatorModClient.LOGGER.warn("Could not load block entity {} from the buildplate ZIP",
						beNbt.getString("id"));
				continue;
			}
			// Mirrors the vanilla chunk-loading path (WorldChunk#loadBlockEntity):
			// setWorld + tickers + game event listeners.
			((WorldChunk) world.getChunk(chunkPos.x, chunkPos.z)).addBlockEntity(blockEntity);
			loaded++;
		}
		return loaded;
	}

	/** Spawns one chunk's stored entities (mobs, armor stands, item frames, …). */
	private static int spawnChunkEntities(ServerWorld world, Path entitiesDir, ChunkPos chunkPos,
			int plateMin, int plateMax) throws IOException {
		NbtCompound chunkNbt = readChunkNbt(entitiesDir, chunkPos);
		if (chunkNbt == null) {
			return 0;
		}
		int spawned = 0;
		NbtList entityList = chunkNbt.getList("Entities", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < entityList.size(); i++) {
			NbtCompound entityNbt = entityList.getCompound(i).copy();
			Entity entity = EntityType.loadEntityWithPassengers(entityNbt, world, Function.identity());
			if (entity == null) {
				continue;
			}
			if (entity.getX() < plateMin || entity.getX() > plateMax
					|| entity.getZ() < plateMin || entity.getZ() > plateMax) {
				entity.discard();
				continue;
			}
			if (world.spawnNewEntityAndPassengers(entity)) {
				spawned++;
			}
		}
		return spawned;
	}

	/** Opens one region file from the ZIP copy and reads a chunk's raw NBT; null when absent. */
	private static @Nullable NbtCompound readChunkNbt(Path dir, ChunkPos chunkPos) throws IOException {
		Path file = dir.resolve("r." + (chunkPos.x >> 5) + "." + (chunkPos.z >> 5) + ".mca");
		if (!Files.exists(file)) {
			return null;
		}
		try (RegionFile region = new RegionFile(file, dir, false);
				DataInputStream in = region.getChunkInputStream(chunkPos)) {
			if (in == null) {
				return null;
			}
			return NbtIo.readCompound(in);
		}
	}

	/** Decodes one palette index from the packed bit storage (no values span longs). */
	private static int paletteIndex(long[] data, int index, int paletteSize) {
		int bits = Math.max(MIN_PALETTE_BITS, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
		int valuesPerLong = 64 / bits;
		int longIndex = index / valuesPerLong;
		if (longIndex >= data.length) {
			return 0; // Defensive: truncated data array.
		}
		int paletteId = (int) ((data[longIndex] >>> ((index % valuesPerLong) * bits)) & ((1L << bits) - 1));
		return paletteId < paletteSize ? paletteId : 0;
	}

	/** Palette entry to {@link BlockState}: plain id plus optional state properties. */
	private static @Nullable BlockState stateFromPaletteEntry(NbtCompound paletteEntry) {
		String name = paletteEntry.getString("Name");
		if (name.isEmpty()) {
			return Blocks.AIR.getDefaultState();
		}
		Identifier id = Identifier.tryParse(name);
		if (id == null) {
			return Blocks.AIR.getDefaultState();
		}
		// Unknown blocks (e.g. from a newer version) resolve to air.
		net.minecraft.block.Block block = Registries.BLOCK.get(id);
		BlockState state = block.getDefaultState();
		if (!paletteEntry.contains("Properties", NbtElement.COMPOUND_TYPE)) {
			return state;
		}
		NbtCompound properties = paletteEntry.getCompound("Properties");
		StateManager<net.minecraft.block.Block, BlockState> stateManager = block.getStateManager();
		for (String key : properties.getKeys()) {
			Property<?> property = stateManager.getProperty(key);
			if (property == null) {
				continue;
			}
			state = withProperty(state, property, properties.getString(key));
		}
		return state;
	}

	private static <T extends Comparable<T>> BlockState withProperty(BlockState state, Property<T> property,
			String value) {
		return property.parse(value).map(parsed -> state.with(property, parsed)).orElse(state);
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
