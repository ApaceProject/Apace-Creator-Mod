package io.github.apaceproject.creatormod.adventure;

import java.util.List;
import java.util.Objects;

/**
 * One trigger rule: when {@code when} holds, fire {@code then} exactly once.
 * The {@code id} names the rule (used by {@code /adventure status} and
 * diagnostics); the command-block DSL derives it from the authoring command
 * block's position ({@code cb_x_y_z}).
 */
public record Rule(String id, Condition when, List<Action> then) {
	public Rule {
		Objects.requireNonNull(id, "id");
		if (id.isBlank()) {
			throw new IllegalArgumentException("rule id must not be blank");
		}
		when = Objects.requireNonNull(when, "when");
		then = List.copyOf(Objects.requireNonNull(then, "then"));
		if (when.isEmpty()) {
			throw new IllegalArgumentException("rule '" + id + "' has no trigger condition");
		}
		if (then.isEmpty()) {
			throw new IllegalArgumentException("rule '" + id + "' has no actions");
		}
	}
}
