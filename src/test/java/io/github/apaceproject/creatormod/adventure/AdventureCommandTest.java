package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The pure help text behind {@code /adventure} and {@code /adventure help}:
 * every subcommand gets exactly one line with a description.
 */
class AdventureCommandTest {
	@Test
	void helpListsEverySubcommand() {
		String help = AdventureCommand.help().getString();
		for (String subcommand : new String[]{"start", "stop", "status", "check", "wand", "trigger"}) {
			assertTrue(help.contains("/adventure " + subcommand),
					"the help lists /adventure " + subcommand + ": " + help);
		}
		assertTrue(help.contains("/adventure set name|author|rarity|chest"),
				"the help lists the /adventure set family: " + help);
		assertTrue(help.contains("/adventure set loot"),
				"the help lists the loot table commands: " + help);
	}

	@Test
	void helpPointsAtTheFullSyntax() {
		String help = AdventureCommand.help().getString();
		assertTrue(help.contains("docs/triggers.md"),
				"the help names the trigger reference: " + help);
		assertTrue(help.contains("docs/trigger-builder.html"),
				"the help names the statement generator: " + help);
	}
}
