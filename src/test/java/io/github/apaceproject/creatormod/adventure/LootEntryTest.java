package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * The loot-table entry model behind {@code /adventure set loot}: the
 * constant/random factories and their validation (chance in percent, counts
 * in 1..64, ceiling not below floor), plus the one-line summary the chat and
 * {@code /adventure status} print.
 */
class LootEntryTest {
	@Test
	void constantEntriesCarryTheirExactCount() {
		LootEntry entry = LootEntry.constant("minecraft:diamond", 10, 1);
		assertEquals("minecraft:diamond", entry.item());
		assertEquals(10, entry.chance());
		assertEquals(1, entry.minCount());
		assertEquals(1, entry.maxCount());
	}

	@Test
	void randomEntriesKeepFloorAndCeiling() {
		LootEntry entry = LootEntry.random("minecraft:apple", 100, 1, 5);
		assertEquals(1, entry.minCount());
		assertEquals(5, entry.maxCount());
	}

	@Test
	void rejectsOutOfRangeValues() {
		assertThrows(IllegalArgumentException.class, () -> LootEntry.constant("minecraft:apple", 0, 1),
				"chance below 1 percent");
		assertThrows(IllegalArgumentException.class, () -> LootEntry.constant("minecraft:apple", 101, 1),
				"chance above 100 percent");
		assertThrows(IllegalArgumentException.class, () -> LootEntry.random("minecraft:apple", 100, 0, 5),
				"count floor below 1");
		assertThrows(IllegalArgumentException.class, () -> LootEntry.random("minecraft:apple", 100, 1, 65),
				"count ceiling above 64");
		assertThrows(IllegalArgumentException.class, () -> LootEntry.random("minecraft:apple", 100, 5, 2),
				"ceiling below floor");
		assertThrows(IllegalArgumentException.class, () -> LootEntry.constant("", 100, 1),
				"blank item id");
	}

	@Test
	void describeNamesItemCountAndChance() {
		assertEquals("minecraft:apple \u00d71\u20135 @100%",
				LootEntry.random("minecraft:apple", 100, 1, 5).describe());
		assertEquals("minecraft:diamond \u00d71 @10%",
				LootEntry.constant("minecraft:diamond", 10, 1).describe());
	}
}
