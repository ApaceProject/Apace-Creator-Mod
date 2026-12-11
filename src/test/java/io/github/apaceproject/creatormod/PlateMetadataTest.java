package io.github.apaceproject.creatormod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The pure value object behind the plate's community metadata: the three
 * plate types, the tag label rules and the publication requirements
 * (description, tags, type).
 */
class PlateMetadataTest {
	@Test
	void typeParsesTheThreeIds() {
		assertEquals(PlateMetadata.Type.BUILDPLATE, PlateMetadata.Type.parse("buildplate"));
		assertEquals(PlateMetadata.Type.ADVENTURE, PlateMetadata.Type.parse("adventure"));
		assertEquals(PlateMetadata.Type.BOTH, PlateMetadata.Type.parse("both"));
		// Case-insensitive like Rarity.parse.
		assertEquals(PlateMetadata.Type.ADVENTURE, PlateMetadata.Type.parse("Adventure"));
	}

	@Test
	void typeParseRejectsUnknownValuesWithAHelpfulMessage() {
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
				() -> PlateMetadata.Type.parse("parkour"));
		assertTrue(e.getMessage().contains("buildplate, adventure or both"),
				"the error names the valid values: " + e.getMessage());
	}

	@Test
	void typeTryParseIsLenientForFileParsing() {
		assertEquals(PlateMetadata.Type.BOTH, PlateMetadata.Type.tryParse("both"));
		assertNull(PlateMetadata.Type.tryParse("weird"));
		assertNull(PlateMetadata.Type.tryParse(null));
	}

	@Test
	void normalizeTagTrimsAndLowercases() {
		assertEquals("parkour", PlateMetadata.normalizeTag("  Parkour "));
		assertEquals("pvp-arena", PlateMetadata.normalizeTag("PVP-Arena"));
		assertEquals("tower_defense", PlateMetadata.normalizeTag("tower_defense"));
	}

	@Test
	void normalizeTagRejectsBadLabels() {
		assertThrows(IllegalArgumentException.class, () -> PlateMetadata.normalizeTag("has space"));
		assertThrows(IllegalArgumentException.class, () -> PlateMetadata.normalizeTag("no.dots"));
		assertThrows(IllegalArgumentException.class, () -> PlateMetadata.normalizeTag("   "));
		assertThrows(IllegalArgumentException.class, () -> PlateMetadata.normalizeTag("a".repeat(PlateMetadata.MAX_TAG_LENGTH + 1)));
	}

	@Test
	void missingPublicationFieldsListsExactlyTheUnsetOnes() {
		PlateMetadata empty = PlateMetadata.EMPTY;
		assertEquals(List.of("description", "tags", "type"), empty.missingPublicationFields());
		assertTrue(!empty.isPublishable());

		PlateMetadata noTags = new PlateMetadata("Name", "A description.", List.of(),
				PlateMetadata.Type.ADVENTURE, null);
		assertEquals(List.of("tags"), noTags.missingPublicationFields());

		PlateMetadata complete = new PlateMetadata("Name", "A description.", List.of("parkour"),
				PlateMetadata.Type.ADVENTURE, null);
		assertTrue(complete.missingPublicationFields().isEmpty());
		assertTrue(complete.isPublishable(), "name and price are optional");
	}

	@Test
	void blankDescriptionCountsAsMissing() {
		PlateMetadata metadata = new PlateMetadata(null, "   ", List.of(), null, null);
		assertEquals(List.of("description", "tags", "type"), metadata.missingPublicationFields());
	}

	@Test
	void nullTagsNormalizeToEmptyAndAreImmutable() {
		List<String> tags = new ArrayList<>(List.of("parkour"));
		PlateMetadata metadata = new PlateMetadata(null, null, tags, null, null);
		tags.add("mutated-after");
		assertEquals(List.of("parkour"), metadata.tags(),
				"the record copies its tags");
		assertTrue(new PlateMetadata(null, null, null, null, null).tags().isEmpty());
		assertTrue(PlateMetadata.EMPTY.isEmpty());
	}
}
