package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AdventureDslTest {
	@Test
	void parsesTheProposedExample() {
		AdventureDsl.Statement statement = AdventureDsl.parse(
				"adventure trigger when block.mined(10 4 2) then chest.appear() + sound.play(minecraft:block.note_block.pling)");
		AdventureDsl.Statement.Trigger trigger = assertInstanceOf(AdventureDsl.Statement.Trigger.class, statement);
		assertEquals(1, trigger.when().blockMined().size());
		assertEquals(new Pos(10, 4, 2), trigger.when().blockMined().get(0));
		assertEquals(2, trigger.actions().size());
		assertEquals(Action.Type.CHEST, trigger.actions().get(0).type());
		assertEquals("minecraft:block.note_block.pling", trigger.actions().get(1).sound());
	}

	@Test
	void parsesNegativeCoordinatesAndBlockStates() {
		AdventureDsl.Statement statement = AdventureDsl.parse(
				"adventure trigger when block.is(-3 -6 -3, minecraft:lever[powered=true]) then chest.appear()");
		AdventureDsl.Statement.Trigger trigger = assertInstanceOf(AdventureDsl.Statement.Trigger.class, statement);
		assertEquals("minecraft:lever[powered=true]",
				trigger.when().blockCells().get(0).is().toString());
		assertEquals(new Pos(-3, -6, -3), trigger.when().blockCells().get(0).pos());
	}

	@Test
	void mergesAndConditions() {
		AdventureDsl.Statement statement = AdventureDsl.parse(
				"adventure trigger when block.is(0 10 0, minecraft:lever[powered=true]) "
						+ "and mobs.cleared() then chest.appear()");
		AdventureDsl.Statement.Trigger trigger = assertInstanceOf(AdventureDsl.Statement.Trigger.class, statement);
		assertEquals(true, trigger.when().mobsCleared());
		assertEquals(1, trigger.when().blockCells().size());
	}

	@Test
	void parsesEveryCondition() {
		AdventureDsl.Statement.Trigger trigger = (AdventureDsl.Statement.Trigger) AdventureDsl.parse(
				"adventure trigger when block.used(1 2 3) "
						+ "and block.placed(4 5 6) "
						+ "and block.removed(7 8 9) "
						+ "and block.replaced(10 11 12, minecraft:oak_stairs[facing=east,half=top]) "
						+ "and mobs.cleared(-16 -64 -16, 16 320 16) "
						+ "and mob.killed(123e4567-e89b-12d3-a456-426614174000) "
						+ "and chest.found() "
						+ "and player.joined() then chest.appear()");
		assertEquals(new Pos(1, 2, 3), trigger.when().blockUsed().get(0));
		assertEquals(new Pos(4, 5, 6), trigger.when().blockPlaced().get(0));
		assertEquals(new Pos(7, 8, 9), trigger.when().blockRemoved().get(0));
		assertEquals("minecraft:oak_stairs[facing=east,half=top]",
				trigger.when().blockReplaced().get(0).with().toString());
		assertEquals(new Pos(-16, -64, -16), trigger.when().mobsClearedArea().from());
		assertEquals(new Pos(16, 320, 16), trigger.when().mobsClearedArea().to());
		assertEquals("123e4567-e89b-12d3-a456-426614174000", trigger.when().mobKilled().get(0));
		assertEquals(true, trigger.when().chestFound());
		assertEquals(true, trigger.when().playerJoined());
	}

	@Test
	void parsesEveryAction() {
		AdventureDsl.Statement.Trigger trigger = (AdventureDsl.Statement.Trigger) AdventureDsl.parse(
				"adventure trigger when mobs.cleared() then chest.appear()"
						+ " + block.set(1 2 3, minecraft:oak_planks[axis=x])"
						+ " + block.remove(4 5 6)"
						+ " + mob.spawn(minecraft:zombie, 7 8 9, 3)"
						+ " + sound.play(minecraft:block.note_block.pling, 10 11 12)"
						+ " + message.show(The cellar door creaks open...)");
		assertEquals(6, trigger.actions().size());
		assertEquals(Action.Type.SET_BLOCK, trigger.actions().get(1).type());
		assertEquals("minecraft:oak_planks[axis=x]", trigger.actions().get(1).block().toString());
		assertEquals(Action.Type.REMOVE_BLOCK, trigger.actions().get(2).type());
		assertEquals("minecraft:zombie", trigger.actions().get(3).mobType());
		assertEquals(3, trigger.actions().get(3).count());
		assertEquals(new Pos(10, 11, 12), trigger.actions().get(4).pos());
		assertEquals("The cellar door creaks open...", trigger.actions().get(5).text());
	}

	@Test
	void parsesPlayerJoined() {
		AdventureDsl.Statement statement = AdventureDsl.parse(
				"adventure trigger when player.joined() then message.show(Welcome to my adventure!)");
		AdventureDsl.Statement.Trigger trigger = assertInstanceOf(AdventureDsl.Statement.Trigger.class, statement);
		assertEquals(true, trigger.when().playerJoined());
		assertEquals(1, trigger.actions().size());
		assertEquals(Action.Type.MESSAGE, trigger.actions().get(0).type());
		assertEquals("Welcome to my adventure!", trigger.actions().get(0).text());
	}

	@Test
	void toleratesLeadingSlashAndKeywordCase() {
		AdventureDsl.Statement statement = AdventureDsl.parse(
				"/Adventure TRIGGER When chest.found() THEN Chest.Appear()");
		assertTrue(statement instanceof AdventureDsl.Statement.Trigger);
	}

	@Test
	void rejectsMalformedStatementsWithReadableReasons() {
		assertThrows(AdventureDsl.DslParseException.class, () -> AdventureDsl.parse("give @p diamond"));
		assertThrows(AdventureDsl.DslParseException.class, () -> AdventureDsl.parse("adventure"));
		assertThrows(AdventureDsl.DslParseException.class, () -> AdventureDsl.parse("adventure boom"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger then chest.appear()"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger when mobs.cleared()"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger when mobs.cleared() chest.appear()"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger when mobs.cleared() then chest.appear() message.show(x)"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger when unknown.thing() then chest.appear()"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger when mobs.cleared() then chest.boom()"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger when block.mined(1 2) then chest.appear()"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure trigger when block.mined(1 2 3) then block.set(4 5 6)"));
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure start"));
		// The start-message DSL is gone: 'start' is not a statement anymore — a
		// welcome message is an ordinary player.joined() rule.
		assertThrows(AdventureDsl.DslParseException.class,
				() -> AdventureDsl.parse("adventure start message.show(Beware the cellar.)"));
	}
}
