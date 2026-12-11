package io.github.apaceproject.creatormod;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The pure help text behind {@code /buildplate} and {@code /buildplate help}:
 * every subcommand gets exactly one line with a description, and the
 * publication requirement is spelled out.
 */
class BuildplateCommandTest {
	@Test
	void helpListsEverySubcommand() {
		String help = BuildplateCommand.help().getString();
		for (String subcommand : new String[]{"status", "set name", "set description", "set type",
				"set price", "clear name", "clear description", "clear price",
				"tags add", "tags remove", "tags clear"}) {
			assertTrue(help.contains("/buildplate " + subcommand),
					"the help lists /buildplate " + subcommand + ": " + help);
		}
	}

	@Test
	void helpPointsAtThePublicationRequirement() {
		String help = BuildplateCommand.help().getString();
		assertTrue(help.contains("community publication"),
				"the help names what publication requires: " + help);
		assertTrue(help.contains("buildplate|adventure|both"),
				"the help names the three plate types: " + help);
	}
}
