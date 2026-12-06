package io.github.apaceproject.creatormod.adventure;

import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * A complete adventure definition — the model behind the {@code adventure.json}
 * entry of an exported {@code .buildplate}. Shape (see docs/adventures.md for
 * the full schema):
 * <pre>{@code
 * { "format": 1, "template": "<id>", "name": "...", "author": "...",
 *   "rarity": "common|uncommon|rare|epic",
 *   "chest": { "pos": [x,y,z], "carrier": "block[state]", "cover": "block[state]" },
 *   "start": [ ...actions executed when the adventure begins... ],
 *   "rules": [ { "id": "...", "when": { ...conditions... }, "then": [ ...actions... ] } ] }
 * }</pre>
 */
public record AdventureSpec(
		int format,
		String template,
		String name,
		@Nullable String author,
		Rarity rarity,
		@Nullable ChestSpec chest,
		List<Action> start,
		List<Rule> rules) {
	public static final int FORMAT = 1;

	public AdventureSpec {
		format = FORMAT;
		template = Objects.requireNonNull(template, "template");
		if (template.isBlank()) {
			throw new IllegalArgumentException("adventure template id must not be blank");
		}
		name = Objects.requireNonNull(name, "name");
		if (name.isBlank()) {
			throw new IllegalArgumentException("adventure name must not be blank");
		}
		rarity = Objects.requireNonNull(rarity, "rarity");
		start = List.copyOf(Objects.requireNonNull(start, "start"));
		rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
	}

	/**
	 * Whether the hidden chest waits for a trigger — true exactly when some
	 * rule fires the {@code chest} action ({@code chest.appear()}). Without
	 * such a rule the chest is findable from the start: digging through its
	 * cover reveals it immediately (the classic Earth "mine to uncover it"
	 * chest); with one, early digging only leaves a hole and the chest
	 * appears when that rule fires.
	 */
	public boolean chestWaitsForTrigger() {
		return this.rules.stream()
				.flatMap(rule -> rule.then().stream())
				.anyMatch(action -> action.type() == Action.Type.CHEST);
	}
}
