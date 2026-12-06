package io.github.apaceproject.creatormod.adventure;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * The hidden adventure chest: at {@code pos} the chest is embedded in the
 * {@code carrier} block (that carrier block is what the exported buildplate
 * region data holds at {@code pos}), and during play the {@code cover} block
 * hides the spot until it is uncovered or a trigger reveals the chest.
 *
 * <p>Both blocks default to {@link #DEFAULT_BLOCK} (plain cobblestone), so the
 * chest is simply placed and marked — nothing else to configure. Whether the
 * chest is findable from the start or waits for a trigger is not authored
 * either: it is inferred from the rules at play time (see
 * {@link AdventureSpec#chestWaitsForTrigger()}).
 */
public record ChestSpec(Pos pos, BlockSpec carrier, BlockSpec cover) {
	/** The default carrier and cover block: {@code minecraft:cobblestone}. */
	public static final String DEFAULT_BLOCK = "minecraft:cobblestone";

	public ChestSpec {
		pos = Objects.requireNonNull(pos, "pos");
		carrier = Objects.requireNonNull(carrier, "carrier");
		cover = Objects.requireNonNull(cover, "cover");
	}

	/**
	 * Parses one chest definition; a null or blank {@code carrier}/{@code cover}
	 * means {@link #DEFAULT_BLOCK}.
	 */
	public static ChestSpec parse(Pos pos, @Nullable String carrier, @Nullable String cover) {
		return new ChestSpec(pos, BlockSpec.parse(orDefault(carrier)), BlockSpec.parse(orDefault(cover)));
	}

	private static String orDefault(@Nullable String spec) {
		return spec == null || spec.isBlank() ? DEFAULT_BLOCK : spec;
	}
}
