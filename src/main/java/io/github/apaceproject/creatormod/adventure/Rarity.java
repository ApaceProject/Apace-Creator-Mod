package io.github.apaceproject.creatormod.adventure;

/** Adventure rarity, exactly like Minecraft Earth's four adventure tiers. */
public enum Rarity {
	COMMON("common"),
	UNCOMMON("uncommon"),
	RARE("rare"),
	EPIC("epic");

	private final String id;

	Rarity(String id) {
		this.id = id;
	}

	/** The JSON/DSL id ({@code common}, {@code uncommon}, {@code rare}, {@code epic}). */
	public String id() {
		return this.id;
	}

	/** Parses the JSON/DSL id; the error message names the valid values. */
	public static Rarity parse(String id) {
		for (Rarity rarity : values()) {
			if (rarity.id.equalsIgnoreCase(id)) {
				return rarity;
			}
		}
		throw new IllegalArgumentException(
				"'" + id + "' is not a rarity (common, uncommon, rare or epic)");
	}
}
