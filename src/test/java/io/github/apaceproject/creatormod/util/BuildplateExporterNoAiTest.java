package io.github.apaceproject.creatormod.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.Test;

/**
 * Verifies the exporter's {@code NoAI} safety net: whatever mob NBT the author
 * froze manually, the exported buildplate carries clean AI so mobs move
 * normally in Minecraft Earth after the panel import. (The mod's own freeze is
 * runtime-only and never writes NBT — see {@code MobFreeze}.)
 */
class BuildplateExporterNoAiTest {
	/** Builds one entity chunk NBT like the {@code entities/*.mca} files hold. */
	private static NbtCompound entityChunk(NbtCompound... entities) {
		NbtCompound chunk = new NbtCompound();
		NbtList list = new NbtList();
		for (NbtCompound entity : entities) {
			list.add(entity);
		}
		chunk.put("Entities", list);
		return chunk;
	}

	private static NbtCompound mob(String id, boolean noAi) {
		NbtCompound entity = new NbtCompound();
		entity.putString("id", id);
		entity.putDouble("Health", 20.0D);
		if (noAi) {
			entity.putBoolean("NoAI", true);
		}
		return entity;
	}

	@Test
	void stripsNoAiFromAllEntities() {
		NbtCompound chunk = entityChunk(
				mob("minecraft:zombie", true),
				mob("minecraft:chicken", true),
				mob("minecraft:pig", false));
		assertEquals(2, BuildplateExporter.stripNoAi(chunk));
		assertEquals(3, chunk.getList("Entities", NbtElement.COMPOUND_TYPE).size());
		for (NbtElement element : chunk.getList("Entities", NbtElement.COMPOUND_TYPE)) {
			NbtCompound entity = (NbtCompound) element;
			assertFalse(entity.contains("NoAI"), "NoAI must be gone from " + entity.getString("id"));
			// Untouched neighbours survive.
			assertTrue(entity.contains("Health"));
		}
	}

	@Test
	void leavesCleanMobsAlone() {
		NbtCompound chunk = entityChunk(mob("minecraft:chicken", false), mob("minecraft:sheep", false));
		assertEquals(0, BuildplateExporter.stripNoAi(chunk));
		assertFalse(chunk.getList("Entities", NbtElement.COMPOUND_TYPE).getCompound(0).contains("NoAI"));
	}

	@Test
	void toleratesMissingOrEmptyEntityList() {
		assertEquals(0, BuildplateExporter.stripNoAi(new NbtCompound()));
		assertEquals(0, BuildplateExporter.stripNoAi(entityChunk()));
	}
}
