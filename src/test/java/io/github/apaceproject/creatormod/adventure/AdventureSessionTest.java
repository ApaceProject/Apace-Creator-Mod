package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The playtest engine's evaluation logic against a fake world: rules fire
 * exactly once, latched events stick, live checks track the world, ANDed
 * conditions need every part, and player.joined() latches the first tick
 * anyone is on the plate.
 */
class AdventureSessionTest {
	private static final class FakeWorld implements Condition.WorldProbe {
		final Map<Pos, String> blocks = new HashMap<>();
		int monstersInPlate;
		int monstersInArea;
		int playersOnPlate;

		@Override
		public String blockAt(Pos pos) {
			return this.blocks.getOrDefault(pos, "minecraft:air");
		}

		@Override
		public int monstersInPlate() {
			return this.monstersInPlate;
		}

		@Override
		public int monstersInArea(Pos from, Pos to) {
			return this.monstersInArea;
		}

		@Override
		public int playersOnPlate() {
			return this.playersOnPlate;
		}
	}

	private static final class RecordingExecutor implements AdventureSession.ActionExecutor {
		final List<String> log = new java.util.ArrayList<>();

		@Override
		public void execute(Action action) {
			this.log.add(action.type().id());
		}
	}

	private static AdventureSpec spec(List<Rule> rules) {
		return new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON, null, rules);
	}

	@Test
	void firesRuleOnceWhenLiveConditionHolds() {
		FakeWorld world = new FakeWorld();
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSession session = new AdventureSession(spec(List.of(new Rule("cb_0_10_0",
				Condition.builder().blockCell(new Pos(0, 10, 0), BlockSpec.parse("minecraft:lever[powered=true]")).build(),
				List.of(Action.chest())))), world, executor);

		session.tick();
		assertTrue(executor.log.isEmpty());
		world.blocks.put(new Pos(0, 10, 0), "minecraft:lever[powered=true]");
		session.tick();
		session.tick();
		assertEquals(List.of("chest"), executor.log);
	}

	@Test
	void latchedEventsStick() {
		FakeWorld world = new FakeWorld();
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSession session = new AdventureSession(spec(List.of(new Rule("r",
				Condition.builder().blockMined(new Pos(1, 2, 3)).build(), List.of(Action.chest())))),
				world, executor);
		session.tick();
		assertTrue(executor.log.isEmpty());
		session.noteBlockMined(new Pos(1, 2, 3));
		session.tick();
		session.tick();
		assertEquals(List.of("chest"), executor.log);
	}

	@Test
	void andedConditionsNeedEveryPart() {
		FakeWorld world = new FakeWorld();
		world.monstersInPlate = 2; // monsters alive from the start
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSession session = new AdventureSession(spec(List.of(new Rule("r",
				Condition.builder().blockCell(new Pos(0, 10, 0), BlockSpec.parse("minecraft:lever[powered=true]"))
						.mobsCleared().build(), List.of(Action.chest())))), world, executor);
		session.tick();
		assertTrue(executor.log.isEmpty());
		world.blocks.put(new Pos(0, 10, 0), "minecraft:lever[powered=true]");
		session.tick();
		assertTrue(executor.log.isEmpty()); // lever ok, monsters alive
		world.monstersInPlate = 0;
		session.tick();
		assertEquals(List.of("chest"), executor.log);
	}

	@Test
	void clearedPlateDoesNotFireOnAnEmptyPlate() {
		FakeWorld world = new FakeWorld();
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSession session = new AdventureSession(spec(List.of(new Rule("r",
				Condition.builder().mobsCleared().build(), List.of(Action.chest())))), world, executor);

		// The plate has never held a monster — not vacuously "cleared".
		session.tick();
		session.tick();
		assertTrue(executor.log.isEmpty());

		world.monstersInPlate = 2; // the guardians arrive
		session.tick();
		assertTrue(executor.log.isEmpty());
		world.monstersInPlate = 0; // and fall
		session.tick();
		assertEquals(List.of("chest"), executor.log);
	}

	@Test
	void clearedAreaWaitsUntilItsMonstersWereSeen() {
		// The Ruined Shrine shape: guardians spawn when the player joins, the
		// chest waits for the area being cleared. On the first tick the spawn
		// rule's mobs are not counted yet — the chest must not appear then.
		FakeWorld world = new FakeWorld();
		world.playersOnPlate = 1;
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSession session = new AdventureSession(spec(List.of(
				new Rule("spawn", Condition.builder().playerJoined().build(),
						List.of(Action.spawnMob("minecraft:skeleton", new Pos(0, 65, -4), 1))),
				new Rule("chest",
						Condition.builder().mobsClearedArea(new Pos(-5, 63, -6), new Pos(4, 69, 3)).build(),
						List.of(Action.chest())))), world, executor);

		session.tick(); // guardians spawn this tick — the area is still empty
		assertEquals(List.of("spawnMob"), executor.log);

		world.monstersInArea = 3; // the spawned guardians are alive in the box
		session.tick();
		assertEquals(List.of("spawnMob"), executor.log);

		world.monstersInArea = 0; // the last guardian falls
		session.tick();
		assertEquals(List.of("spawnMob", "chest"), executor.log);
	}

	@Test
	void welcomeRuleFiresOnTheFirstTickWhenAPlayerIsOnThePlate() {
		FakeWorld world = new FakeWorld();
		world.playersOnPlate = 1; // the tester stands on the plate as the playtest begins
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSession session = new AdventureSession(spec(List.of(new Rule("welcome",
				Condition.builder().playerJoined().build(),
				List.of(Action.message("Welcome to my adventure!"))))), world, executor);

		session.tick();
		session.tick();
		assertEquals(List.of("message"), executor.log);
	}

	@Test
	void playerJoinedLatchesWhenAPlayerArrivesAndSticksAfterTheyLeave() {
		FakeWorld world = new FakeWorld();
		world.playersOnPlate = 0;
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSession session = new AdventureSession(spec(List.of(new Rule("welcome",
				Condition.builder().playerJoined().build(),
				List.of(Action.message("Welcome!"))))), world, executor);

		session.tick();
		assertTrue(executor.log.isEmpty()); // nobody on the plate yet
		world.playersOnPlate = 1;
		session.tick();
		assertEquals(List.of("message"), executor.log);
		world.playersOnPlate = 0; // the player leaves — the latch sticks, the rule never re-fires
		session.tick();
		assertEquals(List.of("message"), executor.log);
	}

	@Test
	void miningTheChestCellLatchesChestFound() {
		FakeWorld world = new FakeWorld();
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSpec withChest = new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON,
				new ChestSpec(new Pos(5, 10, -5), BlockSpec.parse("minecraft:ochre_froglight[axis=z]"),
						BlockSpec.parse("minecraft:cobblestone")),
				List.of(new Rule("r", Condition.builder().chestFound().build(), List.of(Action.chest()))));
		AdventureSession session = new AdventureSession(withChest, world, executor);
		session.noteBlockMined(new Pos(4, 10, -5));
		session.tick();
		assertTrue(executor.log.isEmpty());
		session.noteBlockMined(new Pos(5, 10, -5));
		session.tick();
		assertEquals(List.of("chest"), executor.log);
		assertTrue(session.chestFound());
	}
}
