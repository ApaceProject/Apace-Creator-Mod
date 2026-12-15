package io.github.apaceproject.creatormod;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.List;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * The {@code /buildplate} command family for the plate's community metadata
 * (see {@link PlateMetadataState}) — the values that travel in the exported
 * file's {@code buildplate_metadata.json} and gate community publication
 * (description, tags and type are required for it).
 *
 * <pre>
 * /buildplate (help)
 * /buildplate help
 * /buildplate status
 * /buildplate set name <text>
 * /buildplate set description <text>
 * /buildplate set type <buildplate|adventure|both>
 * /buildplate set price <rubies>
 * /buildplate clear name|description|price
 * /buildplate tags add <tag>
 * /buildplate tags remove <tag>
 * /buildplate tags clear
 * /buildplate recommend add [count]
 * /buildplate recommend remove
 * /buildplate recommend clear
 * </pre>
 */
public final class BuildplateCommand {
	/**
	 * Upper price bound: a suggested price in rubies is a catalog figure, and
	 * a mistyped number should fail as a command error, not as a broken file.
	 */
	private static final int MAX_PRICE = 1_000_000;

	private BuildplateCommand() {
	}

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("buildplate")
				.executes(ctx -> help(ctx.getSource()))
				.then(CommandManager.literal("help").executes(ctx -> help(ctx.getSource())))
				.then(CommandManager.literal("status").executes(ctx -> status(ctx.getSource())))
				.then(CommandManager.literal("set")
						.then(CommandManager.literal("name")
								.then(CommandManager.argument("name", StringArgumentType.greedyString())
										.executes(ctx -> set(ctx.getSource(),
												() -> state(ctx.getSource()).setName(
														StringArgumentType.getString(ctx, "name")),
												"Buildplate name set."))))
						.then(CommandManager.literal("description")
								.then(CommandManager.argument("description", StringArgumentType.greedyString())
										.executes(ctx -> set(ctx.getSource(),
												() -> state(ctx.getSource()).setDescription(
														StringArgumentType.getString(ctx, "description")),
												"Buildplate description set."))))
						.then(CommandManager.literal("type")
								.then(CommandManager.literal("buildplate")
										.executes(ctx -> setType(ctx.getSource(), PlateMetadata.Type.BUILDPLATE)))
								.then(CommandManager.literal("adventure")
										.executes(ctx -> setType(ctx.getSource(), PlateMetadata.Type.ADVENTURE)))
								.then(CommandManager.literal("both")
										.executes(ctx -> setType(ctx.getSource(), PlateMetadata.Type.BOTH))))
						.then(CommandManager.literal("price")
								.then(CommandManager.argument("rubies", IntegerArgumentType.integer(1, MAX_PRICE))
										.executes(ctx -> set(ctx.getSource(),
												() -> state(ctx.getSource()).setPrice(
														IntegerArgumentType.getInteger(ctx, "rubies")),
												"Buildplate price set.")))))
				.then(CommandManager.literal("clear")
						.then(CommandManager.literal("name")
								.executes(ctx -> clear(ctx.getSource(),
										() -> state(ctx.getSource()).clearName(),
										"Buildplate name cleared.")))
						.then(CommandManager.literal("description")
								.executes(ctx -> clear(ctx.getSource(),
										() -> state(ctx.getSource()).clearDescription(),
										"Buildplate description cleared.")))
						.then(CommandManager.literal("price")
								.executes(ctx -> clear(ctx.getSource(),
										() -> state(ctx.getSource()).clearPrice(),
										"Buildplate price cleared — no suggested price."))))
					.then(CommandManager.literal("tags")
							.then(CommandManager.literal("add")
									.then(CommandManager.argument("tag", StringArgumentType.word())
											.executes(ctx -> addTag(ctx.getSource(),
													StringArgumentType.getString(ctx, "tag")))))
							.then(CommandManager.literal("remove")
									.then(CommandManager.argument("tag", StringArgumentType.word())
											.executes(ctx -> removeTag(ctx.getSource(),
													StringArgumentType.getString(ctx, "tag")))))
							.then(CommandManager.literal("clear")
									.executes(ctx -> clear(ctx.getSource(),
											() -> state(ctx.getSource()).clearTags(),
											"Buildplate tags cleared."))))
					.then(CommandManager.literal("recommend")
							.then(CommandManager.literal("add")
									.executes(ctx -> recommendAdd(ctx.getSource(), 1))
									.then(CommandManager.argument("count",
											IntegerArgumentType.integer(1, PlateMetadata.MAX_RECOMMENDED_COUNT))
											.executes(ctx -> recommendAdd(ctx.getSource(),
													IntegerArgumentType.getInteger(ctx, "count")))))
							.then(CommandManager.literal("remove")
									.executes(ctx -> recommendRemove(ctx.getSource())))
							.then(CommandManager.literal("clear")
									.executes(ctx -> clear(ctx.getSource(),
											() -> state(ctx.getSource()).clearRecommendedItems(),
											"Recommended items cleared.")))));
	}

	@FunctionalInterface
	private interface Mutator {
		void run();
	}

	/**
	 * {@code /buildplate tags add <tag>}: adds one label to the plate's tags —
	 * normalized to a short lowercase label (see
	 * {@link PlateMetadata#normalizeTag}), duplicates and a full list
	 * rejected as clean command errors.
	 */
	private static int addTag(ServerCommandSource source, String tag) {
		PlateMetadataState state = state(source);
		try {
			state.addTag(tag);
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Buildplate error: " + e.getMessage()));
			return 0;
		}
		return reply(source, "Tag '" + PlateMetadata.normalizeTag(tag) + "' added — "
				+ describeTags(state.tags()) + ".");
	}

	/**
	 * {@code /buildplate tags remove <tag>}: removes one label; a tag the plate
	 * does not carry is a clean command error.
	 */
	private static int removeTag(ServerCommandSource source, String tag) {
		PlateMetadataState state = state(source);
		try {
			state.removeTag(tag);
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Buildplate error: " + e.getMessage()));
			return 0;
		}
		return reply(source, "Tag '" + PlateMetadata.normalizeTag(tag) + "' removed — "
				+ describeTags(state.tags()) + ".");
	}

	/** {@code /buildplate set type <buildplate|adventure|both>}: tab-completed literals. */
	private static int setType(ServerCommandSource source, PlateMetadata.Type type) {
		state(source).setType(type);
		return reply(source, "Buildplate type set to " + type.id() + ".");
	}

	/**
	 * {@code /buildplate recommend add [count]}: the item held in the main
	 * hand joins the plate's recommended items — the list the panel turns into
	 * the item references the game's plate details show.
	 */
	private static int recommendAdd(ServerCommandSource source, int count) {
		String id = heldItemId(source);
		if (id == null) {
			return 0;
		}
		PlateMetadataState state = state(source);
		try {
			state.addRecommendedItem(id, count);
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Buildplate error: " + e.getMessage()));
			return 0;
		}
		return reply(source, "'" + id + "' recommended (x" + count + ") — "
				+ describeRecommended(state.recommendedItems()) + ".");
	}

	/** {@code /buildplate recommend remove}: the held item leaves the list. */
	private static int recommendRemove(ServerCommandSource source) {
		String id = heldItemId(source);
		if (id == null) {
			return 0;
		}
		PlateMetadataState state = state(source);
		try {
			state.removeRecommendedItem(id);
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Buildplate error: " + e.getMessage()));
			return 0;
		}
		return reply(source, "'" + id + "' no longer recommended — "
				+ describeRecommended(state.recommendedItems()) + ".");
	}

	/**
	 * The bare item id of the main-hand item, or null with a clean command
	 * error when there is no player or no held item.
	 */
	private static @Nullable String heldItemId(ServerCommandSource source) {
		net.minecraft.item.ItemStack held;
		try {
			held = source.getPlayerOrThrow().getMainHandStack();
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			source.sendError(Text.literal("Hold the item in your main hand to recommend it."));
			return null;
		}
		if (held.isEmpty()) {
			source.sendError(Text.literal("Hold the item in your main hand to recommend it."));
			return null;
		}
		return net.minecraft.registry.Registries.ITEM.getId(held.getItem()).getPath();
	}

	/**
	 * {@code /buildplate status}: the plate's community metadata, one value
	 * per line, and what is still missing for community publication.
	 */
	private static int status(ServerCommandSource source) {
		PlateMetadata metadata = state(source).metadata();
		StringBuilder text = new StringBuilder("Buildplate community metadata:");
		text.append("\n  Name: ").append(value(metadata.name()));
		text.append("\n  Description: ").append(value(metadata.description()));
		text.append("\n  Tags: ").append(describeTags(metadata.tags()));
		text.append("\n  Type: ").append(metadata.type() == null ? "(unset)" : metadata.type().id());
		text.append("\n  Price: ").append(metadata.price() == null ? "(unset)" : metadata.price() + " rubies");
		text.append("\n  Recommended items: ").append(describeRecommended(metadata.recommendedItems()));
		if (metadata.isPublishable()) {
			text.append("\nReady for community publication — description, tags and type are set.");
		} else {
			text.append("\nNot publishable to the community yet — missing: ")
					.append(String.join(", ", metadata.missingPublicationFields()))
					.append(" (exporting for local use stays allowed).");
		}
		final String message = text.toString();
		source.sendFeedback(() -> Text.literal(message).formatted(Formatting.YELLOW), false);
		return 1;
	}

	private static int set(ServerCommandSource source, Mutator mutator, String success) {
		try {
			mutator.run();
		} catch (IllegalArgumentException e) {
			source.sendError(Text.literal("Buildplate error: " + e.getMessage()));
			return 0;
		}
		source.sendFeedback(() -> Text.literal(success).formatted(Formatting.GREEN), false);
		return 1;
	}

	private static int clear(ServerCommandSource source, Mutator mutator, String success) {
		mutator.run();
		source.sendFeedback(() -> Text.literal(success).formatted(Formatting.GREEN), false);
		return 1;
	}

	private static int reply(ServerCommandSource source, String message) {
		source.sendFeedback(() -> Text.literal(message).formatted(Formatting.GREEN), false);
		return 1;
	}

	/**
	 * {@code /buildplate} and {@code /buildplate help}: the short, colored
	 * list of every subcommand with a one-line description, plus what
	 * community publication requires. Replaces brigadier's bare-usage reply.
	 * Pure text building so it stays unit-testable.
	 */
	public static Text help() {
		MutableText text = Text.literal("Apace buildplates — /buildplate <subcommand>:").formatted(Formatting.WHITE);
		text.append(helpLine("  /buildplate status",
				"The plate's community metadata and what is still missing."));
		text.append(helpLine("  /buildplate set name <text>",
				"Display name (falls back to the file name when unset)."));
		text.append(helpLine("  /buildplate set description <text>",
				"What the plate is about — required to publish."));
		text.append(helpLine("  /buildplate set type <buildplate|adventure|both>",
				"Pure build, playable adventure, or both — required to publish."));
		text.append(helpLine("  /buildplate set price <rubies>",
				"Suggested price in rubies (the panel sets the final price)."));
		text.append(helpLine("  /buildplate clear name",
				"Remove the display name."));
		text.append(helpLine("  /buildplate clear description",
				"Remove the description."));
		text.append(helpLine("  /buildplate clear price",
				"Remove the suggested price."));
		text.append(helpLine("  /buildplate tags add <tag>",
				"Add a short lowercase label — required to publish."));
		text.append(helpLine("  /buildplate tags remove <tag>",
				"Remove one label."));
		text.append(helpLine("  /buildplate tags clear",
				"Remove every label."));
		text.append(helpLine("  /buildplate recommend add [count]",
				"Recommend the item in your main hand."));
		text.append(helpLine("  /buildplate recommend remove",
				"Stop recommending the held item."));
		text.append(helpLine("  /buildplate recommend clear",
				"Empty the recommended-items list."));
		text.append(Text.literal("\n  Description, tags and type are required for community publication — "
				+ "the export screen shows what is missing.")
				.formatted(Formatting.YELLOW));
		return text;
	}

	/** One help entry: an aqua command and its gray one-line description. */
	private static MutableText helpLine(String command, String description) {
		return Text.literal("\n").append(Text.literal(command).formatted(Formatting.AQUA))
				.append(Text.literal(" — " + description).formatted(Formatting.GRAY));
	}

	private static int help(ServerCommandSource source) {
		source.sendFeedback(BuildplateCommand::help, false);
		return 1;
	}

	/** The value or {@code (unset)} for the status lines. */
	private static String value(@Nullable String value) {
		return value == null ? "(unset)" : value;
	}

	/** {@code tags: parkour, pvp} or {@code (no tags)} for the status lines. */
	private static String describeTags(List<String> tags) {
		return tags.isEmpty() ? "(no tags)" : String.join(", ", tags);
	}

	/** {@code stone_sword x1, torch x8} or {@code (none)} for the status lines. */
	private static String describeRecommended(List<PlateMetadata.RecommendedItem> items) {
		if (items.isEmpty()) {
			return "(none)";
		}
		StringBuilder text = new StringBuilder();
		for (PlateMetadata.RecommendedItem item : items) {
			if (!text.isEmpty()) {
				text.append(", ");
			}
			text.append(item.describe());
		}
		return text.toString();
	}

	private static PlateMetadataState state(ServerCommandSource source) {
		return PlateMetadataState.get(world(source));
	}

	private static ServerWorld world(ServerCommandSource source) {
		ServerWorld world = source.getWorld();
		if (world == null) {
			world = source.getServer().getWorld(World.OVERWORLD);
		}
		return world;
	}
}
