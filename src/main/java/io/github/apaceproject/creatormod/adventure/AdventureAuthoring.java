package io.github.apaceproject.creatormod.adventure;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.ApaceState;
import io.github.apaceproject.creatormod.util.ApaceLibrary;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.CommandBlockBlockEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Gathers an adventure definition from the authoring world: the
 * {@code /adventure set} metadata (see {@link AdventureState}), the DSL
 * statements written in command blocks inside the plate (see
 * {@link AdventureDsl}), and — for imported buildplates — the fallback rules
 * from the imported adventure document.
 */
public final class AdventureAuthoring {
	private AdventureAuthoring() {
	}

	/** One command block found in the plate area, with its state and data. */
	public record CommandBlock(BlockPos pos, BlockState state, String command, @Nullable NbtCompound data) {
	}

	/** The built spec plus the command blocks it was compiled from. */
	public record Built(@Nullable AdventureSpec spec, List<CommandBlock> commandBlocks) {
	}

	/** Builds the adventure from the current world state; null spec when there is nothing. */
	public static Built build(MinecraftServer server) throws IllegalArgumentException {
		ServerWorld world = server.getWorld(World.OVERWORLD);
		if (world == null) {
			return new Built(null, List.of());
		}
		int size = ApaceState.get(world).getSize();
		List<CommandBlock> commandBlocks = findCommandBlocks(world, size);
		AdventureState state = AdventureState.get(world);
		String templateId = ApaceLibrary.safeFileName(
				server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toFile().getName()) + "_" + size;

		List<Rule> rules = new ArrayList<>();
		List<Action> start = new ArrayList<>();
		List<String> plain = new ArrayList<>();
		for (CommandBlock commandBlock : commandBlocks) {
			String command = commandBlock.command();
			if (command.isBlank()) {
				continue;
			}
			if (!command.trim().toLowerCase(java.util.Locale.ROOT).startsWith("adventure")
					&& !command.trim().toLowerCase(java.util.Locale.ROOT).startsWith("/adventure")) {
				plain.add(commandBlock.pos().toShortString());
				continue;
			}
			AdventureDsl.Statement statement = AdventureDsl.parse(command);
			if (statement instanceof AdventureDsl.Statement.Trigger trigger) {
				rules.add(new Rule(
						"cb_" + commandBlock.pos().getX() + "_" + commandBlock.pos().getY() + "_"
								+ commandBlock.pos().getZ(),
						trigger.when(), trigger.actions()));
			} else if (statement instanceof AdventureDsl.Statement.StartActions actions) {
				start.addAll(actions.actions());
			}
		}

		AdventureSpec imported = null;
		if (rules.isEmpty() && start.isEmpty() && state.importedAdventure() != null) {
			imported = AdventureJson.parse(state.importedAdventure());
		}

		@Nullable ChestSpec chest = state.chestPos() == null ? null
				: ChestSpec.parse(new Pos(state.chestPos()[0], state.chestPos()[1], state.chestPos()[2]),
						state.chestCarrier(), state.chestCover(), state.chestModeId());
		String name = state.name() != null ? state.name()
				: imported != null ? imported.name() : "Untitled Adventure";
		String author = state.author() != null ? state.author()
				: imported != null ? imported.author() : null;
		Rarity rarity = state.rarityId() != null ? Rarity.parse(state.rarityId())
				: imported != null ? imported.rarity() : Rarity.COMMON;
		if (chest == null && imported != null) {
			chest = imported.chest();
		}
		if (rules.isEmpty() && start.isEmpty() && imported != null) {
			rules = new ArrayList<>(imported.rules());
			start = new ArrayList<>(imported.start());
		}
		if (rules.isEmpty() && chest == null) {
			return new Built(null, commandBlocks);
		}
		return new Built(new AdventureSpec(AdventureSpec.FORMAT, templateId, name, author, rarity, chest,
				start, rules), commandBlocks);
	}

	/** Scans the plate area (full height) for command blocks. */
	public static List<CommandBlock> findCommandBlocks(ServerWorld world, int size) {
		List<CommandBlock> found = new ArrayList<>();
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		int bottomY = world.getBottomY();
		int topY = world.getTopY();
		BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int x = plateMin; x <= plateMax; x++) {
			for (int z = plateMin; z <= plateMax; z++) {
				for (int y = bottomY; y < topY; y++) {
					BlockState state = world.getBlockState(pos.set(x, y, z));
					if (!state.isOf(Blocks.COMMAND_BLOCK) && !state.isOf(Blocks.CHAIN_COMMAND_BLOCK)
							&& !state.isOf(Blocks.REPEATING_COMMAND_BLOCK)) {
						continue;
					}
					BlockEntity blockEntity = world.getBlockEntity(pos);
					if (blockEntity instanceof CommandBlockBlockEntity commandEntity) {
						found.add(new CommandBlock(pos.toImmutable(), state,
								commandEntity.getCommandExecutor().getCommand(),
								blockEntity.createNbt()));
					}
				}
			}
		}
		return found;
	}

	/** Validates the spec against the real registries; returns human-readable problems. */
	public static List<String> validate(ServerWorld world, AdventureSpec spec) {
		List<String> problems = new ArrayList<>();
		int size = ApaceState.get(world).getSize();
		int plateMin = -size / 2;
		int plateMax = size / 2 - 1;
		if (spec.chest() != null) {
			checkBlock(problems, "chest carrier", spec.chest().carrier());
			checkBlock(problems, "chest cover", spec.chest().cover());
			checkInPlate(problems, "chest position", spec.chest().pos(), plateMin, plateMax, world);
		}
		for (Rule rule : spec.rules()) {
			rule.when().blockCells().forEach(cell ->
					checkBlock(problems, "rule '" + rule.id() + "' is", cell.is()));
			rule.when().blockReplaced().forEach(r ->
					checkBlock(problems, "rule '" + rule.id() + "' with", r.with()));
			rule.when().blockCells().forEach(cell ->
					checkInPlate(problems, "rule '" + rule.id() + "' position", cell.pos(), plateMin, plateMax, world));
		}
		for (Action action : spec.start()) {
			validateAction(problems, world, action);
		}
		for (Rule rule : spec.rules()) {
			for (Action action : rule.then()) {
				validateAction(problems, world, action);
			}
		}
		return problems;
	}

	private static void validateAction(List<String> problems, ServerWorld world, Action action) {
		switch (action.type()) {
			case SET_BLOCK -> checkBlock(problems, "setBlock", action.block());
			case SPAWN_MOB -> {
				if (EntityType.get(action.mobType()).isEmpty()) {
					problems.add("spawnMob: unknown mob '" + action.mobType() + "'");
				}
			}
			case PLAY_SOUND -> {
				Identifier id = Identifier.tryParse(action.sound());
				if (id == null || !Registries.SOUND_EVENT.containsId(id)) {
					problems.add("playSound: unknown sound '" + action.sound() + "'");
				}
			}
			default -> {
			}
		}
	}

	private static void checkBlock(List<String> problems, String what, BlockSpec spec) {
		if (resolve(spec) == null) {
			problems.add(what + " '" + spec + "' is not a known block state");
		}
	}

	private static void checkInPlate(List<String> problems, String what, Pos pos, int plateMin, int plateMax,
			ServerWorld world) {
		if (pos.x() < plateMin || pos.x() > plateMax || pos.z() < plateMin || pos.z() > plateMax
				|| pos.y() < world.getBottomY() || pos.y() >= world.getTopY()) {
			problems.add(what + " " + pos + " is outside the plate bounds");
		}
	}

	/** Resolves a block spec to a real block state; null when unknown. */
	public static @Nullable BlockState resolve(BlockSpec spec) {
		Identifier id = Identifier.tryParse(spec.id());
		if (id == null) {
			return null;
		}
		Block block = Registries.BLOCK.get(id);
		if (block == null) {
			return null;
		}
		BlockState state = block.getDefaultState();
		StateManager<Block, BlockState> manager = block.getStateManager();
		for (var entry : spec.properties().entrySet()) {
			Property<?> property = manager.getProperty(entry.getKey());
			if (property == null) {
				ApaceCreatorModClient.LOGGER.warn("Block {} has no property {}", spec.id(), entry.getKey());
				return null;
			}
			state = with(state, property, entry.getValue());
			if (state == null) {
				return null;
			}
		}
		return state;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
		return property.parse(value).map(parsed -> state.with(property, parsed)).orElse(null);
	}
}
