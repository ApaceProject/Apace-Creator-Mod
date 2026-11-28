package io.github.apaceproject.creatormod;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

/**
 * Per-world buildplate configuration, persisted in the world folder as
 * {@code data/apace_creator.dat}.
 *
 * <p>Written by the world-start hook when a Buildplate world is set up (see
 * {@code BuildplateWorldStart}) and read by the hub and export screens. Only
 * meaningful once {@link #configured} is {@code true}.
 */
public class ApaceState extends PersistentState {
	/** Id of this state inside the world's persistent state manager. */
	public static final String STATE_ID = "apace_creator";

	public static final int DEFAULT_SIZE = 32;
	/**
	 * Fallback ground offset for states without stored data; Buildplate worlds
	 * write the real offset ({@code BuildplatePresets.PLATE_OFFSET} for freshly
	 * created worlds, the imported metadata for imported buildplates).
	 */
	public static final int DEFAULT_OFFSET = 63;
	public static final int MIN_OFFSET = 0;
	public static final int MAX_OFFSET = 200;

	/**
	 * 1.20.4 persistent states are created through a {@link PersistentState.Type}
	 * record carrying a constructor, a deserializer and a data fixer reference.
	 * The command-storage reference is used because it is the "arbitrary mod
	 * compound" bucket: it applies no fixers that could mangle our fields, and
	 * the file is always written with the current save version anyway.
	 */
	public static final PersistentState.Type<ApaceState> TYPE = new PersistentState.Type<>(
			ApaceState::new,
			ApaceState::readNbt,
			DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private int size = DEFAULT_SIZE;
	private int offset = DEFAULT_OFFSET;
	private boolean night = false;
	private boolean configured = false;

	/** Fetches (or creates) this world's buildplate state. Must be called on the server thread. */
	public static ApaceState get(ServerWorld overworld) {
		return overworld.getPersistentStateManager().getOrCreate(TYPE, STATE_ID);
	}

	private static ApaceState readNbt(NbtCompound nbt) {
		ApaceState state = new ApaceState();
		state.size = nbt.getInt("size");
		state.offset = nbt.getInt("offset");
		state.night = nbt.getBoolean("night");
		state.configured = nbt.getBoolean("configured");
		return state;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt) {
		nbt.putInt("size", this.size);
		nbt.putInt("offset", this.offset);
		nbt.putBoolean("night", this.night);
		nbt.putBoolean("configured", this.configured);
		return nbt;
	}

	/** Applies new values and marks the state dirty (call {@code manager.save()} to flush). */
	public void apply(int size, int offset, boolean night, boolean configured) {
		this.size = size;
		this.offset = offset;
		this.night = night;
		this.configured = configured;
		this.markDirty();
	}

	/** Thread-safe read-only copy handed from the server thread to the client screens. */
	public record Snapshot(int size, int offset, boolean night, boolean configured) {
	}

	public Snapshot snapshot() {
		return new Snapshot(this.size, this.offset, this.night, this.configured);
	}

	public int getSize() {
		return this.size;
	}

	public int getOffset() {
		return this.offset;
	}

	public boolean isNight() {
		return this.night;
	}

	public boolean isConfigured() {
		return this.configured;
	}
}
