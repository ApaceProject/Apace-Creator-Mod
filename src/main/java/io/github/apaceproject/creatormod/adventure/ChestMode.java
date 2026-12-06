package io.github.apaceproject.creatormod.adventure;

/**
 * When the adventure chest can be found — the two forms Minecraft Earth
 * adventures used (see docs/adventures.md for the research):
 * <ul>
 *   <li>{@code from_start} — the chest is in the plate from the start; players
 *       dig and search until they uncover it.</li>
 *   <li>{@code after_trigger} — the cover block hides the chest until a trigger
 *       rule fires (a lever, all monsters defeated, ...).</li>
 * </ul>
 */
public enum ChestMode {
	FROM_START("from_start"),
	AFTER_TRIGGER("after_trigger");

	private final String id;

	ChestMode(String id) {
		this.id = id;
	}

	/** The JSON/DSL id. */
	public String id() {
		return this.id;
	}

	/** Parses the JSON/DSL id; the error message names the valid values. */
	public static ChestMode parse(String id) {
		for (ChestMode mode : values()) {
			if (mode.id.equalsIgnoreCase(id)) {
				return mode;
			}
		}
		throw new IllegalArgumentException(
				"'" + id + "' is not a chest mode (from_start or after_trigger)");
	}
}
