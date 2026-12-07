package io.github.apaceproject.creatormod.adventure;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * The pure logic behind {@code /adventure check} and the export screen's
 * adventure status line: parsing every adventure command block for problems
 * (each with the block's position), the consistency problems the registry
 * validation cannot see, and the summary lines of a valid adventure.
 *
 * <p>Kept free of Minecraft server types on the input side (see
 * {@link Source}) so the whole report is unit-testable without a live world;
 * the command and the export screen only feed the scanned data in.
 */
public final class AdventureCheck {
	private AdventureCheck() {
	}

	/** One authoring command block as seen by the checker: position + command. */
	public record Source(int x, int y, int z, String command) {
	}

	/**
	 * What the export screen should say about the authored adventure: a valid
	 * adventure (with the spec), none at all (a buildplate without an
	 * adventure is legal), or authoring problems that
	 * {@code /adventure check} will detail.
	 */
	public record Precheck(Status status, @Nullable AdventureSpec spec, int problems) {
		/** The three outcomes. */
		public enum Status {
			/** No adventure authored (optional — exporting stays allowed). */
			NONE,
			/** A valid adventure is authored. */
			OK,
			/** Authoring problems; run {@code /adventure check} for the list. */
			PROBLEMS
		}
	}

	/** Converts the scanned command blocks into pure checker sources. */
	public static List<Source> sources(List<AdventureAuthoring.CommandBlock> commandBlocks) {
		List<Source> sources = new ArrayList<>();
		for (AdventureAuthoring.CommandBlock commandBlock : commandBlocks) {
			sources.add(new Source(commandBlock.pos().getX(), commandBlock.pos().getY(),
					commandBlock.pos().getZ(), commandBlock.command()));
		}
		return sources;
	}

	/**
	 * Parses every adventure statement in the command blocks — the same
	 * statements {@link AdventureAuthoring#build} compiles — and collects the
	 * parse problems, each naming the command block's position. Blank commands
	 * and non-adventure commands are skipped exactly like the compiler skips
	 * them (they are legal authoring scaffolding).
	 */
	public static List<String> parseProblems(List<Source> sources) {
		List<String> problems = new ArrayList<>();
		for (Source source : sources) {
			String command = source.command() == null ? "" : source.command();
			if (command.isBlank()) {
				continue;
			}
			String lower = command.trim().toLowerCase(Locale.ROOT);
			if (!lower.startsWith("adventure") && !lower.startsWith("/adventure")) {
				continue;
			}
			try {
				AdventureDsl.parse(command);
			} catch (IllegalArgumentException e) {
				problems.add("command block at " + source.x() + " " + source.y() + " " + source.z()
						+ ": " + e.getMessage());
			}
		}
		return problems;
	}

	/**
	 * Consistency problems the registry validation cannot see — currently: a
	 * rule fires {@code chest.appear()} but no chest is marked, so the action
	 * would do nothing during the playtest.
	 */
	public static List<String> logicProblems(@Nullable AdventureSpec spec) {
		if (spec == null || spec.chest() != null) {
			return List.of();
		}
		for (Rule rule : spec.rules()) {
			for (Action action : rule.then()) {
				if (action.type() == Action.Type.CHEST) {
					return List.of("rule '" + rule.id() + "' fires chest.appear() but no chest is marked"
							+ " — place a chest on the plate and run /adventure set chest");
				}
			}
		}
		return List.of();
	}

	/**
	 * The green report of a problem-free adventure: one summary line (name,
	 * author, rarity, rule count, chest position) and the inferred chest mode.
	 */
	public static List<String> okReport(AdventureSpec spec) {
		List<String> lines = new ArrayList<>();
		StringBuilder text = new StringBuilder("Adventure check OK — '").append(spec.name()).append("'");
		if (spec.author() != null && !spec.author().isBlank()) {
			text.append(" by ").append(spec.author());
		}
		text.append(" · ").append(spec.rarity().id())
				.append(" · ").append(spec.rules().size()).append(" rule(s)");
		if (spec.chest() != null) {
			text.append(" · chest at ").append(spec.chest().pos());
		} else {
			text.append(" · no chest marked");
		}
		lines.add(text.append(".").toString());
		if (spec.chest() != null) {
			lines.add(spec.chestWaitsForTrigger()
					? "Chest mode: appears from a trigger — some rule fires chest.appear(), and digging early only leaves a hole."
					: "Chest mode: findable from the start — digging through the cover reveals it (no rule fires chest.appear()).");
		}
		return lines;
	}

	/** The headline over a problem list; the caller numbers the problems. */
	public static String problemHeadline(int problems) {
		return "Adventure check found " + problems + " problem" + (problems == 1 ? "" : "s") + ":";
	}

	/**
	 * The non-blocking note {@code /adventure check} appends when the marked
	 * chest holds items: authors naturally expect the chest contents to become
	 * the adventure rewards, but the buildplate format carries no inventory —
	 * the rewards are rolled from the adventure's rarity (the Apace panel does
	 * exactly that for real players, and the playtest mirrors it). The placed
	 * chest is only the position/carrier/cover marker; the items inside stay
	 * in the authoring world.
	 */
	public static String chestContentsNote(Pos pos, int stacks, Rarity rarity) {
		return "Note: the chest at " + pos.x() + " " + pos.y() + " " + pos.z() + " holds " + stacks
				+ " item stack" + (stacks == 1 ? "" : "s") + " — they will not be the rewards: the loot is"
				+ " rolled from the rarity (" + rarity.id() + "), and the buildplate format carries no chest"
				+ " contents (docs/adventures.md).";
	}

	/** Where to look after a failed check. */
	public static String fixHint() {
		return "docs/triggers.md has the full syntax; docs/trigger-builder.html writes statements for you. "
				+ "Fix them, then run /adventure check again.";
	}

	/**
	 * Folds the server-side findings into the export screen's precheck:
	 * problems win, then an actual adventure, then "none at all".
	 */
	public static Precheck decide(@Nullable AdventureSpec spec, int problems) {
		if (problems > 0) {
			return new Precheck(Precheck.Status.PROBLEMS, null, problems);
		}
		if (spec == null) {
			return new Precheck(Precheck.Status.NONE, null, 0);
		}
		return new Precheck(Precheck.Status.OK, spec, 0);
	}

	/** The export screen's one-line status of the authored adventure. */
	public static String screenStatusLine(Precheck precheck) {
		return switch (precheck.status()) {
			case OK -> {
				AdventureSpec spec = precheck.spec();
				yield "Adventure: " + spec.name() + " · " + spec.rarity().id() + " · "
						+ spec.rules().size() + " rule(s) · "
						+ (spec.chest() != null ? "chest: " + spec.chest().pos() : "no chest");
			}
			case NONE -> "No adventure — buildplate only";
			case PROBLEMS -> precheck.problems() + " authoring problem" + (precheck.problems() == 1 ? "" : "s")
					+ " — run /adventure check";
		};
	}
}
