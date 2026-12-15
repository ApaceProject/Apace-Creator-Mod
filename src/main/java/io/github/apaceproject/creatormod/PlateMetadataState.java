package io.github.apaceproject.creatormod;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;
import org.jetbrains.annotations.Nullable;

/**
 * Per-plate community metadata, persisted in the world folder as
 * {@code data/apace_plate_metadata.dat}: the {@code /buildplate} authoring
 * values (display name, description, tags, type, suggested price) that travel
 * in the exported file's {@code buildplate_metadata.json}. Description, tags
 * and type are required for community publication — the export screen shows
 * which of them are still missing.
 *
 * <p>Same pattern as {@link ApaceState} and {@code AdventureState}: a
 * {@link PersistentState} created through a {@link PersistentState.Type} with
 * the command-storage data-fixer bucket (no fixers mangle our fields), read on
 * the server thread by the export screen and written by the {@code /buildplate}
 * commands. An imported file's metadata is stored here too (see
 * {@link #setImported}), so a re-exported plate carries it again.
 */
public class PlateMetadataState extends PersistentState {
	/** Id of this state inside the world's persistent state manager. */
	public static final String STATE_ID = "apace_plate_metadata";

	public static final PersistentState.Type<PlateMetadataState> TYPE = new PersistentState.Type<>(
			PlateMetadataState::new,
			PlateMetadataState::readNbt,
			DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	@Nullable private String name;
	@Nullable private String description;
	private List<String> tags = new ArrayList<>();
	@Nullable private String typeId;
	@Nullable private Integer price;
	private List<PlateMetadata.RecommendedItem> recommendedItems = new ArrayList<>();

	/** Fetches (or creates) this world's plate metadata state. Must be called on the server thread. */
	public static PlateMetadataState get(ServerWorld world) {
		return world.getPersistentStateManager().getOrCreate(TYPE, STATE_ID);
	}

	// Package-private so the NBT persistence round-trips in unit tests.
	static PlateMetadataState readNbt(NbtCompound nbt) {
		PlateMetadataState state = new PlateMetadataState();
		state.name = nbt.contains("name") ? nbt.getString("name") : null;
		state.description = nbt.contains("description") ? nbt.getString("description") : null;
		NbtList tags = nbt.getList("tags", NbtElement.STRING_TYPE);
		for (int i = 0; i < tags.size(); i++) {
			state.tags.add(tags.getString(i));
		}
		state.typeId = nbt.contains("type") ? nbt.getString("type") : null;
		state.price = nbt.contains("price") ? nbt.getInt("price") : null;
		NbtList recommended = nbt.getList("recommendedItems", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < recommended.size(); i++) {
			NbtCompound entry = recommended.getCompound(i);
			state.recommendedItems.add(new PlateMetadata.RecommendedItem(
					entry.getString("id"), Math.max(1, entry.getInt("count"))));
		}
		return state;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt) {
		if (this.name != null) {
			nbt.putString("name", this.name);
		}
		if (this.description != null) {
			nbt.putString("description", this.description);
		}
		if (!this.tags.isEmpty()) {
			NbtList tags = new NbtList();
			for (String tag : this.tags) {
				tags.add(NbtString.of(tag));
			}
			nbt.put("tags", tags);
		}
		if (this.typeId != null) {
			nbt.putString("type", this.typeId);
		}
		if (this.price != null) {
			nbt.putInt("price", this.price);
		}
		if (!this.recommendedItems.isEmpty()) {
			NbtList recommended = new NbtList();
			for (PlateMetadata.RecommendedItem item : this.recommendedItems) {
				NbtCompound entry = new NbtCompound();
				entry.putString("id", item.id());
				entry.putInt("count", item.count());
				recommended.add(entry);
			}
			nbt.put("recommendedItems", recommended);
		}
		return nbt;
	}

	/** The current values as an immutable snapshot (never null). */
	public PlateMetadata metadata() {
		return new PlateMetadata(this.name, this.description, List.copyOf(this.tags),
				PlateMetadata.Type.tryParse(this.typeId), this.price, List.copyOf(this.recommendedItems));
	}

	@Nullable public String name() {
		return this.name;
	}

	@Nullable public String description() {
		return this.description;
	}

	public List<String> tags() {
		return List.copyOf(this.tags);
	}

	@Nullable public PlateMetadata.Type type() {
		return PlateMetadata.Type.tryParse(this.typeId);
	}

	@Nullable public Integer price() {
		return this.price;
	}

	public void setName(String name) {
		this.name = requireText(name, "name", PlateMetadata.MAX_NAME_LENGTH);
		this.markDirty();
	}

	public void clearName() {
		this.name = null;
		this.markDirty();
	}

	public void setDescription(String description) {
		this.description = requireText(description, "description", PlateMetadata.MAX_DESCRIPTION_LENGTH);
		this.markDirty();
	}

	public void clearDescription() {
		this.description = null;
		this.markDirty();
	}

	public void setType(PlateMetadata.Type type) {
		this.typeId = type.id();
		this.markDirty();
	}

	public void setPrice(int price) {
		this.price = price;
		this.markDirty();
	}

	public void clearPrice() {
		this.price = null;
		this.markDirty();
	}

	/**
	 * Adds one tag ({@code /buildplate tags add}) — normalized (see
	 * {@link PlateMetadata#normalizeTag}); duplicate labels and a full tag
	 * list are rejected.
	 */
	public void addTag(String tag) {
		String normalized = PlateMetadata.normalizeTag(tag);
		if (this.tags.contains(normalized)) {
			throw new IllegalArgumentException("the plate already has the tag '" + normalized + "'");
		}
		if (this.tags.size() >= PlateMetadata.MAX_TAGS) {
			throw new IllegalArgumentException(
					"the plate already has " + PlateMetadata.MAX_TAGS + " tags — remove one first");
		}
		this.tags.add(normalized);
		this.markDirty();
	}

	/**
	 * Removes one tag ({@code /buildplate tags remove}) — normalized; a label
	 * the plate does not have is rejected.
	 */
	public void removeTag(String tag) {
		String normalized = PlateMetadata.normalizeTag(tag);
		if (!this.tags.remove(normalized)) {
			throw new IllegalArgumentException("the plate has no tag '" + normalized + "'");
		}
		this.markDirty();
	}

	/** Clears every tag ({@code /buildplate tags clear}). */
	public void clearTags() {
		if (!this.tags.isEmpty()) {
			this.tags.clear();
			this.markDirty();
		}
	}

	public List<PlateMetadata.RecommendedItem> recommendedItems() {
		return List.copyOf(this.recommendedItems);
	}

	/**
	 * Adds or updates one recommended item ({@code /buildplate recommend add}
	 * with the item held): the id is normalized (see
	 * {@link PlateMetadata#normalizeRecommendedItem}) and re-recommending an
	 * item updates its count instead of stacking a duplicate; a full list is
	 * rejected.
	 */
	public void addRecommendedItem(String id, int count) {
		String normalized = PlateMetadata.normalizeRecommendedItem(id);
		if (count < 1 || count > PlateMetadata.MAX_RECOMMENDED_COUNT) {
			throw new IllegalArgumentException("the recommended count must be between 1 and "
					+ PlateMetadata.MAX_RECOMMENDED_COUNT);
		}
		PlateMetadata.RecommendedItem existing = findRecommendedItem(normalized);
		if (existing != null) {
			// Re-recommending updates the count in place, keeping the list's order.
			this.recommendedItems.set(this.recommendedItems.indexOf(existing),
					new PlateMetadata.RecommendedItem(normalized, count));
		} else {
			if (this.recommendedItems.size() >= PlateMetadata.MAX_RECOMMENDED_ITEMS) {
				throw new IllegalArgumentException("the plate already recommends "
						+ PlateMetadata.MAX_RECOMMENDED_ITEMS + " items — remove one first");
			}
			this.recommendedItems.add(new PlateMetadata.RecommendedItem(normalized, count));
		}
		this.markDirty();
	}

	/**
	 * Removes one recommended item ({@code /buildplate recommend remove} with
	 * the item held) — normalized; an item the plate does not recommend is
	 * rejected.
	 */
	public void removeRecommendedItem(String id) {
		String normalized = PlateMetadata.normalizeRecommendedItem(id);
		if (findRecommendedItem(normalized) == null) {
			throw new IllegalArgumentException("the plate does not recommend '" + normalized + "'");
		}
		this.recommendedItems.remove(findRecommendedItem(normalized));
		this.markDirty();
	}

	/** Clears every recommended item ({@code /buildplate recommend clear}). */
	public void clearRecommendedItems() {
		if (!this.recommendedItems.isEmpty()) {
			this.recommendedItems.clear();
			this.markDirty();
		}
	}

	@Nullable
	private PlateMetadata.RecommendedItem findRecommendedItem(String id) {
		for (PlateMetadata.RecommendedItem item : this.recommendedItems) {
			if (item.id().equals(id)) {
				return item;
			}
		}
		return null;
	}

	/**
	 * Overwrites everything from an imported file's metadata: the values are
	 * stored exactly as they arrive — unvalidated and unnormalized — so a
	 * re-export reproduces the file's own metadata. The import flow runs on a
	 * freshly created (still empty) world, so nothing authored is lost.
	 */
	public void setImported(PlateMetadata metadata) {
		this.name = metadata.name();
		this.description = metadata.description();
		this.tags = new ArrayList<>(metadata.tags());
		this.typeId = metadata.type() == null ? null : metadata.type().id();
		this.price = metadata.price();
		this.recommendedItems = new ArrayList<>(metadata.recommendedItems());
		this.markDirty();
	}

	/**
	 * Trims and validates one free-text value; blank text and over-long text
	 * are rejected with a clean reason (the {@code /buildplate} commands
	 * surface it as the command error).
	 */
	private static String requireText(String text, String what, int maxLength) {
		String trimmed = text.trim();
		if (trimmed.isEmpty()) {
			throw new IllegalArgumentException(
					"the " + what + " text is empty — /buildplate clear " + what + " removes it");
		}
		if (trimmed.length() > maxLength) {
			throw new IllegalArgumentException("the " + what + " is longer than " + maxLength + " characters");
		}
		return trimmed;
	}
}
