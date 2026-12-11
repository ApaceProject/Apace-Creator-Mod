package io.github.apaceproject.creatormod.adventure;

import java.util.Objects;

/**
 * One authored loot-table entry ({@code /adventure set loot}): an item that
 * appears in the adventure chest with {@link #chance} percent probability, in a
 * stack of {@link #minCount}..{@link #maxCount} pieces (equal bounds for a
 * constant count).
 *
 * <pre>
 * /adventure set loot minecraft:apple 100 random 1 5    — always an apple, 1–5 of them
 * /adventure set loot minecraft:diamond 10 constant 1    — 10% for exactly one diamond
 * </pre>
 *
 * <p>Entries are per-world authoring state (see {@code AdventureState}); an
 * adventure with no entries — or one whose every roll missed — falls back to
 * the rarity default table (see {@code AdventureLoot}).
 *
 * @param item     the item id, e.g. {@code minecraft:apple}
 * @param chance   the drop chance in percent, 1..100
 * @param minCount the smallest possible stack size, 1..64
 * @param maxCount the largest possible stack size, 1..64
 */
public record LootEntry(String item, int chance, int minCount, int maxCount) {

	public LootEntry {
		Objects.requireNonNull(item, "item");
		if (item.isBlank()) {
			throw new IllegalArgumentException("the loot item id must not be blank");
		}
		if (chance < 1 || chance > 100) {
			throw new IllegalArgumentException("the chance must be a whole percent between 1 and 100");
		}
		if (minCount < 1 || minCount > 64 || maxCount < 1 || maxCount > 64) {
			throw new IllegalArgumentException("the count must be between 1 and 64");
		}
		if (maxCount < minCount) {
			throw new IllegalArgumentException(
					"the count ceiling (" + maxCount + ") must not be below the floor (" + minCount + ")");
		}
	}

	/** An entry with a fixed count ({@code constant}). */
	public static LootEntry constant(String item, int chance, int count) {
		return new LootEntry(item, chance, count, count);
	}

	/** An entry with a random count in {@code floor..ceiling} ({@code random}). */
	public static LootEntry random(String item, int chance, int floor, int ceiling) {
		return new LootEntry(item, chance, floor, ceiling);
	}

	/** One-line chat/NBT-log summary, e.g. {@code minecraft:apple ×1–5 @100%}. */
	public String describe() {
		return this.item + " \u00d7" + this.minCount + (this.maxCount == this.minCount ? "" : "\u2013" + this.maxCount)
				+ " @" + this.chance + "%";
	}
}
