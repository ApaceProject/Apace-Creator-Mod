package io.github.apaceproject.creatormod.adventure;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import io.github.apaceproject.creatormod.util.MobFreeze;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * The playtest engine: arms an {@link AdventureSpec} in a buildplate world
 * ({@code /adventure start}), evaluates its rules every server tick, runs the
 * actions through a real-world executor and disarms again on
 * {@code /adventure stop} (restoring the authoring world exactly).
 *
 * <p>While a playtest is armed: mobs move (the mob freeze is suspended — the
 * session simulates Minecraft Earth, where mobs wander and fight normally),
 * the chest is hidden behind its cover block, the authoring command blocks
 * are removed from the world (their rules are compiled into the armed
 * session), the plate's barrier blocks vanish for the playthrough, and time
 * flows ({@code doDaylightCycle} on) — the authored diorama's time of day
 * comes back on {@code /adventure stop}. Nothing of the playtest survives
 * {@code /adventure stop}: every
 * block the playtest changed — mined, placed or rewritten by rules — is
 * restores the player positions exactly. Nothing is ever written to the
 * world's saved data (the snapshots are in-memory copies) — and while a
 * playtest is armed the export screen refuses to export (see
 * {@link #isPlaytestActive}), because the hidden command blocks would
 * otherwise leave adventure.json without its rules. Closing the world while
 * a playtest is armed restores the authoring world first (see
 * {@link #onServerClosing}), so the hidden blocks never reach the disk
 * either.
 */
public final class AdventureRuntime {
	/** How many ticks pass between {@code /adventure start} and the arming (~2 s). */
	public static final int START_DELAY_TICKS = 40;

	/** Worlds with an armed playtest; keyed by identity (server thread only). */
	private static final Map<ServerWorld, Armed> ACTIVE = new ConcurrentHashMap<>();

	/**
	 * A start that has been typed but not yet armed: validated up front (errors
	 * reply immediately), armed a moment later on the server tick (see
	 * {@link #START_DELAY_TICKS}). {@code /adventure stop} cancels it.
	 */
	private static final class PendingStart {
		final ServerWorld world;
		final AdventureAuthoring.Built built;
		int countdown;

		PendingStart(ServerWorld world, AdventureAuthoring.Built built, int countdown) {
			this.world = world;
			this.built = built;
			this.countdown = countdown;
		}
	}

	@Nullable
	private static PendingStart pendingStart;

	private AdventureRuntime() {
	}

	/** One armed playtest: the pure session plus world wiring and snapshots. */
	private static final class Armed {
		final ServerWorld world;
		final AdventureSession session;
		/** The plate's authored blocks (see {@link #snapshotPlateBlocks}), set at start. */
		PlateBlocks plateBlocks;
		final Map<UUID, NbtCompound> authoredMobs = new HashMap<>();
		final Set<UUID> playtestMobs = new HashSet<>();
		final Map<UUID, GameMode> previousGameModes = new HashMap<>();
		/** The diorama's time of day and daylight-cycle flag, restored on stop. */
		long timeOfDayAtStart;
		boolean daylightCycleAtStart;
		boolean chestRevealed;

		Armed(ServerWorld world, AdventureSpec spec) {
			this.world = world;
			this.session = new AdventureSession(spec, new Probe(world, ApaceState.get(world).getSize()),
					action -> execute(world, this, action));
		}
	}

	public static boolean isArmed(ServerWorld world) {
		return ACTIVE.containsKey(world);
	}

	/**
	 * Whether a playtest is armed (or a {@code /adventure start} is pending)
	 * in this server's overworld. The export screen refuses to export while
	 * this is true: an armed playtest removes the authoring command blocks
	 * from the world, so an export now would embed an adventure.json without
	 * its rules — the single most common way to lose rules into a shipped
	 * plate.
	 */
	public static synchronized boolean isPlaytestActive(MinecraftServer server) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		return world != null && (isArmed(world) || (pendingStart != null && pendingStart.world == world));
	}

	/**
	 * The server-closing hook (see MinecraftServerMixin): while a playtest is
	 * armed the command blocks are gone from the live world — without this,
	 * the world's final save would write that state to the disk and the
	 * authoring would be lost for good on the next load. Restores the plate
	 * quietly (the server is closing — no broadcast, no time-of-day rollback
	 * beyond what {@code stop()} would do) and clears the leftover state so a
	 * stale world instance can never linger in {@link #ACTIVE}. Never throws:
	 * a failed restore is logged and the shutdown continues.
	 */
	public static synchronized void onServerClosing(MinecraftServer server) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		pendingStart = null;
		Armed armed = world == null ? null : ACTIVE.remove(world);
		if (armed == null) {
			return;
		}
		try {
			restorePlateBlocks(world, armed.plateBlocks);
			restoreMobs(world, armed);
		} catch (Throwable t) {
			ApaceCreatorModClient.LOGGER.warn(
					"Could not restore the authoring world while closing (playtest was armed)", t);
		}
	}

	/**
	 * Arms a playtest: validates right away (problems reply immediately), then
	 * arms the session {@link #START_DELAY_TICKS} ticks later — the testers get
	 * a moment to breathe before survival mode hits.
	 */
	public static synchronized String start(MinecraftServer server) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		if (world == null) {
			return "No overworld.";
		}
		if (isArmed(world)) {
			return "An adventure playtest is already running — /adventure stop first.";
		}
		if (pendingStart != null) {
			return "An adventure start is already armed — it begins in a moment. /adventure stop cancels it.";
		}
		if (!ApaceState.get(world).isConfigured()) {
			return "This is not a buildplate world — adventures playtest on buildplate worlds.";
		}
		io.github.apaceproject.creatormod.adventure.AdventureAuthoring.Built built;
		try {
			built = AdventureAuthoring.build(server);
		} catch (IllegalArgumentException e) {
			return "Adventure error: " + e.getMessage();
		}
		if (built.spec() == null) {
			return "Nothing to playtest: place a chest and adventure command blocks (docs/adventures.md) or import a buildplate with an adventure.";
		}
		List<String> problems = AdventureAuthoring.validate(world, built.spec());
		if (!problems.isEmpty()) {
			return "Adventure has problems: " + String.join("; ", problems);
		}

		pendingStart = new PendingStart(world, built, START_DELAY_TICKS);
		return "Adventure starting — " + built.spec().rules().size() + " rule(s).";
	}

	/** The world-side arming (runs on the server tick once the delay elapsed). */
	private static void arm(ServerWorld world, AdventureAuthoring.Built built) {
		Armed armed = new Armed(world, built.spec());
		// Snapshot the authored plate before the playtest touches anything:
		// blocks, block entities and (just below) mobs. stop() restores the
		// world from exactly these snapshots.
		armed.plateBlocks = snapshotPlateBlocks(world);
		// Remove the authoring command blocks from the play world (restored on
		// stop by the plate snapshot, which still holds them).
		for (AdventureAuthoring.CommandBlock commandBlock : built.commandBlocks()) {
			world.setBlockState(commandBlock.pos(), Blocks.AIR.getDefaultState(),
					net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
		}
		// Hide the chest behind its cover block.
		ChestSpec chest = built.spec().chest();
		if (chest != null) {
			BlockPos chestPos = new BlockPos(chest.pos().x(), chest.pos().y(), chest.pos().z());
			BlockState cover = AdventureAuthoring.resolve(chest.cover());
			world.setBlockState(chestPos, cover != null ? cover : Blocks.COBBLESTONE.getDefaultState(),
					net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
		}
		// The plate's barrier blocks (the corner marker and any authored
		// invisible walls) vanish for the playthrough — the plate snapshot
		// brings every one of them back on stop.
		removePlateBarriers(world);
		// A playtest plays in flowing time: the diorama's authored time of day
		// and cycle flag are saved here and restored on stop, so a night plate
		// is night again after the adventure.
		armed.timeOfDayAtStart = world.getTimeOfDay();
		armed.daylightCycleAtStart = world.getGameRules().getBoolean(GameRules.DO_DAYLIGHT_CYCLE);
		world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(true, world.getServer());
		// Snapshot every authored mob on the plate: the playtest is a simulation,
		// and stop() ends it by respawning each of them from this snapshot —
		// killed mobs come back to life, survivors return to their authored spot.
		snapshotAuthoredMobs(world, armed);
		MobFreeze.suspend(world);
		// A playtest plays like Earth: the testers are switched to survival so
		// they dig, fight and open the chest as a player would. Each player's
		// previous game mode is restored on stop; players joining mid-playtest
		// keep whatever game mode they joined with.
		for (ServerPlayerEntity player : world.getPlayers()) {
			armed.previousGameModes.put(player.getUuid(), player.interactionManager.getGameMode());
			player.changeGameMode(GameMode.SURVIVAL);
		}
		ACTIVE.put(world, armed);
		// The very first tick latches playerJoined for anyone already standing on
		// the plate, so a welcome rule (player.joined() then message.show(...))
		// fires immediately when the playtest begins. No chat announcement —
		// the playtest simply starts ("Adventure starting." was the only reply).
		armed.session.tick();
	}

	/** Disarms the playtest (or cancels a pending start) and restores the authoring world. */
	public static synchronized String stop(MinecraftServer server) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		boolean cancelledPending = pendingStart != null;
		pendingStart = null;
		if (world == null || !isArmed(world)) {
			return cancelledPending
					? "Pending adventure start cancelled."
					: "No adventure playtest is running.";
		}
		Armed armed = ACTIVE.remove(world);
		// The authored plate back, block by block: everything the playtest
		// changed — mined, placed, rewritten by rules, the compiled-out
		// command blocks, the vanished barriers and the chest cell (its
		// contents restored from the snapshot, so playtest loot never leaks
		// into the authoring world).
		restorePlateBlocks(world, armed.plateBlocks);
		restoreMobs(world, armed);
		MobFreeze.resume(world);
		// The authored diorama time: night plates are night again, and the
		// daylight cycle returns to whatever the author had (off by default).
		world.setTimeOfDay(armed.timeOfDayAtStart);
		world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE)
				.set(armed.daylightCycleAtStart, world.getServer());
		for (ServerPlayerEntity player : world.getPlayers()) {
			GameMode previousGameMode = armed.previousGameModes.get(player.getUuid());
			if (previousGameMode != null) {
				player.changeGameMode(previousGameMode);
			}
		}
		broadcast(server, "Adventure playtest ended — the authoring world was restored.", Formatting.YELLOW);
		return "Stopped.";
	}

	/**
	 * One evaluation pass per server tick (see IntegratedServerMixin): first
	 * the pending-start countdown (arming when it reaches zero), then every
	 * armed session.
	 */
	public static void tick(MinecraftServer server) {
		if (pendingStart != null) {
			if (--pendingStart.countdown <= 0) {
				PendingStart ready = pendingStart;
				pendingStart = null;
				// The world can only be the overworld here, and the pending
				// start is validated; arming exactly once per server tick.
				if (!isArmed(ready.world)) {
					arm(ready.world, ready.built);
				}
			}
			return; // arm() already ran the session's first tick
		}
		if (ACTIVE.isEmpty()) {
			return;
		}
		ServerWorld world = server.getWorld(World.OVERWORLD);
		Armed armed = world == null ? null : ACTIVE.get(world);
		if (armed != null) {
			armed.session.tick();
		}
	}

	// --- event hooks (called from the mixins) -------------------------------

	public static void onBlockMined(ServerWorld world, BlockPos pos) {
		Armed armed = ACTIVE.get(world);
		if (armed != null) {
			armed.session.noteBlockMined(new Pos(pos.getX(), pos.getY(), pos.getZ()));
			// The chest mode is inferred, not authored: when no rule fires the
			// chest action, the chest is findable from the start — digging
			// through the cover reveals it immediately. When some rule fires
			// it, early digging only leaves a hole; the chest waits for that
			// trigger.
			ChestSpec chest = armed.session.spec().chest();
			if (chest != null && !armed.session.spec().chestWaitsForTrigger() && !armed.chestRevealed
					&& chest.pos().x() == pos.getX() && chest.pos().y() == pos.getY()
					&& chest.pos().z() == pos.getZ()) {
				execute(world, armed, Action.chest());
			}
			armed.session.tick();
		}
	}

	public static void onBlockPlaced(ServerWorld world, BlockPos pos) {
		Armed armed = ACTIVE.get(world);
		if (armed != null) {
			armed.session.noteBlockPlaced(new Pos(pos.getX(), pos.getY(), pos.getZ()));
		}
	}

	public static void onBlockUsed(ServerWorld world, BlockPos pos) {
		Armed armed = ACTIVE.get(world);
		if (armed != null) {
			armed.session.noteBlockUsed(new Pos(pos.getX(), pos.getY(), pos.getZ()));
		}
	}

	public static void onMobKilled(World world, UUID uuid) {
		if (world instanceof ServerWorld serverWorld) {
			Armed armed = ACTIVE.get(serverWorld);
			if (armed != null) {
				armed.session.noteMobKilled(uuid.toString());
				armed.session.tick();
			}
		}
	}

	/** Status for {@code /adventure status}. */
	public static @Nullable AdventureSession armedSession(ServerWorld world) {
		Armed armed = ACTIVE.get(world);
		return armed == null ? null : armed.session;
	}

	// --- the world-side probe and executor -----------------------------------

	/** Live world state for rule evaluation (plate-relative = world x/z, real Y). */
	private record Probe(ServerWorld world, int size) implements Condition.WorldProbe {
		@Override
		public String blockAt(Pos pos) {
			return this.world.getBlockState(new BlockPos(pos.x(), pos.y(), pos.z())).toString();
		}

		@Override
		public int monstersInPlate() {
			int count = 0;
			for (Entity entity : this.world.iterateEntities()) {
				if (entity instanceof Monster && withinPlate(entity.getX(), entity.getZ(), this.size)) {
					count++;
				}
			}
			return count;
		}

		@Override
		public int monstersInArea(Pos from, Pos to) {
			Box box = new Box(
					Math.min(from.x(), to.x()), Math.min(from.y(), to.y()), Math.min(from.z(), to.z()),
					Math.max(from.x(), to.x()) + 1, Math.max(from.y(), to.y()) + 1, Math.max(from.z(), to.z()) + 1);
			int count = 0;
			for (Entity entity : this.world.iterateEntities()) {
				if (entity instanceof Monster && box.intersects(entity.getBoundingBox())) {
					count++;
				}
			}
			return count;
		}

		@Override
		public int playersOnPlate() {
			int count = 0;
			for (ServerPlayerEntity player : this.world.getPlayers()) {
				if (withinPlate(player.getX(), player.getZ(), this.size)) {
					count++;
				}
			}
			return count;
		}
	}

	/** Executes one action in the world. */
	static void execute(ServerWorld world, Armed armed, Action action) {
		switch (action.type()) {
			case CHEST -> revealChest(world, armed);
			case SET_BLOCK -> {
				BlockState state = AdventureAuthoring.resolve(action.block());
				if (state != null) {
					world.setBlockState(toBlockPos(action.pos()), state,
							net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
				}
			}
			case REMOVE_BLOCK -> world.setBlockState(toBlockPos(action.pos()),
					Blocks.AIR.getDefaultState(),
					net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
			case SPAWN_MOB -> spawnMob(world, armed, action);
			case PLAY_SOUND -> playSound(world, action);
			case MESSAGE -> broadcast(world.getServer(), action.text(), Formatting.AQUA);
		}
	}

	private static BlockPos toBlockPos(@Nullable Pos pos) {
		return new BlockPos(pos.x(), pos.y(), pos.z());
	}

	private static void revealChest(ServerWorld world, Armed armed) {
		ChestSpec chest = armed.session.spec().chest();
		if (chest == null || armed.chestRevealed) {
			return;
		}
		armed.chestRevealed = true;
		BlockPos pos = toBlockPos(chest.pos());
		world.setBlockState(pos, Blocks.CHEST.getDefaultState(),
				net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
		BlockEntity blockEntity = world.getBlockEntity(pos);
		if (blockEntity instanceof ChestBlockEntity chestEntity) {
			// Authored loot entries first (/adventure set loot); the rarity
			// default table only steps in when nothing is authored or every
			// roll missed (see AdventureLoot.roll). The world RNG seeds a plain
			// java.util.Random so the rolling itself stays pure and testable.
			List<LootEntry> entries = AdventureState.get(world).loot();
			List<AdventureLoot.Rolled> rolled = AdventureLoot.roll(entries,
					new java.util.Random(world.getRandom().nextLong()));
			List<ItemStack> loot = rolled.isEmpty()
					? AdventureLoot.forRarity(armed.session.spec().rarity(), world.getRandom().nextLong())
					: AdventureLoot.stacks(rolled);
			for (int i = 0; i < Math.min(loot.size(), chestEntity.size()); i++) {
				chestEntity.setStack(i, loot.get(i));
			}
		}
		ApaceCreatorModClient.LOGGER.info("Adventure chest revealed at {} ({})", pos.toShortString(),
				armed.session.spec().name());
	}

	private static void spawnMob(ServerWorld world, Armed armed, Action action) {
		Identifier id = Identifier.tryParse(action.mobType());
		EntityType<?> type = id == null ? null : EntityType.get(action.mobType()).orElse(null);
		if (type == null) {
			ApaceCreatorModClient.LOGGER.warn("Adventure action spawnMob: unknown entity '{}'", action.mobType());
			return;
		}
		for (int i = 0; i < action.count(); i++) {
			Entity entity = type.create(world);
			if (entity == null) {
				return;
			}
			Pos pos = action.pos();
			entity.refreshPositionAndAngles(pos.x() + 0.5D, pos.y(), pos.z() + 0.5D, 0.0F, 0.0F);
			// Spawned like a natural spawn: initialize() equips the mob's vanilla
			// loadout (a skeleton gets its bow, zombies their rare armor) — a
			// bare EntityType.create() would leave every guardian unarmed.
			if (entity instanceof MobEntity spawned) {
				spawned.initialize(world, world.getLocalDifficulty(new BlockPos(pos.x(), pos.y(), pos.z())),
						SpawnReason.EVENT, null, null);
			}
			world.spawnEntity(entity);
			armed.playtestMobs.add(entity.getUuid());
		}
	}

	private static void playSound(ServerWorld world, Action action) {
		Identifier id = Identifier.tryParse(action.sound());
		SoundEvent sound = id == null ? null : Registries.SOUND_EVENT.get(id);
		if (sound == null) {
			ApaceCreatorModClient.LOGGER.warn("Adventure action playSound: unknown sound '{}'", action.sound());
			return;
		}
		if (action.pos() != null) {
			Pos pos = action.pos();
			world.playSound(null, pos.x() + 0.5D, pos.y(), pos.z() + 0.5D, sound, SoundCategory.BLOCKS,
					action.volume(), action.pitch());
		} else {
			for (var player : world.getPlayers()) {
				player.playSound(sound, SoundCategory.BLOCKS, action.volume(), action.pitch());
			}
		}
	}

	/**
	 * Snapshots every authored mob standing on the plate footprint, with its
	 * full entity record ({@link MobEntity#saveNbt} — position, rotation,
	 * health, equipment, name, and the entity-type {@code id} tag that
	 * {@link EntityType#loadEntityWithPassengers} needs to rebuild it):
	 * {@link #restoreMobs} respawns each of them from this snapshot when
	 * the playtest ends.
	 */
	private static void snapshotAuthoredMobs(ServerWorld world, Armed armed) {
		int size = ApaceState.get(world).getSize();
		for (Entity entity : world.iterateEntities()) {
			if (entity instanceof MobEntity mob && withinPlate(entity.getX(), entity.getZ(), size)) {
				NbtCompound nbt = new NbtCompound();
				// saveNbt records the full entity including the "id" tag
				// (loadEntityWithPassengers refuses NBT without it) — but it
				// refuses ridden mobs, so those get the id prepended by hand.
				if (!mob.saveNbt(nbt)) {
					nbt.putString("id", EntityType.getId(mob.getType()).toString());
					mob.writeNbt(nbt);
				}
				// Riders are snapshotted separately (each plate mob gets its own
				// entry) — keeping a vehicle's Passengers list would restore a
				// rider twice: once from here, once from its own snapshot.
				nbt.remove("Passengers");
				armed.authoredMobs.put(mob.getUuid(), nbt);
			}
		}
	}

	/**
	 * Undoes the playtest's mob simulation: mobs the armed rules spawned are
	 * playtest artifacts and are discarded, and every authored plate mob
	 * respawns from its start snapshot — a killed one comes back to life at
	 * its authored spot, and a survivor that wandered (or was pushed) during
	 * the playtest returns there. The plate is exactly as built again.
	 */
	private static void restoreMobs(ServerWorld world, Armed armed) {
		for (UUID uuid : armed.playtestMobs) {
			Entity spawned = world.getEntity(uuid);
			if (spawned != null) {
				spawned.discard();
			}
		}
		for (Map.Entry<UUID, NbtCompound> entry : armed.authoredMobs.entrySet()) {
			Entity survivor = world.getEntity(entry.getKey());
			if (survivor != null) {
				survivor.discard(); // replaced by its snapshot respawn just below
			}
			Entity restored = EntityType.loadEntityWithPassengers(entry.getValue().copy(), world, entity -> entity);
			if (restored != null) {
				world.spawnEntity(restored);
			}
		}
	}

	/**
	 * Removes every barrier block inside the plate footprint — the corner
	 * marker and any authored invisible walls — so nothing silently blocks
	 * the playthrough. The plate snapshot still holds them all: stop()
	 * restores every one.
	 */
	private static void removePlateBarriers(ServerWorld world) {
		int size = ApaceState.get(world).getSize();
		BlockPos.Mutable pos = new BlockPos.Mutable();
		int removed = 0;
		for (int y = world.getBottomY(); y < world.getTopY(); y++) {
			for (int z = -size / 2; z < size / 2; z++) {
				for (int x = -size / 2; x < size / 2; x++) {
					if (world.getBlockState(pos.set(x, y, z)).isOf(Blocks.BARRIER)) {
						world.setBlockState(pos, Blocks.AIR.getDefaultState(),
								net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
						removed++;
					}
				}
			}
		}
		if (removed > 0) {
			ApaceCreatorModClient.LOGGER.info("Adventure start: {} barrier block(s) removed for the playtest",
					removed);
		}
	}

	/**
	 * The plate's authored blocks: a flat block-state grid over the plate
	 * footprint (x/z) and the full world height (y), plus the sparse block
	 * entity records (chest contents, command block data — everything a
	 * playtest can destroy). {@code index} is the shared addressing; a playtest
	 * can never dig, build or rewrite its way out of the restore.
	 */
	private static final class PlateBlocks {
		final BlockState[] states;
		final Map<BlockPos, NbtCompound> blockEntities = new HashMap<>();
		private final int size;
		private final int minY;
		private final int height;

		PlateBlocks(int size, int minY, int height) {
			this.size = size;
			this.minY = minY;
			this.height = height;
			this.states = new BlockState[size * size * height];
		}

		/** Cell index for plate column x/z (world coordinates) and world Y. */
		private int index(int x, int y, int z) {
			return (y - this.minY) * this.size * this.size + (z + this.size / 2) * this.size + (x + this.size / 2);
		}
	}

	/** Reads every block of the plate footprint into a fresh {@link PlateBlocks}. */
	private static PlateBlocks snapshotPlateBlocks(ServerWorld world) {
		int size = ApaceState.get(world).getSize();
		int minY = world.getBottomY();
		int height = world.getTopY() - minY;
		PlateBlocks blocks = new PlateBlocks(size, minY, height);
		BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int y = minY; y < minY + height; y++) {
			for (int z = -size / 2; z < size / 2; z++) {
				for (int x = -size / 2; x < size / 2; x++) {
					blocks.states[blocks.index(x, y, z)] = world.getBlockState(pos.set(x, y, z));
				}
			}
		}
		// Block entities are sparse — collect them from the plate's few chunks
		// instead of probing every cell.
		int chunkMin = Math.floorDiv(-size / 2, 16);
		int chunkMax = Math.floorDiv(size / 2 - 1, 16);
		for (int chunkZ = chunkMin; chunkZ <= chunkMax; chunkZ++) {
			for (int chunkX = chunkMin; chunkX <= chunkMax; chunkX++) {
				for (Map.Entry<BlockPos, BlockEntity> entry : world.getChunk(chunkX, chunkZ).getBlockEntities()
						.entrySet()) {
					BlockPos entityPos = entry.getKey();
					if (entityPos.getX() >= -size / 2 && entityPos.getX() < size / 2
							&& entityPos.getZ() >= -size / 2 && entityPos.getZ() < size / 2) {
						blocks.blockEntities.put(entityPos.toImmutable(), entry.getValue().createNbt());
					}
				}
			}
		}
		return blocks;
	}

	/**
	 * Writes the snapshot back: every cell whose state changed during the
	 * playtest is restored (writes are skipped where nothing moved), then the
	 * block entities are reloaded from their records — a looted chest gets
	 * its authored contents back, the compiled-out command blocks return
	 * with their commands intact.
	 */
	private static void restorePlateBlocks(ServerWorld world, PlateBlocks blocks) {
		BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int y = blocks.minY; y < blocks.minY + blocks.height; y++) {
			for (int z = -blocks.size / 2; z < blocks.size / 2; z++) {
				for (int x = -blocks.size / 2; x < blocks.size / 2; x++) {
					BlockState state = blocks.states[blocks.index(x, y, z)];
					if (state == null || world.getBlockState(pos.set(x, y, z)) == state) {
						continue; // fast path: nothing changed at this cell
					}
					world.setBlockState(pos.set(x, y, z), state,
							net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
				}
			}
		}
		for (Map.Entry<BlockPos, NbtCompound> entry : blocks.blockEntities.entrySet()) {
			BlockEntity blockEntity = world.getBlockEntity(entry.getKey());
			if (blockEntity != null) {
				blockEntity.readNbt(entry.getValue());
				blockEntity.markDirty();
			}
		}
	}

	/**
	 * Whether a position lies inside the plate footprint, {@code -size/2 ..
	 * size/2} block coordinates. Entity centers get one block of slack at the
	 * upper edge: an entity standing on the last plate column has its center
	 * in the {@code size/2} edge block.
	 */
	private static boolean withinPlate(double x, double z, int size) {
		return x >= -size / 2 && x <= size / 2 && z >= -size / 2 && z <= size / 2;
	}

	/** Playtest chest loot per rarity, modeled on the Minecraft Earth adventure-chest drop tables (see {@link AdventureLoot}). */
	private static void broadcast(MinecraftServer server, String message, Formatting color) {
		server.getPlayerManager().broadcast(Text.literal(message).formatted(color), false);
	}
}
