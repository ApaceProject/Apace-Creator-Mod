package io.github.apaceproject.creatormod.adventure;

import java.util.Objects;

/**
 * One plate-relative block position in an adventure definition, written in
 * JSON as the array {@code [x, y, z]}. Positions are relative to the plate
 * origin (the plate spans {@code -size/2 .. size/2-1} on x and z).
 */
public record Pos(int x, int y, int z) {
	public Pos {
	}

	/** Parses the {@code "x y z"} form used inside the DSL. */
	public static Pos parse(String text) {
		String trimmed = text.trim();
		String[] parts = trimmed.split("\\s+");
		if (parts.length != 3) {
			throw new IllegalArgumentException(
					"'" + trimmed + "' is not x y z (three integers separated by spaces)");
		}
		try {
			return new Pos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("'" + trimmed + "' is not three integers (x y z)");
		}
	}

	@Override
	public String toString() {
		return this.x + " " + this.y + " " + this.z;
	}

	@Override
	public boolean equals(Object object) {
		return object == this
				|| object instanceof Pos other && other.x == this.x && other.y == this.y && other.z == this.z;
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.x, this.y, this.z);
	}
}
