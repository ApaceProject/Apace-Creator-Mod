package io.github.apaceproject.creatormod.adventure;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;
import org.jetbrains.annotations.Nullable;

/**
 * Per-world adventure authoring metadata, persisted in the world folder as
 * {@code data/apace_adventure.dat}: the {@code /adventure set} values (name,
 * author, rarity, chest position/carrier/cover, chest mode) plus, for worlds
 * created from an imported buildplate, the imported adventure document (its
 * rules are the fallback when the world has no adventure command blocks).
 */
public class AdventureState extends PersistentState {
	public static final String STATE_ID = "apace_adventure";

	public static final PersistentState.Type<AdventureState> TYPE = new PersistentState.Type<>(
			AdventureState::new,
			AdventureState::readNbt,
			DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	@Nullable private String name;
	@Nullable private String author;
	@Nullable private String rarityId;
	@Nullable private int[] chestPos;
	@Nullable private String chestCarrier;
	@Nullable private String chestCover;
	@Nullable private String chestModeId;
	@Nullable private String importedAdventure;

	public static AdventureState get(ServerWorld world) {
		return world.getPersistentStateManager().getOrCreate(TYPE, STATE_ID);
	}

	private static AdventureState readNbt(NbtCompound nbt) {
		AdventureState state = new AdventureState();
		state.name = nbt.contains("name") ? nbt.getString("name") : null;
		state.author = nbt.contains("author") ? nbt.getString("author") : null;
		state.rarityId = nbt.contains("rarity") ? nbt.getString("rarity") : null;
		state.chestPos = nbt.contains("chestX")
				? new int[]{nbt.getInt("chestX"), nbt.getInt("chestY"), nbt.getInt("chestZ")} : null;
		state.chestCarrier = nbt.contains("chestCarrier") ? nbt.getString("chestCarrier") : null;
		state.chestCover = nbt.contains("chestCover") ? nbt.getString("chestCover") : null;
		state.chestModeId = nbt.contains("chestMode") ? nbt.getString("chestMode") : null;
		state.importedAdventure = nbt.contains("importedAdventure") ? nbt.getString("importedAdventure") : null;
		return state;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt) {
		if (this.name != null) {
			nbt.putString("name", this.name);
		}
		if (this.author != null) {
			nbt.putString("author", this.author);
		}
		if (this.rarityId != null) {
			nbt.putString("rarity", this.rarityId);
		}
		if (this.chestPos != null) {
			nbt.putInt("chestX", this.chestPos[0]);
			nbt.putInt("chestY", this.chestPos[1]);
			nbt.putInt("chestZ", this.chestPos[2]);
		}
		if (this.chestCarrier != null) {
			nbt.putString("chestCarrier", this.chestCarrier);
		}
		if (this.chestCover != null) {
			nbt.putString("chestCover", this.chestCover);
		}
		if (this.chestModeId != null) {
			nbt.putString("chestMode", this.chestModeId);
		}
		if (this.importedAdventure != null) {
			nbt.putString("importedAdventure", this.importedAdventure);
		}
		return nbt;
	}

	@Nullable public String name() {
		return this.name;
	}

	@Nullable public String author() {
		return this.author;
	}

	@Nullable public String rarityId() {
		return this.rarityId;
	}

	@Nullable public int[] chestPos() {
		return this.chestPos;
	}

	@Nullable public String chestCarrier() {
		return this.chestCarrier;
	}

	@Nullable public String chestCover() {
		return this.chestCover;
	}

	@Nullable public String chestModeId() {
		return this.chestModeId;
	}

	@Nullable public String importedAdventure() {
		return this.importedAdventure;
	}

	public void setName(String name) {
		this.name = name;
		this.markDirty();
	}

	public void setAuthor(String author) {
		this.author = author;
		this.markDirty();
	}

	public void setRarity(String rarityId) {
		this.rarityId = Rarity.parse(rarityId).id();
		this.markDirty();
	}

	public void setChest(ServerWorld world, ChestMode mode) {
		if (this.chestPos == null || this.chestCarrier == null || this.chestCover == null) {
			throw new IllegalArgumentException("set the chest first: /adventure set chest <x> <y> <z> <carrier> <cover>");
		}
		this.chestModeId = mode.id();
		this.markDirty();
	}

	public void setChest(int x, int y, int z, String carrier, String cover, String modeId) {
		ChestSpec.parse(new Pos(x, y, z), carrier, cover, modeId);
		this.chestPos = new int[]{x, y, z};
		this.chestCarrier = carrier;
		this.chestCover = cover;
		this.chestModeId = ChestMode.parse(modeId).id();
		this.markDirty();
	}

	public void setImportedAdventure(String json, AdventureSpec spec) {
		this.importedAdventure = json;
		if (this.name == null) {
			this.name = spec.name();
		}
		if (this.author == null) {
			this.author = spec.author();
		}
		if (this.rarityId == null) {
			this.rarityId = spec.rarity().id();
		}
		if (this.chestPos == null && spec.chest() != null) {
			this.chestPos = new int[]{spec.chest().pos().x(), spec.chest().pos().y(), spec.chest().pos().z()};
			this.chestCarrier = spec.chest().carrier().toString();
			this.chestCover = spec.chest().cover().toString();
			this.chestModeId = spec.chest().mode().id();
		}
		this.markDirty();
		ApaceCreatorModClient.LOGGER.info("Stored imported adventure '{}'", spec.name());
	}
}
