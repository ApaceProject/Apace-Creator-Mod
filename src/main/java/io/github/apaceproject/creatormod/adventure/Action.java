package io.github.apaceproject.creatormod.adventure;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One adventure action. Actions are serialized as a single object keyed by
 * the action name — exactly the Minecraft-Earth-style shape used in the
 * adventure JSON: {@code {"chest": {}}}, {@code {"setBlock": {...}}}.
 *
 * <p>One instance always carries exactly one action kind ({@link #type()}
 * decides which fields are meaningful); the builders are the only way to
 * construct valid instances.
 */
public final class Action {
	/** The action kinds (see docs/triggers.md for the full reference). */
	public enum Type {
		/** Reveal the hidden adventure chest (see {@code ChestSpec}). */
		CHEST("chest"),
		/** Change the block at {@code pos} to {@code block}. */
		SET_BLOCK("setBlock"),
		/** Remove the block at {@code pos}. */
		REMOVE_BLOCK("removeBlock"),
		/** Spawn {@code count} mobs of {@code type} at {@code pos}. */
		SPAWN_MOB("spawnMob"),
		/** Play a sound (optionally at a position, with volume/pitch). */
		PLAY_SOUND("playSound"),
		/** Show a chat message to every player on the plate. */
		MESSAGE("message");

		private final String id;

		Type(String id) {
			this.id = id;
		}

		/** The JSON/DSL id. */
		public String id() {
			return this.id;
		}

		/** Parses the JSON/DSL id. */
		public static Type parse(String id) {
			for (Type type : values()) {
				if (type.id.equals(id)) {
					return type;
				}
			}
			throw new IllegalArgumentException("'" + id + "' is not an action (chest, setBlock, "
					+ "removeBlock, spawnMob, playSound, message)");
		}
	}

	private final Type type;
	private final Pos pos;
	private final BlockSpec block;
	private final String mobType;
	private final int count;
	private final String sound;
	private final float volume;
	private final float pitch;
	private final String text;

	private Action(Type type, Pos pos, BlockSpec block, String mobType, int count, String sound,
			float volume, float pitch, String text) {
		this.type = type;
		this.pos = pos;
		this.block = block;
		this.mobType = mobType;
		this.count = count;
		this.sound = sound;
		this.volume = volume;
		this.pitch = pitch;
		this.text = text;
	}

	public static Action chest() {
		return new Action(Type.CHEST, null, null, null, 0, null, 1.0F, 1.0F, null);
	}

	public static Action setBlock(Pos pos, BlockSpec block) {
		Objects.requireNonNull(block, "block");
		return new Action(Type.SET_BLOCK, Objects.requireNonNull(pos, "pos"), block, null, 0, null, 1.0F, 1.0F, null);
	}

	public static Action removeBlock(Pos pos) {
		return new Action(Type.REMOVE_BLOCK, Objects.requireNonNull(pos, "pos"), null, null, 0, null, 1.0F, 1.0F, null);
	}

	public static Action spawnMob(String mobType, Pos pos, int count) {
		Objects.requireNonNull(mobType, "mobType");
		if (count < 1) {
			throw new IllegalArgumentException("mob spawn count must be at least 1, got " + count);
		}
		return new Action(Type.SPAWN_MOB, Objects.requireNonNull(pos, "pos"), null, mobType, count, null, 1.0F, 1.0F, null);
	}

	public static Action playSound(String sound, Pos pos, float volume, float pitch) {
		Objects.requireNonNull(sound, "sound");
		if (volume < 0.0F) {
			throw new IllegalArgumentException("sound volume must not be negative, got " + volume);
		}
		return new Action(Type.PLAY_SOUND, pos, null, null, 0, sound, volume, pitch, null);
	}

	public static Action message(String text) {
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("message text must not be empty");
		}
		return new Action(Type.MESSAGE, null, null, null, 0, null, 1.0F, 1.0F, text);
	}

	public Type type() {
		return this.type;
	}

	/** The block position (chest is position-less; every other kind has one). */
	public Pos pos() {
		return this.pos;
	}

	/** The block spec ({@code setBlock} only). */
	public BlockSpec block() {
		return this.block;
	}

	/** The mob entity id ({@code spawnMob} only). */
	public String mobType() {
		return this.mobType;
	}

	/** How many mobs to spawn ({@code spawnMob} only; default 1). */
	public int count() {
		return this.count == 0 && this.type == Type.SPAWN_MOB ? 1 : this.count;
	}

	/** The sound id ({@code playSound} only). */
	public String sound() {
		return this.sound;
	}

	/** The sound volume ({@code playSound} only; default 1.0). */
	public float volume() {
		return this.volume;
	}

	/** The sound pitch ({@code playSound} only; default 1.0). */
	public float pitch() {
		return this.pitch;
	}

	/** The message text ({@code message} only). */
	public String text() {
		return this.text;
	}

	@Override
	public boolean equals(Object object) {
		return object == this || object instanceof Action other
				&& other.type == this.type
				&& Objects.equals(other.pos, this.pos)
				&& Objects.equals(other.block, this.block)
				&& Objects.equals(other.mobType, this.mobType)
				&& other.count == this.count
				&& Objects.equals(other.sound, this.sound)
				&& Float.floatToIntBits(other.volume) == Float.floatToIntBits(this.volume)
				&& Float.floatToIntBits(other.pitch) == Float.floatToIntBits(this.pitch)
				&& Objects.equals(other.text, this.text);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.type, this.pos, this.block, this.mobType, this.count, this.sound,
				this.volume, this.pitch, this.text);
	}

	/** Debug form; the canonical serialization lives in {@code AdventureJson}. */
	@Override
	public String toString() {
		Map<String, Object> parts = new LinkedHashMap<>();
		parts.put("type", this.type.id());
		if (this.pos != null) {
			parts.put("pos", this.pos.toString());
		}
		if (this.block != null) {
			parts.put("block", this.block.toString());
		}
		if (this.mobType != null) {
			parts.put("mob", this.mobType + " x" + this.count());
		}
		if (this.sound != null) {
			parts.put("sound", this.sound);
		}
		if (this.text != null) {
			parts.put("text", this.text);
		}
		return parts.toString();
	}
}
