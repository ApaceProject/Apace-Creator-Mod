package io.github.apaceproject.creatormod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * The optional community metadata a plate can carry — the optional fields of
 * the exported {@code buildplate_metadata.json} (community format v2): a
 * display {@code name}, a {@code description}, lowercase {@code tags}, the
 * plate {@code type} and a suggested {@code price} in rubies.
 *
 * <p>Every field is optional (null / empty): a plate without them still
 * exports and imports exactly like a v1 file, but community publication
 * requires {@code description}, {@code tags} and {@code type} (the name falls
 * back to the file name, the price is optional). The values are authored per
 * plate with the {@code /buildplate} commands (see {@code BuildplateCommand}),
 * persisted in the world (see {@link PlateMetadataState}) and written into
 * the export by {@code BuildplateExporter} — an imported file's metadata is
 * stored back, so a re-exported plate carries it again.
 */
public record PlateMetadata(@Nullable String name, @Nullable String description, List<String> tags,
		@Nullable Type type, @Nullable Integer price) {
	/** Tag label cap: short catalog-card labels, not sentences. */
	public static final int MAX_TAG_LENGTH = 32;
	/** Tag count cap: a handful of labels per plate. */
	public static final int MAX_TAGS = 16;
	/** Display name cap, same as the export file-name cap. */
	public static final int MAX_NAME_LENGTH = 60;
	/** Description cap: one catalog-card paragraph. */
	public static final int MAX_DESCRIPTION_LENGTH = 280;

	/** A plate with nothing set — the plain v1 metadata shape. */
	public static final PlateMetadata EMPTY = new PlateMetadata(null, null, List.of(), null, null);

	/**
	 * What the plate is: a pure build is {@code buildplate}, a playable
	 * adventure is {@code adventure}, a build that also contains a playable
	 * adventure is {@code both}.
	 */
	public enum Type {
		BUILDPLATE("buildplate"),
		ADVENTURE("adventure"),
		BOTH("both");

		private final String id;

		Type(String id) {
			this.id = id;
		}

		/** The JSON/command id ({@code buildplate}, {@code adventure}, {@code both}). */
		public String id() {
			return this.id;
		}

		/** Parses the JSON/command id; the error message names the valid values. */
		public static Type parse(String id) {
			for (Type type : values()) {
				if (type.id.equalsIgnoreCase(id)) {
					return type;
				}
			}
			throw new IllegalArgumentException(
					"'" + id + "' is not a buildplate type (buildplate, adventure or both)");
		}

		/**
		 * Parses the id, or null when absent or unknown — the lenient form
		 * file parsing uses (an unknown type never fails the import).
		 */
		public static @Nullable Type tryParse(@Nullable String id) {
			if (id == null) {
				return null;
			}
			for (Type type : values()) {
				if (type.id.equalsIgnoreCase(id)) {
					return type;
				}
			}
			return null;
		}
	}

	public PlateMetadata {
		tags = tags == null ? List.of() : List.copyOf(tags);
	}

	/** Whether nothing at all is set — the plain v1 metadata shape. */
	public boolean isEmpty() {
		return this.name == null && this.description == null && this.tags.isEmpty()
				&& this.type == null && this.price == null;
	}

	/** Whether the plate may be published to the community. */
	public boolean isPublishable() {
		return this.missingPublicationFields().isEmpty();
	}

	/**
	 * The publication blockers, in a stable order: description, tags and type
	 * are required for community publishing — the name has a fallback and the
	 * price is optional. Empty when the plate is publishable.
	 */
	public List<String> missingPublicationFields() {
		List<String> missing = new ArrayList<>();
		if (this.description == null || this.description.isBlank()) {
			missing.add("description");
		}
		if (this.tags.isEmpty()) {
			missing.add("tags");
		}
		if (this.type == null) {
			missing.add("type");
		}
		return missing;
	}

	/**
	 * Normalizes one tag label: trimmed and lowercased.
	 *
	 * @throws IllegalArgumentException with a human-readable reason for blank
	 *                                  labels, characters outside
	 *                                  {@code [a-z0-9_-]} and over-long labels
	 */
	public static String normalizeTag(String tag) {
		String normalized = tag.trim().toLowerCase(Locale.ROOT);
		if (normalized.isEmpty()) {
			throw new IllegalArgumentException("a tag cannot be empty");
		}
		if (normalized.length() > MAX_TAG_LENGTH) {
			throw new IllegalArgumentException(
					"the tag '" + normalized + "' is longer than " + MAX_TAG_LENGTH + " characters");
		}
		if (!normalized.chars().allMatch(c -> c >= 'a' && c <= 'z'
				|| c >= '0' && c <= '9' || c == '-' || c == '_')) {
			throw new IllegalArgumentException(
					"the tag '" + normalized + "' may only use lowercase letters, digits, - and _");
		}
		return normalized;
	}
}
