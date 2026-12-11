package io.github.apaceproject.creatormod.adventure;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.block.ChestBlock;
import net.minecraft.registry.Registries;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.inventory.Inventory;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * The {@code /adventure} command family for authoring, validation and
 * playtesting.
 *
 * <pre>
 * /adventure (help)
 * /adventure help
 * /adventure start
 * /adventure stop
 * /adventure status
 * /adventure set name <text>
 * /adventure set author <text>
 * /adventure set rarity <common|uncommon|rare|epic>
 * /adventure set chest          (while looking at the placed chest)
 * /adventure set loot <item> <chance> constant <count>
 * /adventure set loot <item> <chance> random <floor> <ceiling>
 * /adventure set loot clear
 * /adventure trigger when ... then ...   (command-block authoring text)
 * /adventure check
 * /adventure wand
 * </pre>
 */
public final class AdventureCommand {
	/** How far from the eyes {@code /adventure set chest} finds the chest. */
	private static final double CHEST_RAY_RANGE = 6.0D;

	private AdventureCommand() {
	}

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("adventure")
				.executes(ctx -> help(ctx.getSource()))
				.then(CommandManager.literal("start").executes(ctx -> {
					return reply(ctx.getSource(), AdventureRuntime.start(ctx.getSource().getServer()));
				}))
				.then(CommandManager.literal("stop").executes(ctx -> {
					return reply(ctx.getSource(), AdventureRuntime.stop(ctx.getSource().getServer()));
				}))
				.then(CommandManager.literal("status").executes(ctx -> status(ctx.getSource())))
				.then(CommandManager.literal("help").executes(ctx -> help(ctx.getSource())))
				.then(CommandManager.literal("check").executes(ctx -> check(ctx.getSource())))
				.then(CommandManager.literal("wand").executes(ctx -> wand(ctx.getSource())))
				.then(CommandManager.literal("set")
						.then(CommandManager.literal("name")
								.then(CommandManager.argument("name", StringArgumentType.greedyString())
										.executes(ctx -> set(ctx.getSource(),
												() -> AdventureState.get(world(ctx.getSource())).setName(
														StringArgumentType.getString(ctx, "name")),
												"Adventure name set."))))
						.then(CommandManager.literal("author")
								.then(CommandManager.argument("author", StringArgumentType.greedyString())
										.executes(ctx -> set(ctx.getSource(),
												() -> AdventureState.get(world(ctx.getSource())).setAuthor(
														StringArgumentType.getString(ctx, "author")),
												"Adventure author set."))))
						.then(CommandManager.literal("rarity")
								.then(CommandManager.argument("rarity", StringArgumentType.word())
										.executes(ctx -> set(ctx.getSource(),
												() -> AdventureState.get(world(ctx.getSource())).setRarity(
														StringArgumentType.getString(ctx, "rarity")),
												"Adventure rarity set."))))
						.then(CommandManager.literal("chest").executes(ctx -> setChest(ctx.getSource())))
						.then(CommandManager.literal("loot")
								.then(CommandManager.literal("clear")
										.executes(ctx -> clearLoot(ctx.getSource())))
								.then(CommandManager.argument("item", StringArgumentType.word())
										.then(CommandManager.argument("chance", IntegerArgumentType.integer(1, 100))
												.then(CommandManager.literal("constant")
														.then(CommandManager.argument("count", IntegerArgumentType.integer(1, 64))
																.executes(ctx -> addLoot(ctx.getSource(), () -> LootEntry.constant(
																		itemArg(ctx),
																		IntegerArgumentType.getInteger(ctx, "chance"),
																		IntegerArgumentType.getInteger(ctx, "count"))))))
												.then(CommandManager.literal("random")
														.then(CommandManager.argument("floor", IntegerArgumentType.integer(1, 64))
																.then(CommandManager.argument("ceiling", IntegerArgumentType.integer(1, 64))
																		.executes(ctx -> addLoot(ctx.getSource(), () -> LootEntry.random(
																				itemArg(ctx),
																				IntegerArgumentType.getInteger(ctx, "chance"),
																				IntegerArgumentType.getInteger(ctx, "floor"),
																				IntegerArgumentType.getInteger(ctx, "ceiling")))))))))))
				.then(CommandManager.literal("trigger")
						.then(CommandManager.argument("rule", StringArgumentType.greedyString())
								.executes(ctx -> triggerText(ctx.getSource(),
										StringArgumentType.getString(ctx, "rule"))))));
	}

	@FunctionalInterface
	private interface Mutator {
		void run();
	}

	/**
	 * {@code /adventure set loot <item> <chance> constant|random ...}: adds
	 * one entry to the chest's loot table (built lazily so the validation
	 * errors — unknown item, bad chance or counts — reply as clean command
	 * errors). An empty table, or a chest whose every roll missed, falls back
	 * to the rarity default table.
	 */
	private static int addLoot(ServerCommandSource source, Supplier<LootEntry> entry) {
		LootEntry lootEntry;
		try {
			lootEntry = entry.get();
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Adventure error: " + e.getMessage()));
			return 0;
		}
		AdventureState.get(world(source)).addLoot(lootEntry);
		int total = AdventureState.get(world(source)).loot().size();
		source.sendFeedback(() -> Text.literal("Loot entry added: " + lootEntry.describe() + " (" + total
				+ " total; no entries or a fully missed table falls back to the rarity defaults).")
				.formatted(Formatting.GREEN), false);
		return 1;
	}

	/** {@code /adventure set loot clear}: back to the rarity default table. */
	private static int clearLoot(ServerCommandSource source) {
		AdventureState.get(world(source)).clearLoot();
		return reply(source, "Loot table cleared — the chest uses the rarity defaults again.");
	}

	/** The {@code item} argument, validated against the item registry. */
	private static String itemArg(CommandContext<ServerCommandSource> ctx) {
		String item = StringArgumentType.getString(ctx, "item");
		Identifier id = Identifier.tryParse(item);
		if (id == null || !Registries.ITEM.containsId(id)) {
			throw new IllegalArgumentException("'" + item + "' is not a known item id (e.g. minecraft:apple)");
		}
		return id.toString();
	}

	/**
	 * {@code /adventure trigger <rule>}: the trigger lines authored in command
	 * blocks, as a real (greedy-string) subcommand — so the command block UI
	 * colors them green instead of the misleading "unknown command" red.
	 * Executing one stores nothing: the lines are authoring text, scanned by
	 * {@code /adventure start}; powering the block replies the validation
	 * verdict (the same parser the authoring scan uses).
	 */
	private static int triggerText(ServerCommandSource source, String rule) {
		try {
			AdventureDsl.parse("adventure trigger " + rule);
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Trigger error: " + e.getMessage()));
			return 0;
		}
		source.sendFeedback(() -> Text.literal(
				"Trigger text valid — it arms with /adventure start.")
				.formatted(Formatting.GREEN), false);
		return 1;
	}

	/**
	 * {@code /adventure set chest}: raycast from the player's eyes and mark the
	 * chest being looked at. No coordinates, no arguments — the chest is simply
	 * placed and marked.
	 */
	private static int setChest(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = world(source);
		BlockPos pos = lookedAtChest(player, world);
		if (pos == null) {
			source.sendError(Text.literal(
					"Look at the chest you placed on the plate, then run /adventure set chest."));
			return 0;
		}
		AdventureState.get(world).setChest(pos.getX(), pos.getY(), pos.getZ());
		source.sendFeedback(() -> Text.literal("Adventure chest set at " + pos.getX() + " " + pos.getY() + " "
				+ pos.getZ() + ".").formatted(Formatting.GREEN), false);
		return 1;
	}

	/**
	 * The chest block the player is looking at (a plain ray from the eyes, up to
	 * {@link #CHEST_RAY_RANGE} blocks — an ordinary or trapped chest), or null
	 * when the crosshair is not on one.
	 */
	private static @Nullable BlockPos lookedAtChest(ServerPlayerEntity player, World world) {
		Vec3d start = player.getEyePos();
		Vec3d end = start.add(player.getRotationVec(1.0F).multiply(CHEST_RAY_RANGE));
		BlockHitResult hit = world.raycast(new RaycastContext(start, end,
				RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK
				|| !(world.getBlockState(hit.getBlockPos()).getBlock() instanceof ChestBlock)) {
			return null;
		}
		return hit.getBlockPos();
	}

	private static ServerWorld world(ServerCommandSource source) {
		ServerWorld world = source.getWorld();
		if (world == null) {
			world = source.getServer().getWorld(World.OVERWORLD);
		}
		return world;
	}

	private static int set(ServerCommandSource source, Mutator mutator, String success) {
		try {
			mutator.run();
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Adventure error: " + e.getMessage()));
			return 0;
		}
		source.sendFeedback(() -> Text.literal(success).formatted(Formatting.GREEN), false);
		return 1;
	}

	private static int reply(ServerCommandSource source, String message) {
		source.sendFeedback(() -> Text.literal(message).formatted(Formatting.GREEN), false);
		return 1;
	}

	/**
	 * {@code /adventure} and {@code /adventure help}: the short, colored list
	 * of every subcommand with a one-line description, plus where the full
	 * trigger syntax lives. Replaces brigadier's bare-usage reply. Pure text
	 * building so it stays unit-testable.
	 */
	public static Text help() {
		MutableText text = Text.literal("Apace adventures — /adventure <subcommand>:").formatted(Formatting.WHITE);
		text.append(helpLine("  /adventure start",
				"Arm a playtest: survival mode, mobs awake, chest hidden."));
		text.append(helpLine("  /adventure stop",
				"End the playtest and restore the authoring world exactly."));
		text.append(helpLine("  /adventure status",
				"Playtest progress (which rules fired) or the authored summary."));
		text.append(helpLine("  /adventure set name|author|rarity|chest",
				"Adventure metadata — rarity drives the default chest loot."));
		text.append(helpLine("  /adventure set loot <item> <chance> constant <count>",
				"Chest loot entry: an exact count, at a percent chance."));
		text.append(helpLine("  /adventure set loot <item> <chance> random <floor> <ceiling>",
				"Chest loot entry: a random count in a range."));
		text.append(helpLine("  /adventure trigger when ... then ...",
				"Command-block authoring text (arms with /adventure start)."));
		text.append(helpLine("  /adventure check",
				"Validate the adventure before exporting: every problem, numbered."));
		text.append(helpLine("  /adventure wand",
				"Get the creator wand: click a block to copy its position, shift+click for an area."));
		text.append(Text.literal("\n  Trigger syntax: docs/triggers.md · generator: docs/trigger-builder.html")
				.formatted(Formatting.YELLOW));
		return text;
	}

	/** One help entry: an aqua command and its gray one-line description. */
	private static MutableText helpLine(String command, String description) {
		return Text.literal("\n").append(Text.literal(command).formatted(Formatting.AQUA))
				.append(Text.literal(" — " + description).formatted(Formatting.GRAY));
	}

	private static int help(ServerCommandSource source) {
		source.sendFeedback(AdventureCommand::help, false);
		return 1;
	}

	/**
	 * {@code /adventure check}: builds the authored adventure and reports it —
	 * the green summary when everything is fine, otherwise every problem,
	 * numbered, each naming the command block's position where possible.
	 * This is the validation pass before exporting (the same scan the export
	 * screen's status line shows).
	 */
	private static int check(ServerCommandSource source) {
		AdventureAuthoring.Scan scan = AdventureAuthoring.scan(source.getServer());
		List<String> problems = scan.problems();
		if (!problems.isEmpty()) {
			StringBuilder text = new StringBuilder(AdventureCheck.problemHeadline(problems.size()));
			for (int i = 0; i < problems.size(); i++) {
				text.append("\n ").append(i + 1).append(". ").append(problems.get(i));
			}
			text.append("\n").append(AdventureCheck.fixHint());
			source.sendError(Text.literal(text.toString()));
			return 0;
		}
		if (scan.spec() == null) {
			source.sendFeedback(() -> Text.literal(
					"Nothing authored yet — place a chest and adventure command blocks (docs/adventures.md).")
					.formatted(Formatting.YELLOW), false);
			return 1;
		}
		String message = String.join("\n", AdventureCheck.okReport(scan.spec()));
		source.sendFeedback(() -> Text.literal(message).formatted(Formatting.GREEN), false);
		// A filled chest is the classic authoring surprise — worth a note, not
		// a problem: the playtest still runs, the loot just is not the items.
		String note = chestContentsNote(source, scan.spec());
		if (note != null) {
			source.sendFeedback(() -> Text.literal(note).formatted(Formatting.YELLOW), false);
		}
		return 1;
	}

	/**
	 * The yellow chest-contents note for a passed check, or null when there is
	 * no marked chest or it holds nothing (see
	 * {@link AdventureCheck#chestContentsNote}).
	 */
	private static @Nullable String chestContentsNote(ServerCommandSource source, AdventureSpec spec) {
		if (spec.chest() == null) {
			return null;
		}
		BlockPos pos = new BlockPos(spec.chest().pos().x(), spec.chest().pos().y(), spec.chest().pos().z());
		if (!(world(source).getBlockEntity(pos) instanceof Inventory inventory)) {
			return null;
		}
		int stacks = 0;
		for (int i = 0; i < inventory.size(); i++) {
			if (!inventory.getStack(i).isEmpty()) {
				stacks++;
			}
		}
		return stacks == 0 ? null
				: AdventureCheck.chestContentsNote(spec.chest().pos(), stacks, spec.rarity());
	}

	/**
	 * {@code /adventure wand}: hands the creator wand to the player (see
	 * {@link CreatorWand}) — a named stick that reports clicked positions in
	 * chat with copy buttons, so authoring never types coordinates again.
	 */
	private static int wand(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		player.getInventory().offerOrDrop(CreatorWand.wandStack());
		source.sendFeedback(() -> Text.literal("Creator wand added — right-click a block to copy its position,"
				+ " shift+right-click for an area.").formatted(Formatting.GREEN), false);
		return 1;
	}

	private static int status(ServerCommandSource source) {
		ServerWorld world = world(source);
		AdventureSession session = AdventureRuntime.armedSession(world);
		if (session != null) {
			StringBuilder text = new StringBuilder("Playtest of '" + session.spec().name() + "' ("
					+ session.spec().rarity().id() + "): " + session.firedRules().size() + "/"
					+ session.spec().rules().size() + " rules fired.");
			for (Rule rule : session.spec().rules()) {
				text.append("\n  ").append(session.firedRules().contains(rule.id()) ? "[x] " : "[ ] ").append(rule.id());
			}
			final String message = text.toString();
			source.sendFeedback(() -> Text.literal(message).formatted(Formatting.AQUA), false);
			return 1;
		}
		AdventureState state = AdventureState.get(world);
		StringBuilder text = new StringBuilder("No playtest running. ");
		if (state.importedAdventure() != null) {
			text.append("Imported adventure present. ");
		}
		try {
			AdventureAuthoring.Built built = AdventureAuthoring.build(source.getServer());
			if (built.spec() != null) {
				text.append("Authored: '").append(built.spec().name()).append("' (")
						.append(built.spec().rarity().id()).append("), ").append(built.spec().rules().size())
						.append(" rule(s)");
				if (built.spec().chest() != null) {
					text.append(", chest at ").append(built.spec().chest().pos());
				}
				text.append(".");
			} else {
				text.append("Nothing authored yet — place a chest and adventure command blocks (docs/adventures.md).");
			}
		} catch (IllegalArgumentException e) {
			text.append("Authoring problem: ").append(e.getMessage());
		}
		List<LootEntry> loot = state.loot();
		if (!loot.isEmpty()) {
			text.append("\n  Loot table: ");
			for (int i = 0; i < loot.size(); i++) {
				text.append(i == 0 ? "" : ", ").append(loot.get(i).describe());
			}
		}
		final String message = text.toString();
		source.sendFeedback(() -> Text.literal(message).formatted(Formatting.YELLOW), false);
		return 1;
	}
}
