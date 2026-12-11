package io.github.apaceproject.creatormod.adventure;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/**
 * The adventure chest loot: the {@code /adventure set loot} entries authored
 * for this world, and the rarity default tables (modeled on the Minecraft
 * Earth adventure-chest drops) used when nothing is authored — or when every
 * roll missed.
 *
 * <p>Rolling is a pure function of the entry list and the random source (see
 * {@link #roll}), so the tables and the chance/count logic are unit-testable
 * without a live world; only {@link #stacks} and {@link #forRarity} touch the
 * item registry.
 */
public final class AdventureLoot {
	private AdventureLoot() {
	}

	/**
	 * The rarity default tables — every tier mixes guaranteed drops with
	 * chance-gated ones, so two chests of the same rarity never look the same.
	 * Package-visible: the tests lock in that every tier keeps a 100% entry
	 * (a revealed chest is never empty).
	 */
	static final Map<Rarity, List<LootEntry>> TABLES = Map.of(
			Rarity.COMMON, List.of(
					LootEntry.random("minecraft:torch", 100, 2, 4),
					LootEntry.random("minecraft:apple", 100, 1, 2),
					LootEntry.random("minecraft:bone", 80, 1, 3),
					LootEntry.random("minecraft:wheat_seeds", 60, 1, 3),
					LootEntry.random("minecraft:bread", 50, 1, 2),
					LootEntry.constant("minecraft:wooden_axe", 30, 1),
					LootEntry.random("minecraft:leather", 25, 1, 2)),
			Rarity.UNCOMMON, List.of(
					LootEntry.random("minecraft:cooked_chicken", 100, 1, 3),
					LootEntry.random("minecraft:arrow", 80, 4, 8),
					LootEntry.random("minecraft:string", 70, 1, 3),
					LootEntry.constant("minecraft:bow", 60, 1),
					LootEntry.constant("minecraft:stone_shovel", 50, 1),
					LootEntry.constant("minecraft:bookshelf", 40, 1),
					LootEntry.random("minecraft:iron_ingot", 30, 1, 2)),
			Rarity.RARE, List.of(
					LootEntry.random("minecraft:glowstone_dust", 100, 2, 4),
					LootEntry.random("minecraft:tnt", 65, 1, 2),
					LootEntry.random("minecraft:polished_granite", 60, 1, 4),
					LootEntry.random("minecraft:terracotta", 55, 2, 6),
					LootEntry.constant("minecraft:name_tag", 25, 1),
					LootEntry.constant("minecraft:saddle", 20, 1),
					LootEntry.constant("minecraft:golden_apple", 15, 1)),
			Rarity.EPIC, List.of(
					LootEntry.constant("minecraft:iron_block", 100, 1),
					LootEntry.random("minecraft:golden_apple", 60, 1, 2),
					LootEntry.random("minecraft:emerald", 50, 1, 3),
					LootEntry.random("minecraft:diamond", 35, 1, 2),
					LootEntry.random("minecraft:experience_bottle", 20, 1, 2),
					LootEntry.constant("minecraft:minecart", 30, 1)));

	/** One rolled stack: the item id and the drawn count. */
	public record Rolled(String item, int count) {
	}

	/**
	 * Rolls the entries: each one drops independently with its chance, in a
	 * uniformly random stack size between its floor and ceiling. Empty entries
	 * roll nothing (the caller falls back to the rarity table).
	 */
	public static List<Rolled> roll(List<LootEntry> entries, Random random) {
		List<Rolled> loot = new ArrayList<>();
		for (LootEntry entry : entries) {
			if (random.nextInt(100) < entry.chance()) {
				int count = entry.maxCount() == entry.minCount() ? entry.minCount()
						: entry.minCount() + random.nextInt(entry.maxCount() - entry.minCount() + 1);
				loot.add(new Rolled(entry.item(), count));
			}
		}
		return loot;
	}

	/** The rarity default table, drawn with the given seed. */
	public static List<ItemStack> forRarity(Rarity rarity, long seed) {
		return stacks(roll(TABLES.get(rarity), new Random(seed)));
	}

	/** Turns rolled entries into real item stacks (needs the item registry). */
	public static List<ItemStack> stacks(List<Rolled> rolled) {
		List<ItemStack> stacks = new ArrayList<>();
		for (Rolled entry : rolled) {
			Item item = Registries.ITEM.get(Identifier.tryParse(entry.item()));
			if (item != null) {
				stacks.add(new ItemStack(item, entry.count()));
			}
		}
		return stacks;
	}
}
