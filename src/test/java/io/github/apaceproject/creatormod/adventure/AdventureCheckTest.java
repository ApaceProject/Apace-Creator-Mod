package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The pure report logic behind {@code /adventure check} and the export
 * screen's adventure status line: positioned parse problems, the chestless
 * chest.appear() problem, the valid-adventure summary with the inferred
 * chest mode, the three precheck lines, and the chest-contents note.
 */
class AdventureCheckTest {
	private static AdventureSpec spec(@Nullable ChestSpecHolder chest, List<Rule> rules) {
		return new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON, chest.holder, rules);
	}

	/** A tiny indirection so the helper can take a nullable ChestSpec. */
	private record ChestSpecHolder(ChestSpec holder) {
		static final ChestSpecHolder NONE = new ChestSpecHolder(null);
	}

	@Test
	void reportsParseProblemsWithTheCommandBlockPosition() {
		AdventureCheck.Source broken = new AdventureCheck.Source(-3, 10, -2,
				"adventure trigger when block.is(-1 -6, minecraft:lever[powered=true]) then chest.appear()");
		List<String> problems = AdventureCheck.parseProblems(List.of(broken,
				new AdventureCheck.Source(1, 10, 1, ""),
				new AdventureCheck.Source(2, 10, 2, "say leftover scaffolding"),
				new AdventureCheck.Source(3, 10, 3,
						"adventure trigger when player.joined() then message.show(Welcome!)")));
		assertEquals(1, problems.size());
		assertTrue(problems.get(0).startsWith("command block at -3 10 -2: "),
				"the problem names the command block position: " + problems.get(0));
		assertTrue(problems.get(0).contains("is not x y z"),
				"the problem carries the parse reason: " + problems.get(0));
	}

	@Test
	void flagsChestAppearWithoutAMarkedChest() {
		Rule reveals = new Rule("cb_1_2_3",
				Condition.builder().playerJoined().build(), List.of(Action.chest()));
		List<String> withChest = AdventureCheck.logicProblems(
				spec(new ChestSpecHolder(ChestSpec.parse(new Pos(0, 10, 0), null, null)), List.of(reveals)));
		assertTrue(withChest.isEmpty());

		List<String> withoutChest = AdventureCheck.logicProblems(spec(ChestSpecHolder.NONE, List.of(reveals)));
		assertEquals(1, withoutChest.size());
		assertTrue(withoutChest.get(0).contains("rule 'cb_1_2_3' fires chest.appear() but no chest is marked"),
				"the problem names the offending rule: " + withoutChest.get(0));
	}

	@Test
	void noChestAppearWithoutAChestIsFine() {
		Rule welcome = new Rule("cb_4_5_6",
				Condition.builder().playerJoined().build(),
				List.of(Action.message("Welcome!")));
		assertTrue(AdventureCheck.logicProblems(spec(ChestSpecHolder.NONE, List.of(welcome))).isEmpty());
	}

	@Test
	void okReportSummarizesTheAdventure() {
		AdventureSpec leverCellar = new AdventureSpec(AdventureSpec.FORMAT, "test", "The Lever Cellar",
				"KotPasztet", Rarity.RARE,
				ChestSpec.parse(new Pos(-2, 10, -2), null, null),
				List.of(new Rule("cb_-3_10_-3",
						Condition.builder()
								.blockCell(new Pos(-3, 10, -3), BlockSpec.parse("minecraft:lever[powered=true]"))
								.build(),
						List.of(Action.chest()))));
		List<String> report = AdventureCheck.okReport(leverCellar);
		assertEquals("Adventure check OK — 'The Lever Cellar' by KotPasztet · rare · 1 rule(s)"
				+ " · chest at -2 10 -2.", report.get(0));
		assertTrue(report.get(1).contains("appears from a trigger"),
				"a rule firing chest.appear() means the chest waits: " + report.get(1));
	}

	@Test
	void okReportOmitsTheAuthorWhenMissingAndNamesTheDugUpMode() {
		AdventureSpec noAuthor = new AdventureSpec(AdventureSpec.FORMAT, "t", "Untitled Adventure",
				null, Rarity.COMMON,
				ChestSpec.parse(new Pos(4, 10, 4), null, null),
				List.of(new Rule("cb_0_10_0",
						Condition.builder().blockMined(new Pos(0, 10, 0)).build(),
						List.of(Action.message("Hint!")))));
		List<String> report = AdventureCheck.okReport(noAuthor);
		assertEquals("Adventure check OK — 'Untitled Adventure' · common · 1 rule(s) · chest at 4 10 4.",
				report.get(0));
		assertTrue(report.get(1).contains("findable from the start"),
				"no rule firing chest.appear() means the chest is dug up: " + report.get(1));
	}

	@Test
	void okReportNotesAMissingChest() {
		AdventureSpec rulesOnly = new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON,
				null, List.of(new Rule("cb_0_10_0",
						Condition.builder().playerJoined().build(),
						List.of(Action.message("Welcome!")))));
		List<String> report = AdventureCheck.okReport(rulesOnly);
		assertEquals(1, report.size());
		assertTrue(report.get(0).endsWith("· no chest marked."));
	}

	@Test
	void problemHeadlineCountsProperly() {
		assertEquals("Adventure check found 1 problem:", AdventureCheck.problemHeadline(1));
		assertEquals("Adventure check found 2 problems:", AdventureCheck.problemHeadline(2));
	}

	@Test
	void precheckDecidesProblemsFirst() {
		AdventureSpec spec = spec(new ChestSpecHolder(ChestSpec.parse(new Pos(0, 10, 0), null, null)),
				List.of());
		AdventureCheck.Precheck problems = AdventureCheck.decide(spec, 3);
		assertEquals(AdventureCheck.Precheck.Status.PROBLEMS, problems.status());
		assertEquals(3, problems.problems());

		AdventureCheck.Precheck none = AdventureCheck.decide(null, 0);
		assertEquals(AdventureCheck.Precheck.Status.NONE, none.status());

		AdventureCheck.Precheck ok = AdventureCheck.decide(spec, 0);
		assertEquals(AdventureCheck.Precheck.Status.OK, ok.status());
	}

	@Test
	void screenStatusLineMatchesTheAdventure() {
		AdventureSpec leverCellar = new AdventureSpec(AdventureSpec.FORMAT, "t", "The Lever Cellar",
				"KotPasztet", Rarity.RARE,
				ChestSpec.parse(new Pos(-2, 10, -2), null, null),
				List.of(new Rule("cb_-3_10_-3",
						Condition.builder()
								.blockCell(new Pos(-3, 10, -3), BlockSpec.parse("minecraft:lever[powered=true]"))
								.build(),
						List.of(Action.chest()))));
		assertEquals("Adventure: The Lever Cellar · rare · 1 rule(s) · chest: -2 10 -2",
				AdventureCheck.screenStatusLine(AdventureCheck.decide(leverCellar, 0)));
	}

	@Test
	void screenStatusLineCoversNoneAndProblems() {
		assertEquals("No adventure — buildplate only",
				AdventureCheck.screenStatusLine(AdventureCheck.decide(null, 0)));
		assertEquals("1 authoring problem — run /adventure check",
				AdventureCheck.screenStatusLine(AdventureCheck.decide(null, 1)));
		assertEquals("2 authoring problems — run /adventure check",
				AdventureCheck.screenStatusLine(AdventureCheck.decide(null, 2)));
	}

	@Test
	void screenStatusLineSaysNoChestWhenRulesHaveNone() {
		AdventureSpec rulesOnly = new AdventureSpec(AdventureSpec.FORMAT, "t", "T", null, Rarity.COMMON,
				null, List.of(new Rule("cb_0_10_0",
						Condition.builder().playerJoined().build(),
						List.of(Action.message("Welcome!")))));
		assertEquals("Adventure: T · common · 1 rule(s) · no chest",
				AdventureCheck.screenStatusLine(AdventureCheck.decide(rulesOnly, 0)));
	}

	@Test
	void notesThatChestContentsAreNotTheRewards() {
		String note = AdventureCheck.chestContentsNote(new Pos(0, 66, -2), 3, Rarity.RARE);
		assertTrue(note.startsWith("Note: the chest at 0 66 -2 holds 3 item stacks"),
				"the note names the chest and the stack count: " + note);
		assertTrue(note.contains("rolled from the rarity (rare)"),
				"the note names the rarity: " + note);
		assertTrue(note.contains("no chest contents"),
				"the note says the format carries no chest contents: " + note);

		String single = AdventureCheck.chestContentsNote(new Pos(1, 10, 1), 1, Rarity.COMMON);
		assertTrue(single.contains("holds 1 item stack "),
				"one stack is singular: " + single);
	}
}
