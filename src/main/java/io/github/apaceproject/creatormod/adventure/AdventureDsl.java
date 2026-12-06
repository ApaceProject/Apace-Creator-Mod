package io.github.apaceproject.creatormod.adventure;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The command-block authoring DSL for adventures.
 *
 * <p>One command block holds exactly one statement (its whole command text),
 * which is either one trigger rule or the adventure's start actions:
 * <pre>
 * adventure trigger when block.mined(10 4 2) then chest.appear() + sound.play(minecraft:block.note_block.pling)
 * adventure trigger when block.is(-3 -6 -3, minecraft:lever[powered=true]) and mobs.cleared() then chest.appear()
 * adventure start message.show(The cellar door creaks open...)
 * </pre>
 *
 * <ul>
 *   <li>Trigger: {@code adventure trigger when <condition> [and <condition>]* then <action> [+ <action>]*}</li>
 *   <li>Start: {@code adventure start <action> [+ <action>]*}</li>
 * </ul>
 *
 * <p>Keyword and function names are case-insensitive; arguments are kept
 * verbatim (block ids, sounds and UUIDs keep their case). Parentheses guard
 * spaces, so coordinates are written space-separated inside the call and a
 * message is simply free text inside {@code message.show(...)}.
 *
 * <p>Pure Java on purpose so the whole authoring grammar is unit-testable
 * without a live world; the playtest/export flow parses command blocks with
 * {@link #parse(String)} and turns the statements into {@link Rule} JSON.
 */
public final class AdventureDsl {
	private AdventureDsl() {
	}

	/** One parsed statement: either one trigger rule or the start actions. */
	public sealed interface Statement {
		/** One trigger rule: every condition must hold, then the actions fire once. */
		record Trigger(Condition when, List<Action> actions) implements Statement {
			public Trigger {
				when = Objects.requireNonNull(when, "when");
				actions = List.copyOf(Objects.requireNonNull(actions, "actions"));
			}
		}

		/** Actions executed when the adventure starts (before any trigger). */
		record StartActions(List<Action> actions) implements Statement {
			public StartActions {
				actions = List.copyOf(Objects.requireNonNull(actions, "actions"));
			}
		}
	}

	/** The statement is malformed; the message says where and why. */
	public static final class DslParseException extends IllegalArgumentException {
		public DslParseException(String message) {
			super(message);
		}
	}

	/**
	 * Parses one command-block statement.
	 *
	 * @throws DslParseException with a human-readable reason on any error
	 */
	public static Statement parse(String command) {
		List<String> words = tokenize(command);
		if (words.isEmpty()) {
			throw new DslParseException("the command is empty");
		}
		// A leading '/' is how commands are typed in chat; tolerate it.
		String first = words.get(0);
		if (first.length() > 1 && first.charAt(0) == '/') {
			words.set(0, first.substring(1));
		}
		int cursor;
		if (words.get(0).toLowerCase(Locale.ROOT).equals("adventure")) {
			cursor = 1;
		} else {
			throw new DslParseException("an adventure statement must start with 'adventure'");
		}
		if (cursor >= words.size()) {
			throw new DslParseException("'adventure' must be followed by 'trigger' or 'start'");
		}
		String kind = words.get(cursor++).toLowerCase(Locale.ROOT);
		switch (kind) {
			case "trigger" -> {
				expectKeyword(words, cursor, "when");
				cursor++;
				List<Condition> conditions = new ArrayList<>();
				while (cursor < words.size()
						&& !words.get(cursor).toLowerCase(Locale.ROOT).equals("then")) {
					Call call = parseCall(words.get(cursor), "condition");
					conditions.add(parseCondition(call));
					cursor++;
					if (cursor < words.size()
							&& words.get(cursor).toLowerCase(Locale.ROOT).equals("and")) {
						cursor++;
					} else {
						break;
					}
				}
				expectKeyword(words, cursor, "then");
				cursor++;
				List<Action> actions = new ArrayList<>();
				while (cursor < words.size()) {
					if (actions.isEmpty()) {
						Call call = parseCall(words.get(cursor), "action");
						actions.add(parseAction(call));
						cursor++;
					} else {
						expectSeparator(words.get(cursor));
						cursor++;
						if (cursor >= words.size()) {
							throw new DslParseException("'+' must be followed by an action");
						}
						Call call = parseCall(words.get(cursor), "action");
						actions.add(parseAction(call));
						cursor++;
					}
				}
				if (conditions.isEmpty()) {
					throw new DslParseException("the trigger needs at least one condition after 'when'");
				}
				Condition.Builder builder = Condition.builder();
				for (Condition condition : conditions) {
					builder = merge(builder, condition);
				}
				if (actions.isEmpty()) {
					throw new DslParseException("the trigger needs at least one action after 'then'");
				}
				Condition merged = builder.build();
				if (merged.isEmpty()) {
					throw new DslParseException("the trigger needs at least one condition after 'when'");
				}
				return new Statement.Trigger(merged, actions);
			}
			case "start" -> {
				List<Action> actions = new ArrayList<>();
				while (cursor < words.size()) {
					if (!actions.isEmpty()) {
						expectSeparator(words.get(cursor));
						cursor++;
						if (cursor >= words.size()) {
							throw new DslParseException("'+' must be followed by an action");
						}
					}
					Call call = parseCall(words.get(cursor), "action");
					actions.add(parseAction(call));
					cursor++;
				}
				if (actions.isEmpty()) {
					throw new DslParseException("'adventure start' needs at least one action");
				}
				return new Statement.StartActions(actions);
			}
			default -> throw new DslParseException(
					"'" + kind + "' is not 'trigger' or 'start' (expected: adventure trigger ... or adventure start ...)");
		}
	}

	// --- tokenizing -----------------------------------------------------------

	/**
	 * Splits the statement into words at whitespace outside parentheses, so
	 * spaces inside {@code (...)} stay part of the word (coordinates, block
	 * states, message text). A leading {@code /} is tolerated for pasted
	 * commands.
	 */
	static List<String> tokenize(String command) {
		List<String> words = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		int depth = 0;
		for (int i = 0; i < command.length(); i++) {
			char c = command.charAt(i);
			if (c == '(') {
				depth++;
			} else if (c == ')') {
				depth = Math.max(0, depth - 1);
			}
			if (Character.isWhitespace(c) && depth == 0) {
				if (!current.isEmpty()) {
					words.add(current.toString());
					current.setLength(0);
				}
			} else {
				current.append(c);
			}
		}
		if (!current.isEmpty()) {
			words.add(current.toString());
		}
		return words;
	}

	private static void expectKeyword(List<String> words, int cursor, String keyword) {
		if (cursor >= words.size()) {
			throw new DslParseException("'" + keyword + "' is missing");
		}
		String word = words.get(cursor).toLowerCase(Locale.ROOT);
		if (!word.equals(keyword)) {
			throw new DslParseException("expected '" + keyword + "' but found '" + words.get(cursor) + "'");
		}
	}

	private static void expectSeparator(String word) {
		if (!word.equals("+")) {
			throw new DslParseException("actions are chained with '+', found '" + word + "'");
		}
	}

	private record Call(String name, List<String> args) {
	}

	/** Parses one {@code name(arg,arg)} call; the whole word must be the call. */
	private static Call parseCall(String word, String what) {
		int open = word.indexOf('(');
		if (open < 0 || !word.endsWith(")")) {
			throw new DslParseException("the " + what + " '" + word
					+ "' is not a name(arguments) call — e.g. block.mined(10 4 2)");
		}
		String name = word.substring(0, open).trim().toLowerCase(Locale.ROOT);
		if (name.isEmpty()) {
			throw new DslParseException("the " + what + " '" + word + "' has no name before '('");
		}
		List<String> args = splitArgs(word.substring(open + 1, word.length() - 1));
		return new Call(name, args);
	}

	/** Splits call arguments at top-level commas (commas inside [] or () stay). */
	static List<String> splitArgs(String body) {
		List<String> args = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		int depth = 0;
		for (int i = 0; i < body.length(); i++) {
			char c = body.charAt(i);
			if (c == '[' || c == '(') {
				depth++;
			} else if (c == ']' || c == ')') {
				depth = Math.max(0, depth - 1);
			}
			if (c == ',' && depth == 0) {
				args.add(current.toString().trim());
				current.setLength(0);
			} else {
				current.append(c);
			}
		}
		if (!current.isEmpty() || !args.isEmpty()) {
			args.add(current.toString().trim());
		}
		return args.stream().filter(arg -> !arg.isEmpty()).toList();
	}

	// --- conditions -----------------------------------------------------------

	private static Condition parseCondition(Call call) {
		try {
			switch (call.name()) {
				case "block.mined":
					return Condition.builder().blockMined(expectPos(call, 0)).build();
				case "block.placed":
					return Condition.builder().blockPlaced(expectPos(call, 0)).build();
				case "block.used":
					return Condition.builder().blockUsed(expectPos(call, 0)).build();
				case "block.removed":
					return Condition.builder().blockRemoved(expectPos(call, 0)).build();
				case "block.replaced":
					return Condition.builder().blockReplaced(expectPos(call, 0), expectBlock(call, 1)).build();
				case "block.is":
					return Condition.builder().blockCell(expectPos(call, 0), expectBlock(call, 1)).build();
				case "mobs.cleared":
					if (call.args().isEmpty()) {
						return Condition.builder().mobsCleared().build();
					}
					return Condition.builder()
							.mobsClearedArea(expectPos(call, 0), expectPos(call, 1)).build();
				case "mob.killed":
					return Condition.builder().mobKilled(expectArg(call, 0, "the mob UUID")).build();
				case "chest.found":
					expectNoArgs(call);
					return Condition.builder().chestFound().build();
				default:
					throw new DslParseException("unknown condition '" + call.name()
							+ "' (known: block.mined, block.placed, block.used, block.removed, "
							+ "block.replaced, block.is, mobs.cleared, mob.killed, chest.found)");
			}
		} catch (IllegalArgumentException e) {
			throw e instanceof DslParseException ? (DslParseException) e
					: new DslParseException("in " + call.name() + "(...): " + e.getMessage());
		}
	}

	/** Folds a parsed condition into a builder (the DSL merges ANDed conditions). */
	private static Condition.Builder merge(Condition.Builder builder, Condition part) {
		part.blockCells().forEach(cell -> builder.blockCell(cell.pos(), cell.is()));
		part.blockMined().forEach(builder::blockMined);
		part.blockPlaced().forEach(builder::blockPlaced);
		part.blockUsed().forEach(builder::blockUsed);
		part.blockRemoved().forEach(builder::blockRemoved);
		part.blockReplaced().forEach(r -> builder.blockReplaced(r.pos(), r.with()));
		part.mobKilled().forEach(builder::mobKilled);
		if (part.mobsCleared() != null) {
			builder.mobsCleared();
		}
		if (part.mobsClearedArea() != null) {
			builder.mobsClearedArea(part.mobsClearedArea().from(), part.mobsClearedArea().to());
		}
		if (part.chestFound() != null) {
			builder.chestFound();
		}
		return builder;
	}

	// --- actions --------------------------------------------------------------

	private static Action parseAction(Call call) {
		try {
			switch (call.name()) {
				case "chest.appear":
					expectNoArgs(call);
					return Action.chest();
				case "block.set":
					return Action.setBlock(expectPos(call, 0), expectBlock(call, 1));
				case "block.remove":
					return Action.removeBlock(expectPos(call, 0));
				case "mob.spawn": {
					String mobType = expectArg(call, 0, "the mob entity id, e.g. minecraft:zombie");
					Pos pos = expectPos(call, 1);
					int count = 1;
					if (call.args().size() > 2) {
						try {
							count = Integer.parseInt(expectArg(call, 2, "the spawn count"));
						} catch (NumberFormatException e) {
							throw new DslParseException("the spawn count '"
									+ call.args().get(2) + "' is not a whole number");
						}
					}
					return Action.spawnMob(mobType, pos, count);
				}
				case "sound.play": {
					String sound = expectArg(call, 0, "the sound id, e.g. minecraft:block.note_block.pling");
					if (call.args().size() > 1) {
						return Action.playSound(sound, expectPos(call, 1), 1.0F, 1.0F);
					}
					return Action.playSound(sound, null, 1.0F, 1.0F);
				}
				case "message.show":
					return Action.message(expectArg(call, 0, "the message text"));
				default:
					throw new DslParseException("unknown action '" + call.name()
							+ "' (known: chest.appear, block.set, block.remove, mob.spawn, "
							+ "sound.play, message.show)");
			}
		} catch (IllegalArgumentException e) {
			throw e instanceof DslParseException ? (DslParseException) e
					: new DslParseException("in " + call.name() + "(...): " + e.getMessage());
		}
	}

	// --- argument helpers -----------------------------------------------------

	private static Pos expectPos(Call call, int index) {
		String what = call.name() + "(...) argument " + (index + 1) + " (x y z)";
		return Pos.parse(expectArg(call, index, what));
	}

	private static BlockSpec expectBlock(Call call, int index) {
		return BlockSpec.parse(expectArg(call, index, call.name() + "(...) argument "
				+ (index + 1) + " (a block id like minecraft:cobblestone)"));
	}

	private static String expectArg(Call call, int index, String what) {
		if (index >= call.args().size()) {
			throw new DslParseException("missing " + what);
		}
		return call.args().get(index);
	}

	private static void expectNoArgs(Call call) {
		if (!call.args().isEmpty()) {
			throw new DslParseException(call.name() + "(...) takes no arguments, found " + call.args().get(0));
		}
	}
}
