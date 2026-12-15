package io.github.apaceproject.creatormod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * The optional community metadata a plate can carry — the optional fields of
 * the exported {@code buildplate_metadata.json} (community format v2): a
 * display {@code name}, a {@code description}, lowercase {@code tags}, the
 * plate {@code type}, a suggested {@code price} in rubies and the
 * {@code recommendedItems} the panel shows in the game's plate details.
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
		@Nullable Type type, @Nullable Integer price, List<RecommendedItem> recommendedItems) {
	/** Tag label cap: short catalog-card labels, not sentences. */
	public static final int MAX_TAG_LENGTH = 32;
	/** Tag count cap: a handful of labels per plate. */
	public static final int MAX_TAGS = 16;
	/** Display name cap, same as the export file-name cap. */
	public static final int MAX_NAME_LENGTH = 60;
	/** Description cap: one catalog-card paragraph. */
	public static final int MAX_DESCRIPTION_LENGTH = 280;
	/** Recommended-item cap: a short "bring these" list, not an inventory dump. */
	public static final int MAX_RECOMMENDED_ITEMS = 16;
	/** Recommended-item count cap: one stack's worth. */
	public static final int MAX_RECOMMENDED_COUNT = 64;

	/**
	 * One recommended item ({@code /buildplate recommend} with the item held):
	 * a bare Minecraft item id (the {@code minecraft:} namespace is stripped)
	 * and how many of it the plate suggests. The panel maps the id to the
	 * game's item catalog when the plate is imported.
	 */
	public record RecommendedItem(String id, int count) {
		/** {@code stone_sword x 2} for the status and help lines. */
		public String describe() {
			return this.id + " x" + this.count;
		}
	}

	/** A plate with nothing set — the plain v1 metadata shape. */
	public static final PlateMetadata EMPTY = new PlateMetadata(null, null, List.of(), null, null);

	/**
	 * The v1 shape without recommended items — every pre-existing call site
	 * and test builds a metadata this way.
	 */
	public PlateMetadata(@Nullable String name, @Nullable String description, List<String> tags,
			@Nullable Type type, @Nullable Integer price) {
		this(name, description, tags, type, price, List.of());
	}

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
		recommendedItems = recommendedItems == null ? List.of() : List.copyOf(recommendedItems);
	}

	/** Whether nothing at all is set — the plain v1 metadata shape. */
	public boolean isEmpty() {
		return this.name == null && this.description == null && this.tags.isEmpty()
				&& this.type == null && this.price == null && this.recommendedItems.isEmpty();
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
	 * Normalizes one recommended-item id: trimmed, lowercased, the optional
	 * {@code minecraft:} namespace stripped.
	 *
	 * @throws IllegalArgumentException with a human-readable reason for blank
	 *                                  ids and unknown namespaces
	 */
	public static String normalizeRecommendedItem(String id) {
		String normalized = id.trim().toLowerCase(Locale.ROOT);
		int namespace = normalized.indexOf(':');
		if (namespace >= 0) {
			String prefix = normalized.substring(0, namespace);
			if (!prefix.equals("minecraft")) {
				throw new IllegalArgumentException(
						"'" + id + "' is not a Minecraft item (only the minecraft: namespace is supported)");
			}
			normalized = normalized.substring(namespace + 1);
		}
		if (normalized.isEmpty()) {
			throw new IllegalArgumentException("the item id cannot be empty");
		}
		return normalized;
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
