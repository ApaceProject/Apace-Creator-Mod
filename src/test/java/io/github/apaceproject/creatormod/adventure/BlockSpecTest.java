package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BlockSpecTest {
	@Test
	void parsesPlainId() {
		BlockSpec spec = BlockSpec.parse("minecraft:cobblestone");
		assertEquals("minecraft:cobblestone", spec.id());
		assertTrue(spec.properties().isEmpty());
	}

	@Test
	void parsesProperties() {
		BlockSpec spec = BlockSpec.parse("minecraft:lever[powered=true]");
		assertEquals("minecraft:lever", spec.id());
		assertEquals("true", spec.properties().get("powered"));
	}

	@Test
	void parsesSeveralProperties() {
		BlockSpec spec = BlockSpec.parse("minecraft:oak_stairs[facing=east,half=top]");
		assertEquals(2, spec.properties().size());
		assertEquals("east", spec.properties().get("facing"));
		assertEquals("top", spec.properties().get("half"));
	}

	@Test
	void matchesSameStateAndSuperSets() {
		BlockSpec spec = BlockSpec.parse("minecraft:lever[powered=true]");
		assertTrue(spec.matches("minecraft:lever[powered=true]"));
		// Real states carry extra non-default properties; a spec only pins what it names.
		assertTrue(spec.matches("minecraft:lever[facing=west,powered=true]"));
		assertFalse(spec.matches("minecraft:lever[powered=false]"));
		assertFalse(spec.matches("minecraft:lever"));
		assertFalse(spec.matches("minecraft:cobblestone"));
	}

	@Test
	void airMatchesPlainAirState() {
		assertTrue(BlockSpec.air().matches("minecraft:air"));
		assertFalse(BlockSpec.air().matches("minecraft:cobblestone"));
	}

	@Test
	void rejectsMalformedSpecs() {
		assertThrows(IllegalArgumentException.class, () -> BlockSpec.parse(""));
		assertThrows(IllegalArgumentException.class, () -> BlockSpec.parse("stone[no-equals]"));
		assertThrows(IllegalArgumentException.class, () -> BlockSpec.parse("stone[powered"));
		assertThrows(IllegalArgumentException.class, () -> BlockSpec.parse("[powered=true]"));
	}
}
