package io.github.apaceproject.creatormod.adventure;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import io.github.apaceproject.creatormod.util.MobFreeze;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.CommandBlockBlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.Monster;
import net.minecraft.item.Item;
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
 * the chest is hidden behind its cover block and the authoring command
 * blocks are removed from the world (their rules are compiled into the armed
 * session) and restored on stop. Nothing is ever written to NBT, so an armed
 * playtest can never leak into an exported buildplate.
 */
public final class AdventureRuntime {
	/** Worlds with an armed playtest; keyed by identity (server thread only). */
	private static final Map<ServerWorld, Armed> ACTIVE = new ConcurrentHashMap<>();

	private AdventureRuntime() {
	}

	/** One armed playtest: the pure session plus world wiring and snapshots. */
	private static final class Armed {
		final ServerWorld world;
		final AdventureSession session;
		final Map<BlockPos, BlockState> commandBlockStates = new HashMap<>();
		final Map<BlockPos, NbtCompound> commandBlockData = new HashMap<>();
		final Map<UUID, GameMode> previousGameModes = new HashMap<>();
		BlockState originalChestState;
		boolean chestRevealed;

		Armed(ServerWorld world, AdventureSpec spec) {
			this.world = world;
			this.session = new AdventureSession(spec, new Probe(world, ApaceState.get(world).getSize()),
					action -> execute(world, this, action));
			this.originalChestState = null;
		}
	}

	public static boolean isArmed(ServerWorld world) {
		return ACTIVE.containsKey(world);
	}

	/** Arms a playtest: returns a human-readable success or error message. */
	public static synchronized String start(MinecraftServer server) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		if (world == null) {
			return "No overworld.";
		}
		if (isArmed(world)) {
			return "An adventure playtest is already running — /adventure stop first.";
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

		Armed armed = new Armed(world, built.spec());
		// Remove the authoring command blocks from the play world (restored on stop).
		for (AdventureAuthoring.CommandBlock commandBlock : built.commandBlocks()) {
			armed.commandBlockStates.put(commandBlock.pos(), commandBlock.state());
			armed.commandBlockData.put(commandBlock.pos(), commandBlock.data());
			world.setBlockState(commandBlock.pos(), Blocks.AIR.getDefaultState(),
					net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
		}
		// Hide the chest behind its cover block.
		ChestSpec chest = built.spec().chest();
		if (chest != null) {
			BlockPos chestPos = new BlockPos(chest.pos().x(), chest.pos().y(), chest.pos().z());
			armed.originalChestState = world.getBlockState(chestPos);
			BlockState cover = AdventureAuthoring.resolve(chest.cover());
			world.setBlockState(chestPos, cover != null ? cover : Blocks.COBBLESTONE.getDefaultState(),
					net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
		}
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
		// fires immediately when the playtest begins.
		armed.session.tick();
		broadcast(server, "Adventure '" + built.spec().name() + "' (" + built.spec().rarity().id()
				+ ") started — " + built.spec().rules().size() + " rule(s) armed, testers are in survival. /adventure stop ends it.", Formatting.GREEN);
		return "Started: " + built.spec().name();
	}

	/** Disarms the playtest and restores the authoring world. */
	public static synchronized String stop(MinecraftServer server) {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		if (world == null || !isArmed(world)) {
			return "No adventure playtest is running.";
		}
		Armed armed = ACTIVE.remove(world);
		for (Map.Entry<BlockPos, BlockState> entry : armed.commandBlockStates.entrySet()) {
			world.setBlockState(entry.getKey(), entry.getValue(),
					net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
			BlockEntity blockEntity = world.getBlockEntity(entry.getKey());
			NbtCompound data = armed.commandBlockData.get(entry.getKey());
			if (blockEntity != null && data != null) {
				blockEntity.readNbt(data);
				blockEntity.markDirty();
			}
		}
		ChestSpec chest = armed.session.spec().chest();
		if (chest != null && armed.originalChestState != null) {
			BlockPos chestPos = new BlockPos(chest.pos().x(), chest.pos().y(), chest.pos().z());
			world.setBlockState(chestPos, armed.originalChestState,
					net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE);
		}
		MobFreeze.resume(world);
		for (ServerPlayerEntity player : world.getPlayers()) {
			GameMode previousGameMode = armed.previousGameModes.get(player.getUuid());
			if (previousGameMode != null) {
				player.changeGameMode(previousGameMode);
			}
		}
		broadcast(server, "Adventure playtest ended — the authoring world was restored.", Formatting.YELLOW);
		return "Stopped.";
	}

	/** One evaluation pass per server tick (see IntegratedServerMixin). */
	public static void tick(MinecraftServer server) {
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
			int plateMin = -this.size / 2;
			int plateMax = this.size / 2 - 1;
			int count = 0;
			for (Entity entity : this.world.iterateEntities()) {
				if (entity instanceof Monster && entity.getX() >= plateMin && entity.getX() <= plateMax + 1
						&& entity.getZ() >= plateMin && entity.getZ() <= plateMax + 1) {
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
			int plateMin = -this.size / 2;
			int plateMax = this.size / 2 - 1;
			int count = 0;
			for (ServerPlayerEntity player : this.world.getPlayers()) {
				if (player.getX() >= plateMin && player.getX() <= plateMax + 1
						&& player.getZ() >= plateMin && player.getZ() <= plateMax + 1) {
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
			case SPAWN_MOB -> spawnMob(world, action);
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
			Rarity rarity = armed.session.spec().rarity();
			List<ItemStack> loot = AdventureLoot.forRarity(rarity, world.getRandom().nextLong());
			for (int i = 0; i < Math.min(loot.size(), chestEntity.size()); i++) {
				chestEntity.setStack(i, loot.get(i));
			}
		}
		ApaceCreatorModClient.LOGGER.info("Adventure chest revealed at {} ({})", pos.toShortString(),
				armed.session.spec().name());
	}

	private static void spawnMob(ServerWorld world, Action action) {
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
			world.spawnEntity(entity);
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

	/** Playtest chest loot per rarity, modeled on the Minecraft Earth adventure-chest drop tables. */
	static final class AdventureLoot {
		private AdventureLoot() {
		}

		public static List<ItemStack> forRarity(Rarity rarity, long seed) {
			java.util.Random random = new java.util.Random(seed);
			List<ItemStack> loot = new ArrayList<>();
			switch (rarity) {
				case COMMON -> {
					loot.add(stack("minecraft:torch", 2 + random.nextInt(4)));
					loot.add(stack("minecraft:apple", 1 + random.nextInt(2)));
					loot.add(stack("minecraft:bone", 1 + random.nextInt(3)));
					loot.add(stack("minecraft:wheat_seeds", 1 + random.nextInt(3)));
					loot.add(stack("minecraft:wooden_axe", 1));
				}
				case UNCOMMON -> {
					loot.add(stack("minecraft:bow", 1));
					loot.add(stack("minecraft:bookshelf", 1));
					loot.add(stack("minecraft:cooked_chicken", 1 + random.nextInt(3)));
					loot.add(stack("minecraft:stone_shovel", 1));
				}
				case RARE -> {
					loot.add(stack("minecraft:tnt", 1));
					loot.add(stack("minecraft:terracotta", 1 + random.nextInt(3)));
					loot.add(stack("minecraft:glowstone_dust", 2 + random.nextInt(3)));
					loot.add(stack("minecraft:polished_granite", 1 + random.nextInt(3)));
				}
				case EPIC -> {
					loot.add(stack("minecraft:minecart", 1));
					loot.add(stack("minecraft:iron_block", 1));
					loot.add(stack("minecraft:golden_apple", 1));
				}
			}
			return loot;
		}

		private static ItemStack stack(String id, int count) {
			Item item = Registries.ITEM.get(Identifier.tryParse(id));
			return new ItemStack(item, count);
		}
	}

	private static void broadcast(MinecraftServer server, String message, Formatting color) {
		server.getPlayerManager().broadcast(Text.literal(message).formatted(color), false);
	}
}
