package io.github.apaceproject.creatormod.adventure;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Reads and writes the {@code adventure.json} entry of an Apace buildplate.
 *
 * <p>The wire format mirrors the Minecraft-Earth-style shape the Apace
 * ecosystem uses — one object per action keyed by the action name
 * ({@code {"chest": {}}}), trigger conditions as flat keys inside
 * {@code when} that all hold at once. Readers reject malformed input with a
 * human-readable {@link IllegalArgumentException} (they never throw raw Gson
 * exceptions) and tolerate unknown keys, so newer formats degrade instead of
 * failing the import.
 */
public final class AdventureJson {
	/** The ZIP entry name inside a {@code .buildplate}. */
	public static final String ZIP_ENTRY = "adventure.json";

	private AdventureJson() {
	}

	/** Serializes the spec (compact, fixed key order). */
	public static String write(AdventureSpec spec) {
		JsonObject root = new JsonObject();
		root.addProperty("format", AdventureSpec.FORMAT);
		root.addProperty("template", spec.template());
		root.addProperty("name", spec.name());
		if (spec.author() != null) {
			root.addProperty("author", spec.author());
		}
		root.addProperty("rarity", spec.rarity().id());
		if (spec.chest() != null) {
			JsonObject chest = new JsonObject();
			chest.add("pos", posJson(spec.chest().pos()));
			// carrier/cover are optional on the wire: they are only written
			// when they override the default (plain cobblestone).
			if (!ChestSpec.DEFAULT_BLOCK.equals(spec.chest().carrier().toString())) {
				chest.addProperty("carrier", spec.chest().carrier().toString());
			}
			if (!ChestSpec.DEFAULT_BLOCK.equals(spec.chest().cover().toString())) {
				chest.addProperty("cover", spec.chest().cover().toString());
			}
			root.add("chest", chest);
		}
		root.add("start", actionsJson(spec.start()));
		root.add("rules", rulesJson(spec.rules()));
		return root.toString();
	}

	/**
	 * Parses and validates one adventure JSON document.
	 *
	 * @throws IllegalArgumentException with a human-readable reason on any
	 *                                  structural or value error
	 */
	public static AdventureSpec parse(String json) {
		JsonObject root;
		try {
			JsonElement element = JsonParser.parseString(json);
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("adventure JSON is not an object");
			}
			root = element.getAsJsonObject();
		} catch (JsonParseException e) {
			throw new IllegalArgumentException("adventure JSON is malformed: " + e.getMessage(), e);
		}
		requireInt(root, "format");
		if (root.get("format").getAsInt() != AdventureSpec.FORMAT) {
			throw new IllegalArgumentException("unsupported adventure format "
					+ root.get("format").getAsInt() + " (expected " + AdventureSpec.FORMAT + ")");
		}
		String template = requireString(root, "template");
		String name = requireString(root, "name");
		String author = optionalString(root, "author");
		Rarity rarity = Rarity.parse(requireString(root, "rarity"));
		ChestSpec chest = null;
		if (root.has("chest") && !root.get("chest").isJsonNull()) {
			JsonObject chestJson = expectObject(root, "chest");
			Pos pos = parsePos(chestJson.get("pos"), "chest.pos");
			// carrier/cover are optional (absent → the default block); a
			// legacy "mode" key is tolerated and ignored.
			chest = ChestSpec.parse(pos,
					optionalString(chestJson, "chest", "carrier"),
					optionalString(chestJson, "chest", "cover"));
		}
		List<Action> start = new ArrayList<>();
		if (rootHas(root, "start") && root.get("start").isJsonArray()) {
			start = parseActions(root.get("start").getAsJsonArray(), "start");
		}
		List<Rule> rules = new ArrayList<>();
		if (rootHas(root, "rules") && root.get("rules").isJsonArray()) {
			int index = 0;
			for (JsonElement ruleElement : root.get("rules").getAsJsonArray()) {
				if (!ruleElement.isJsonObject()) {
					throw new IllegalArgumentException("rules[" + index + "] is not an object");
				}
				JsonObject ruleJson = ruleElement.getAsJsonObject();
				String id = ruleJson.has("id") ? ruleJson.get("id").getAsString() : "rule-" + index;
				Condition when = parseWhen(ruleJson.get("when"), "rules[" + index + "].when");
				if (!ruleJson.has("then") || !ruleJson.get("then").isJsonArray()) {
					throw new IllegalArgumentException("rules[" + index + "] is missing its 'then' action list");
				}
				List<Action> then = parseActions(ruleJson.get("then").getAsJsonArray(), "rules[" + index + "].then");
				try {
					rules.add(new Rule(id, when, then));
				} catch (IllegalArgumentException e) {
					throw new IllegalArgumentException(e.getMessage(), e);
				}
				index++;
			}
		}
		try {
			return new AdventureSpec(AdventureSpec.FORMAT, template, name, author, rarity, chest, start, rules);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException(e.getMessage(), e);
		}
	}

	// --- when -----------------------------------------------------------------

	private static Condition parseWhen(@Nullable JsonElement element, String where) {
		if (element == null || element.isJsonNull()) {
			throw new IllegalArgumentException(where + " is missing");
		}
		if (!element.isJsonObject()) {
			throw new IllegalArgumentException(where + " is not an object");
		}
		JsonObject when = element.getAsJsonObject();
		Condition.Builder builder = Condition.builder();
		if (when.has("blocks")) {
			if (!when.get("blocks").isJsonObject()) {
				throw new IllegalArgumentException(where + ".blocks is not an object");
			}
			JsonObject blocks = when.get("blocks").getAsJsonObject();
			if (blocks.has("cells")) {
				if (!blocks.get("cells").isJsonArray()) {
					throw new IllegalArgumentException(where + ".blocks.cells is not an array");
				}
				int index = 0;
				for (JsonElement cellElement : blocks.get("cells").getAsJsonArray()) {
					if (!cellElement.isJsonObject()) {
						throw new IllegalArgumentException(where + ".blocks.cells[" + index + "] is not an object");
					}
					JsonObject cell = cellElement.getAsJsonObject();
					Pos pos = parsePos(cell.get("pos"), where + ".blocks.cells[" + index + "].pos");
					builder.blockCell(pos, BlockSpec.parse(
							expectString(cell, where + ".blocks.cells[" + index + "]", "is")));
					index++;
				}
			}
		}
		for (String key : new String[]{"blockMined", "blockPlaced", "blockUsed", "blockRemoved"}) {
			for (Pos pos : parsePosList(when, key)) {
				switch (key) {
					case "blockMined" -> builder.blockMined(pos);
					case "blockPlaced" -> builder.blockPlaced(pos);
					case "blockUsed" -> builder.blockUsed(pos);
					default -> builder.blockRemoved(pos);
				}
			}
		}
		if (when.has("blockReplaced")) {
			if (!when.get("blockReplaced").isJsonArray()) {
				throw new IllegalArgumentException(where + ".blockReplaced is not an array");
			}
			int index = 0;
			for (JsonElement element2 : when.get("blockReplaced").getAsJsonArray()) {
				if (!element2.isJsonObject()) {
					throw new IllegalArgumentException(where + ".blockReplaced[" + index + "] is not an object");
				}
				JsonObject replacement = element2.getAsJsonObject();
				Pos pos = parsePos(replacement.get("pos"), where + ".blockReplaced[" + index + "].pos");
				builder.blockReplaced(pos, BlockSpec.parse(
						expectString(replacement, where + ".blockReplaced[" + index + "]", "with")));
				index++;
			}
		}
		if (when.has("mobKilled")) {
			if (!when.get("mobKilled").isJsonArray()) {
				throw new IllegalArgumentException(where + ".mobKilled is not an array");
			}
			for (JsonElement mob : when.get("mobKilled").getAsJsonArray()) {
				if (!mob.isJsonPrimitive() || !mob.getAsJsonPrimitive().isString()) {
					throw new IllegalArgumentException(where + ".mobKilled must hold mob UUID strings");
				}
				builder.mobKilled(mob.getAsString());
			}
		}
		if (when.has("mobsCleared") && when.get("mobsCleared").isJsonPrimitive()) {
			builder.mobsCleared();
		}
		if (when.has("mobsClearedArea")) {
			if (!when.get("mobsClearedArea").isJsonObject()) {
				throw new IllegalArgumentException(where + ".mobsClearedArea is not an object");
			}
			JsonObject area = when.get("mobsClearedArea").getAsJsonObject();
			builder.mobsClearedArea(
					parsePos(area.get("from"), where + ".mobsClearedArea.from"),
					parsePos(area.get("to"), where + ".mobsClearedArea.to"));
		}
		if (when.has("chestFound") && when.get("chestFound").isJsonPrimitive()) {
			builder.chestFound();
		}
		Condition condition = builder.build();
		if (condition.isEmpty()) {
			throw new IllegalArgumentException(where + " has no conditions");
		}
		return condition;
	}

	private static List<Pos> parsePosList(JsonObject when, String key) {
		List<Pos> positions = new ArrayList<>();
		if (when.has(key)) {
			if (!when.get(key).isJsonArray()) {
				throw new IllegalArgumentException("when." + key + " is not an array");
			}
			int index = 0;
			for (JsonElement element : when.get(key).getAsJsonArray()) {
				positions.add(parsePos(element, "when." + key + "[" + index + "]"));
				index++;
			}
		}
		return positions;
	}

	private static JsonArray rulesJson(List<Rule> rules) {
		JsonArray array = new JsonArray();
		for (Rule rule : rules) {
			JsonObject ruleJson = new JsonObject();
			ruleJson.addProperty("id", rule.id());
			ruleJson.add("when", whenJson(rule.when()));
			ruleJson.add("then", actionsJson(rule.then()));
			array.add(ruleJson);
		}
		return array;
	}

	private static JsonObject whenJson(Condition condition) {
		JsonObject when = new JsonObject();
		if (!condition.blockCells().isEmpty()) {
			JsonObject blocks = new JsonObject();
			JsonArray cells = new JsonArray();
			for (Condition.Cell cell : condition.blockCells()) {
				JsonObject cellJson = new JsonObject();
				cellJson.add("pos", posJson(cell.pos()));
				cellJson.addProperty("is", cell.is().toString());
				cells.add(cellJson);
			}
			blocks.add("cells", cells);
			when.add("blocks", blocks);
		}
		if (!condition.blockMined().isEmpty()) {
			when.add("blockMined", posListJson(condition.blockMined()));
		}
		if (!condition.blockPlaced().isEmpty()) {
			when.add("blockPlaced", posListJson(condition.blockPlaced()));
		}
		if (!condition.blockUsed().isEmpty()) {
			when.add("blockUsed", posListJson(condition.blockUsed()));
		}
		if (!condition.blockRemoved().isEmpty()) {
			when.add("blockRemoved", posListJson(condition.blockRemoved()));
		}
		if (!condition.blockReplaced().isEmpty()) {
			JsonArray replacements = new JsonArray();
			for (Condition.Replacement replacement : condition.blockReplaced()) {
				JsonObject replacementJson = new JsonObject();
				replacementJson.add("pos", posJson(replacement.pos()));
				replacementJson.addProperty("with", replacement.with().toString());
				replacements.add(replacementJson);
			}
			when.add("blockReplaced", replacements);
		}
		if (!condition.mobKilled().isEmpty()) {
			JsonArray mobs = new JsonArray();
			condition.mobKilled().forEach(mobs::add);
			when.add("mobKilled", mobs);
		}
		if (condition.mobsCleared() != null) {
			when.addProperty("mobsCleared", true);
		}
		if (condition.mobsClearedArea() != null) {
			JsonObject area = new JsonObject();
			area.add("from", posJson(condition.mobsClearedArea().from()));
			area.add("to", posJson(condition.mobsClearedArea().to()));
			when.add("mobsClearedArea", area);
		}
		if (condition.chestFound() != null) {
			when.addProperty("chestFound", true);
		}
		return when;
	}

	private static JsonArray posListJson(List<Pos> positions) {
		JsonArray array = new JsonArray();
		for (Pos pos : positions) {
			array.add(posJson(pos));
		}
		return array;
	}

	// --- actions --------------------------------------------------------------

	private static JsonArray actionsJson(List<Action> actions) {
		JsonArray array = new JsonArray();
		for (Action action : actions) {
			JsonObject object = new JsonObject();
			JsonObject body = new JsonObject();
			switch (action.type()) {
				case CHEST -> { }
				case SET_BLOCK -> {
					body.add("pos", posJson(action.pos()));
					body.addProperty("block", action.block().toString());
				}
				case REMOVE_BLOCK -> body.add("pos", posJson(action.pos()));
				case SPAWN_MOB -> {
					body.addProperty("type", action.mobType());
					body.add("pos", posJson(action.pos()));
					body.addProperty("count", action.count());
				}
				case PLAY_SOUND -> {
					body.addProperty("sound", action.sound());
					if (action.pos() != null) {
						body.add("pos", posJson(action.pos()));
					}
					body.addProperty("volume", action.volume());
					body.addProperty("pitch", action.pitch());
				}
				case MESSAGE -> body.addProperty("text", action.text());
			}
			object.add(action.type().id(), body);
			array.add(object);
		}
		return array;
	}

	private static List<Action> parseActions(JsonArray array, String where) {
		List<Action> actions = new ArrayList<>();
		int index = 0;
		for (JsonElement element : array) {
			if (!element.isJsonObject() || element.getAsJsonObject().size() != 1) {
				throw new IllegalArgumentException(where + "[" + index
						+ "] must be exactly one object keyed by the action name, e.g. {\"chest\": {}}");
			}
			JsonObject entry = element.getAsJsonObject();
			String name = entry.keySet().iterator().next();
			JsonObject body = new JsonObject();
			if (entry.get(name).isJsonObject()) {
				body = entry.get(name).getAsJsonObject();
			}
			actions.add(parseAction(Action.Type.parse(name), body, where + "[" + index + "]"));
			index++;
		}
		return actions;
	}

	private static Action parseAction(Action.Type type, JsonObject body, String where) {
		switch (type) {
			case CHEST:
				return Action.chest();
			case SET_BLOCK:
				return Action.setBlock(
						parsePos(body.get("pos"), where + ".pos"),
						BlockSpec.parse(expectString(body, where, "block")));
			case REMOVE_BLOCK:
				return Action.removeBlock(parsePos(body.get("pos"), where + ".pos"));
			case SPAWN_MOB: {
				Pos pos = parsePos(body.get("pos"), where + ".pos");
				int count = body.has("count") && body.get("count").isJsonPrimitive()
						? body.get("count").getAsInt() : 1;
				return Action.spawnMob(expectString(body, where, "type"), pos, count);
			}
			case PLAY_SOUND: {
				String sound = expectString(body, where, "sound");
				Pos pos = body.has("pos") && !body.get("pos").isJsonNull()
						? parsePos(body.get("pos"), where + ".pos") : null;
				float volume = body.has("volume") && body.get("volume").isJsonPrimitive()
						? body.get("volume").getAsFloat() : 1.0F;
				float pitch = body.has("pitch") && body.get("pitch").isJsonPrimitive()
						? body.get("pitch").getAsFloat() : 1.0F;
				return Action.playSound(sound, pos, volume, pitch);
			}
			case MESSAGE:
			default:
				return Action.message(expectString(body, where, "text"));
		}
	}

	// --- primitives -----------------------------------------------------------

	private static JsonArray posJson(Pos pos) {
		JsonArray array = new JsonArray();
		array.add(pos.x());
		array.add(pos.y());
		array.add(pos.z());
		return array;
	}

	private static Pos parsePos(@Nullable JsonElement element, String where) {
		if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() != 3) {
			throw new IllegalArgumentException(where + " must be [x, y, z]");
		}
		int[] coordinates = new int[3];
		for (int i = 0; i < 3; i++) {
			JsonElement coordinate = element.getAsJsonArray().get(i);
			if (!(coordinate instanceof JsonPrimitive primitive) || !primitive.isNumber()) {
				throw new IllegalArgumentException(where + " must be [x, y, z] integers");
			}
			try {
				coordinates[i] = primitive.getAsInt();
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException(where + " must be [x, y, z] integers", e);
			}
		}
		return new Pos(coordinates[0], coordinates[1], coordinates[2]);
	}

	private static boolean rootHas(JsonObject root, String key) {
		return root.has(key) && !root.get(key).isJsonNull();
	}

	private static String requireString(JsonObject root, String key) {
		return expectString(root, "", key);
	}

	private static String expectString(JsonObject root, String where, String key) {
		String location = where.isEmpty() ? key : where + "." + key;
		if (!root.has(key) || !root.get(key).isJsonPrimitive()
				|| !root.get(key).getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException(location + " is missing or not a string");
		}
		return root.get(key).getAsString();
	}

	private static @Nullable String optionalString(JsonObject root, String key) {
		return root.has(key) && root.get(key).isJsonPrimitive() && root.get(key).getAsJsonPrimitive().isString()
				? root.get(key).getAsString() : null;
	}

	/** The optional string at {@code where.key}, or null when absent (or not a string). */
	private static @Nullable String optionalString(JsonObject root, String where, String key) {
		return rootHas(root, key) && root.get(key).isJsonPrimitive() && root.get(key).getAsJsonPrimitive().isString()
				? root.get(key).getAsString() : null;
	}

	private static JsonObject expectObject(JsonObject root, String key) {
		if (!root.has(key) || !root.get(key).isJsonObject()) {
			throw new IllegalArgumentException(key + " is missing or not an object");
		}
		return root.get(key).getAsJsonObject();
	}

	private static void requireInt(JsonObject root, String key) {
		if (!root.has(key) || !(root.get(key) instanceof JsonPrimitive primitive) || !primitive.isNumber()) {
			throw new IllegalArgumentException(key + " is missing or not a number");
		}
		try {
			primitive.getAsInt();
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException(key + " is not an integer", e);
		}
	}
}
