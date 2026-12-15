package io.github.apaceproject.creatormod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

/**
 * The per-plate community metadata state: every {@code /buildplate} mutation
 * (set/clear, tags add/remove/clear) and the NBT persistence round-trip.
 */
class PlateMetadataStateTest {
	private static PlateMetadataState fresh() {
		return new PlateMetadataState();
	}

	@Test
	void setAndClearEveryField() {
		PlateMetadataState state = fresh();
		state.setName(" The Ruined Shrine ");
		state.setDescription(" A short atmospheric adventure. ");
		state.setType(PlateMetadata.Type.ADVENTURE);
		state.setPrice(120);
		assertEquals(new PlateMetadata("The Ruined Shrine", "A short atmospheric adventure.", List.of(),
				PlateMetadata.Type.ADVENTURE, 120), state.metadata());

		state.clearName();
		state.clearDescription();
		state.clearPrice();
		assertNull(state.name());
		assertNull(state.description());
		assertNull(state.price());
		assertEquals(PlateMetadata.Type.ADVENTURE, state.type());
		assertEquals(new PlateMetadata(null, null, List.of(), PlateMetadata.Type.ADVENTURE, null),
				state.metadata());
	}

	@Test
	void freeTextIsTrimmedAndBounded() {
		PlateMetadataState state = fresh();
		assertThrows(IllegalArgumentException.class, () -> state.setName("   "),
				"blank names are rejected");
		assertThrows(IllegalArgumentException.class,
				() -> state.setName("n".repeat(PlateMetadata.MAX_NAME_LENGTH + 1)));
		assertThrows(IllegalArgumentException.class,
				() -> state.setDescription("d".repeat(PlateMetadata.MAX_DESCRIPTION_LENGTH + 1)));
		assertNull(state.name(), "a rejected value is never stored");
		assertNull(state.description());
	}

	@Test
	void tagsAddNormalizesAndRejectsDuplicates() {
		PlateMetadataState state = fresh();
		state.addTag(" Parkour ");
		assertEquals(List.of("parkour"), state.tags());
		assertThrows(IllegalArgumentException.class, () -> state.addTag("PARKOUR"),
				"a duplicate label (after normalization) is rejected");
		assertEquals(List.of("parkour"), state.tags(), "the rejected tag was not added");
	}

	@Test
	void tagsRemoveAndClear() {
		PlateMetadataState state = fresh();
		state.addTag("parkour");
		state.addTag("pvp");
		state.removeTag("PVP");
		assertEquals(List.of("parkour"), state.tags());
		assertThrows(IllegalArgumentException.class, () -> state.removeTag("pvp"),
				"removing a tag the plate does not have is rejected");
		state.clearTags();
		assertTrue(state.tags().isEmpty());
		state.clearTags(); // Clearing an empty tag list is fine.
	}

	@Test
	void tagsAreCapped() {
		PlateMetadataState state = fresh();
		for (int i = 0; i < PlateMetadata.MAX_TAGS; i++) {
			state.addTag("tag-" + i);
		}
		assertThrows(IllegalArgumentException.class, () -> state.addTag("one-too-many"));
		assertEquals(PlateMetadata.MAX_TAGS, state.tags().size());
	}

	@Test
	void badTagsAreRejected() {
		PlateMetadataState state = fresh();
		assertThrows(IllegalArgumentException.class, () -> state.addTag("no spaces"));
		assertThrows(IllegalArgumentException.class, () -> state.addTag(""));
		assertThrows(IllegalArgumentException.class, () -> state.removeTag("no.dots"));
	}

	@Test
	void nbtRoundTripsEveryField() {
		PlateMetadataState state = fresh();
		state.setName("The Ruined Shrine");
		state.setDescription("A short atmospheric adventure in an overgrown shrine.");
		state.addTag("adventure");
		state.addTag("exploration");
		state.setType(PlateMetadata.Type.BOTH);
		state.setPrice(120);

		NbtCompound nbt = state.writeNbt(new NbtCompound());
		PlateMetadataState read = PlateMetadataState.readNbt(nbt);
		assertEquals(state.metadata(), read.metadata(), "the state round-trips through its NBT");
	}

	@Test
	void nbtOfAnEmptyStateReadsBackEmpty() {
		PlateMetadataState read = PlateMetadataState.readNbt(
				fresh().writeNbt(new NbtCompound()));
		assertTrue(read.metadata().isEmpty());
		assertEquals(List.of(), read.tags());
	}

	@Test
	void setImportedStoresTheValuesAsTheyArrive() {
		// The import path stores file values unnormalized — a re-export
		// reproduces the file's own metadata.
		PlateMetadata imported = new PlateMetadata("Shrine", "Overgrown.", List.of("Parkour"),
				PlateMetadata.Type.ADVENTURE, 90);
		PlateMetadataState state = fresh();
		state.addTag("authored");
		state.setImported(imported);
		assertEquals(imported, state.metadata());
	}

	@Test
	void recommendAddsNormalizesUpdatesAndRemoves() {
		PlateMetadataState state = fresh();
		state.addRecommendedItem("minecraft:Stone_Sword", 1);
		state.addRecommendedItem("torch", 8);
		// Re-recommending updates the count instead of stacking a duplicate.
		state.addRecommendedItem("minecraft:stone_sword", 2);
		assertEquals(List.of(new PlateMetadata.RecommendedItem("stone_sword", 2),
				new PlateMetadata.RecommendedItem("torch", 8)), state.recommendedItems());

		assertThrows(IllegalArgumentException.class, () -> state.addRecommendedItem("stone_sword", 0),
				"counts below 1 are rejected");
		assertThrows(IllegalArgumentException.class,
				() -> state.addRecommendedItem("somemod:wand", 1),
				"foreign namespaces are rejected");

		state.removeRecommendedItem("MINECRAFT:torch");
		assertEquals(List.of(new PlateMetadata.RecommendedItem("stone_sword", 2)),
				state.recommendedItems());
		assertThrows(IllegalArgumentException.class, () -> state.removeRecommendedItem("torch"),
				"an item the plate does not recommend is rejected");

		state.clearRecommendedItems();
		assertEquals(List.of(), state.recommendedItems());
		assertTrue(state.metadata().isEmpty());
	}

	@Test
	void recommendedItemsRoundTripThroughNbt() {
		PlateMetadataState state = fresh();
		state.addRecommendedItem("stone_sword", 2);
		state.addRecommendedItem("torch", 8);
		PlateMetadataState read = PlateMetadataState.readNbt(state.writeNbt(new NbtCompound()));
		assertEquals(state.recommendedItems(), read.recommendedItems());
		assertEquals(state.metadata(), read.metadata());
	}

	@Test
	void setImportedCarriesRecommendedItems() {
		PlateMetadata imported = new PlateMetadata("Shrine", "Overgrown.", List.of("Parkour"),
				PlateMetadata.Type.ADVENTURE, 90,
				List.of(new PlateMetadata.RecommendedItem("stone_sword", 2)));
		PlateMetadataState state = fresh();
		state.addRecommendedItem("torch", 4);
		state.setImported(imported);
		assertEquals(List.of(new PlateMetadata.RecommendedItem("stone_sword", 2)),
				state.recommendedItems());
	}
}
