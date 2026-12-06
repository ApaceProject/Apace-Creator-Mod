package io.github.apaceproject.creatormod.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Locks in the mob-freeze decision contract (see {@link MobFreeze}): mobs are
 * frozen exactly in configured buildplate worlds, and an armed adventure
 * playtest suspends the freeze for that world so the session simulates
 * Minecraft Earth, where mobs move normally.
 */
class MobFreezeTest {
	@Test
	void frozenInConfiguredBuildplateWorld() {
		assertTrue(MobFreeze.decide(true, false));
	}

	@Test
	void notFrozenOutsideBuildplateWorlds() {
		// A world not configured by this mod (regular singleplayer world):
		// mobs behave exactly like vanilla.
		assertFalse(MobFreeze.decide(false, false));
	}

	@Test
	void notFrozenWhilePlaytestArmed() {
		// /adventure start suspends the freeze: playtest mobs wander and
		// fight like they will in Minecraft Earth after the panel import.
		assertFalse(MobFreeze.decide(true, true));
	}

	@Test
	void suspensionCannotFreezeANonBuildplateWorld() {
		assertFalse(MobFreeze.decide(false, true));
	}
}
