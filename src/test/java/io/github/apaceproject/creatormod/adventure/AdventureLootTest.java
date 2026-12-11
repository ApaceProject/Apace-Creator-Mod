package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The rolling logic behind the adventure chest: every entry drops
 * independently with its chance, in a uniformly random count between its
 * floor and ceiling. Pure and deterministic per seed (java.util.Random is
 * specified by the JDK). The registry-backed stack building
 * ({@code AdventureLoot.stacks}) stays world-side.
 */
class AdventureLootTest {
	@Test
	void emptyEntriesRollNothing() {
		assertTrue(AdventureLoot.roll(List.of(), new Random(1)).isEmpty(),
				"no entries authored — the caller falls back to the rarity table");
	}

	@Test
	void hundredPercentEntriesAlwaysDrop() {
		List<LootEntry> table = List.of(
				LootEntry.constant("minecraft:apple", 100, 3),
				LootEntry.random("minecraft:gold_nugget", 100, 2, 5));
		for (long seed = 0; seed < 200; seed++) {
			List<AdventureLoot.Rolled> rolled = AdventureLoot.roll(table, new Random(seed));
			assertEquals(2, rolled.size(), "both 100% entries drop (seed " + seed + ")");
			assertEquals("minecraft:apple", rolled.get(0).item());
			assertEquals(3, rolled.get(0).count(), "constant counts never vary");
			assertEquals("minecraft:gold_nugget", rolled.get(1).item());
			int count = rolled.get(1).count();
			assertTrue(count >= 2 && count <= 5, "random count stays in 2..5, was " + count);
		}
	}

	@Test
	void lowChanceEntriesSometimesMiss() {
		List<LootEntry> table = List.of(LootEntry.constant("minecraft:diamond", 1, 1));
		int drops = 0;
		for (long seed = 0; seed < 1000; seed++) {
			drops += AdventureLoot.roll(table, new Random(seed)).size();
		}
		assertTrue(drops > 0 && drops < 1000,
				"a 1% entry hits sometimes and misses sometimes, hit " + drops + "/1000 times");
	}

	@Test
	void everyRarityTableKeepsAGuaranteedDrop() {
		for (Rarity rarity : Rarity.values()) {
			assertTrue(AdventureLoot.TABLES.get(rarity).stream().anyMatch(entry -> entry.chance() == 100),
					rarity.id() + " keeps a 100% entry — a revealed chest is never empty");
			for (LootEntry entry : AdventureLoot.TABLES.get(rarity)) {
				assertTrue(entry.minCount() >= 1 && entry.maxCount() <= 64);
			}
		}
	}

	@Test
	void rollIsDeterministicPerSeed() {
		List<LootEntry> table = List.of(
				LootEntry.random("minecraft:apple", 50, 1, 4),
				LootEntry.random("minecraft:bone", 30, 1, 2));
		assertEquals(AdventureLoot.roll(table, new Random(42)), AdventureLoot.roll(table, new Random(42)));
	}
}
