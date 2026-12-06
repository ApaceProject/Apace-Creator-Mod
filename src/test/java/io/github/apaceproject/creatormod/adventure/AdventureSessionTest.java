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
 * conditions need every part, and start actions run once.
 */
class AdventureSessionTest {
	private static final class FakeWorld implements Condition.WorldProbe {
		final Map<Pos, String> blocks = new HashMap<>();
		int monstersInPlate;
		int monstersInArea;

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
	}

	private static final class RecordingExecutor implements AdventureSession.ActionExecutor {
		final List<String> log = new java.util.ArrayList<>();

		@Override
		public void execute(Action action) {
			this.log.add(action.type().id());
		}
	}

	private static AdventureSpec spec(List<Rule> rules) {
		return new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON, null, List.of(), rules);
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
	void startActionsRunOnce() {
		FakeWorld world = new FakeWorld();
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSpec withStart = new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON, null,
				List.of(Action.message("welcome"), Action.playSound("minecraft:block.bell.use", null, 1, 1)), List.of());
		AdventureSession session = new AdventureSession(withStart, world, executor);
		session.begin();
		session.begin();
		assertEquals(List.of("message", "playSound"), executor.log);
	}

	@Test
	void miningTheChestCellLatchesChestFound() {
		FakeWorld world = new FakeWorld();
		RecordingExecutor executor = new RecordingExecutor();
		AdventureSpec withChest = new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON,
				new ChestSpec(new Pos(5, 10, -5), BlockSpec.parse("minecraft:ochre_froglight[axis=z]"),
						BlockSpec.parse("minecraft:cobblestone"), ChestMode.FROM_START),
				List.of(), List.of(new Rule("r", Condition.builder().chestFound().build(), List.of(Action.chest()))));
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
