package io.github.apaceproject.creatormod.adventure;

import java.util.Objects;

/**
 * The hidden adventure chest: at {@code pos} the chest is embedded in the
 * {@code carrier} block (that carrier block is what the exported buildplate
 * region data holds at {@code pos}), and during play the {@code cover} block
 * hides the spot until it is uncovered or a trigger reveals the chest.
 *
 * <ul>
 *   <li>{@code from_start} — players dig and search until they uncover it:
 *       mining through the cover reveals the chest immediately.</li>
 *   <li>{@code after_trigger} — the cover hides the chest until a rule fires
 *       the {@code chest} action; mining it early only leaves a hole.</li>
 * </ul>
 */
public record ChestSpec(Pos pos, BlockSpec carrier, BlockSpec cover, ChestMode mode) {
	public ChestSpec {
		pos = Objects.requireNonNull(pos, "pos");
		carrier = Objects.requireNonNull(carrier, "carrier");
		cover = Objects.requireNonNull(cover, "cover");
		mode = Objects.requireNonNull(mode, "mode");
	}

	public static ChestSpec parse(Pos pos, String carrier, String cover, String mode) {
		return new ChestSpec(pos, BlockSpec.parse(carrier), BlockSpec.parse(cover), ChestMode.parse(mode));
	}
}
