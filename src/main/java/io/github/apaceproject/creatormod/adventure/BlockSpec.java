package io.github.apaceproject.creatormod.adventure;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One block-state reference in adventure definitions, written the way
 * Minecraft itself formats block states: {@code minecraft:lever[powered=true]}
 * (id plus optional {@code [key=value,...]} properties, in the given order).
 *
 * <p>The same string form appears in the adventure JSON ({@code is},
 * {@code carrier}, {@code cover}, {@code setBlock.block}), in the command-block
 * DSL and in the runtime, where real {@code BlockState}s are compared through
 * their canonical {@code toString()} form (Minecraft omits default property
 * values there — a lever flipped on prints exactly
 * {@code minecraft:lever[powered=true]}).
 *
 * <p>This class is intentionally plain Java (no Minecraft imports) so the
 * parser and the matching rules are unit-testable and can be shared with the
 * Apace server/panel side.
 */
public final class BlockSpec {
	private final String text;
	private final String id;
	private final Map<String, String> properties;

	private BlockSpec(String text, String id, Map<String, String> properties) {
		this.text = text;
		this.id = id;
		this.properties = properties;
	}

	/** The canonical block id, e.g. {@code minecraft:lever}. */
	public String id() {
		return this.id;
	}

	/** The required property values, in declaration order; may be empty. */
	public Map<String, String> properties() {
		return Collections.unmodifiableMap(this.properties);
	}

	/** The spec exactly as written ({@code id} or {@code id[k=v,...]}). */
	@Override
	public String toString() {
		return this.text;
	}

	@Override
	public boolean equals(Object object) {
		return object == this
				|| object instanceof BlockSpec other && other.text.equals(this.text);
	}

	@Override
	public int hashCode() {
		return this.text.hashCode();
	}

	/**
	 * Whether the given canonical state string (a real block state formatted
	 * as {@code id[k=v,...]} with only non-default properties) satisfies this
	 * spec: same block id and every required property present with the same
	 * value. Extra properties in the actual state never fail the match, so
	 * {@code block.is(0 10 0, minecraft:lever[powered=true])} accepts a lever
	 * facing any direction as long as it is powered.
	 */
	public boolean matches(String canonicalState) {
		if (canonicalState == null) {
			return false;
		}
		BlockSpec actual = parse(canonicalState);
		if (!actual.id.equals(this.id)) {
			return false;
		}
		for (Map.Entry<String, String> required : this.properties.entrySet()) {
			if (!required.getValue().equals(actual.properties.get(required.getKey()))) {
				return false;
			}
		}
		return true;
	}

	/** The {@code minecraft:air} spec (used for "block removed" checks). */
	public static BlockSpec air() {
		return parse("minecraft:air");
	}

	/**
	 * Parses one block-state string. Format: {@code id} or
	 * {@code id[key=value,key=value]}; whitespace around tokens is tolerated.
	 *
	 * @throws IllegalArgumentException with a human-readable reason on any
	 *                                  malformed input
	 */
	public static BlockSpec parse(String spec) {
		Objects.requireNonNull(spec, "spec");
		String trimmed = spec.trim();
		if (trimmed.isEmpty()) {
			throw new IllegalArgumentException("empty block spec");
		}
		int bracket = trimmed.indexOf('[');
		if (bracket < 0) {
			validateId(trimmed);
			return new BlockSpec(trimmed, trimmed, new LinkedHashMap<>());
		}
		if (!trimmed.endsWith("]")) {
			throw new IllegalArgumentException("block spec '" + trimmed + "' is missing ']'");
		}
		String id = trimmed.substring(0, bracket).trim();
		validateId(id);
		Map<String, String> properties = new LinkedHashMap<>();
		String body = trimmed.substring(bracket + 1, trimmed.length() - 1).trim();
		if (!body.isEmpty()) {
			for (String pair : body.split(",")) {
				int equals = pair.indexOf('=');
				if (equals <= 0 || equals == pair.length() - 1) {
					throw new IllegalArgumentException("block spec '" + trimmed
							+ "' has a malformed property '" + pair.trim() + "' (expected key=value)");
				}
				String key = pair.substring(0, equals).trim();
				String value = pair.substring(equals + 1).trim();
				if (key.isEmpty() || value.isEmpty()) {
					throw new IllegalArgumentException("block spec '" + trimmed
							+ "' has an empty property in '" + pair.trim() + "'");
				}
				properties.put(key, value);
			}
		}
		return new BlockSpec(trimmed, id, properties);
	}

	private static void validateId(String id) {
		if (id.isEmpty()) {
			throw new IllegalArgumentException("block spec has an empty id");
		}
		if (id.indexOf('[') >= 0 || id.indexOf(']') >= 0 || id.indexOf('=') >= 0) {
			throw new IllegalArgumentException("block id '" + id + "' contains a stray bracket or '='");
		}
	}
}
