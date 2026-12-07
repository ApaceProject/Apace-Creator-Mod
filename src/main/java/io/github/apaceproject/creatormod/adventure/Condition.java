package io.github.apaceproject.creatormod.adventure;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One rule's trigger condition. A condition is an <b>AND</b> over the parts
 * that are present; a condition with no parts at all never fires (a rule
 * needs at least one). Two kinds of parts exist:
 * <ul>
 *   <li><b>Latched events</b> ({@code blockMined}, {@code blockPlaced},
 *       {@code blockUsed}, {@code mobKilled}, {@code chestFound},
 *       {@code playerJoined}) — they become true when the event happens
 *       during play and stay true afterwards (the player mined the block
 *       once; that fact does not change if the block is replaced).</li>
 *   <li><b>Live state checks</b> ({@code blocks.cells}, {@code blockRemoved},
 *       {@code blockReplaced}, {@code mobsCleared}, {@code mobsClearedArea})
 *       — they are re-checked against the world every time the condition is
 *       evaluated, so e.g. a lever flipped back off stops matching
 *       {@code lever[powered=true]} again. The two {@code mobsCleared} checks
 *       are <b>armed</b> first: they only hold once at least one monster was
 *       actually seen on the plate / in the box during this session, so an
 *       empty plate (an adventure whose guardians spawn on join, or the very
 *       first tick before a spawn rule's mobs are counted) is not vacuously
 *       "cleared".</li>
 * </ul>
 *
 * <p>Pure Java on purpose: evaluation runs against {@link WorldProbe} and
 * {@link EventLog}, so the whole trigger logic is unit-testable without a
 * live world (the playtest engine just feeds real world state in).
 */
public final class Condition {
	/** Live: every listed cell must hold the matching block state ({@code is}). */
	private final List<Cell> blockCells;
	/** Latched: the player mined a block at each listed position. */
	private final List<Pos> blockMined;
	/** Latched: the player placed a block at each listed position. */
	private final List<Pos> blockPlaced;
	/** Latched: the player interacted with (right-clicked) each listed position. */
	private final List<Pos> blockUsed;
	/** Live: the block at each listed position is air now. */
	private final List<Pos> blockRemoved;
	/** Live: the block at each position is now the given state. */
	private final List<Replacement> blockReplaced;
	/** Latched: the mob with each given UUID was killed. */
	private final List<String> mobKilled;
	/** Live: no monsters are alive anywhere on the plate. */
	private final Boolean mobsCleared;
	/** Live: no monsters are alive inside the box from {@code from} to {@code to}. */
	private final Area mobsClearedArea;
	/** Latched: the hidden chest was found (cover dug through / uncovered). */
	private final Boolean chestFound;
	/** Latched: any player set foot inside the plate bounds. */
	private final Boolean playerJoined;

	private Condition(Builder builder) {
		this.blockCells = List.copyOf(builder.blockCells);
		this.blockMined = List.copyOf(builder.blockMined);
		this.blockPlaced = List.copyOf(builder.blockPlaced);
		this.blockUsed = List.copyOf(builder.blockUsed);
		this.blockRemoved = List.copyOf(builder.blockRemoved);
		this.blockReplaced = List.copyOf(builder.blockReplaced);
		this.mobKilled = List.copyOf(builder.mobKilled);
		this.mobsCleared = builder.mobsCleared;
		this.mobsClearedArea = builder.mobsClearedArea;
		this.chestFound = builder.chestFound;
		this.playerJoined = builder.playerJoined;
	}

	public List<Cell> blockCells() {
		return this.blockCells;
	}

	public List<Pos> blockMined() {
		return this.blockMined;
	}

	public List<Pos> blockPlaced() {
		return this.blockPlaced;
	}

	public List<Pos> blockUsed() {
		return this.blockUsed;
	}

	public List<Pos> blockRemoved() {
		return this.blockRemoved;
	}

	public List<Replacement> blockReplaced() {
		return this.blockReplaced;
	}

	public List<String> mobKilled() {
		return this.mobKilled;
	}

	public Boolean mobsCleared() {
		return this.mobsCleared;
	}

	public Area mobsClearedArea() {
		return this.mobsClearedArea;
	}

	public Boolean chestFound() {
		return this.chestFound;
	}

	public Boolean playerJoined() {
		return this.playerJoined;
	}

	/** A condition with no parts never fires. */
	public boolean isEmpty() {
		return this.blockCells.isEmpty() && this.blockMined.isEmpty() && this.blockPlaced.isEmpty()
				&& this.blockUsed.isEmpty() && this.blockRemoved.isEmpty() && this.blockReplaced.isEmpty()
				&& this.mobKilled.isEmpty() && this.mobsCleared == null && this.mobsClearedArea == null
				&& this.chestFound == null && this.playerJoined == null;
	}

	@Override
	public boolean equals(Object object) {
		return object == this || object instanceof Condition other
				&& other.blockCells.equals(this.blockCells)
				&& other.blockMined.equals(this.blockMined)
				&& other.blockPlaced.equals(this.blockPlaced)
				&& other.blockUsed.equals(this.blockUsed)
				&& other.blockRemoved.equals(this.blockRemoved)
				&& other.blockReplaced.equals(this.blockReplaced)
				&& other.mobKilled.equals(this.mobKilled)
				&& Objects.equals(other.mobsCleared, this.mobsCleared)
				&& Objects.equals(other.mobsClearedArea, this.mobsClearedArea)
				&& Objects.equals(other.chestFound, this.chestFound)
				&& Objects.equals(other.playerJoined, this.playerJoined);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.blockCells, this.blockMined, this.blockPlaced, this.blockUsed,
				this.blockRemoved, this.blockReplaced, this.mobKilled, this.mobsCleared,
				this.mobsClearedArea, this.chestFound, this.playerJoined);
	}

	/**
	 * Whether every present part holds right now. Latched event parts ask
	 * {@code events}; live parts ask {@code probe}.
	 */
	public boolean satisfied(WorldProbe probe, EventLog events) {
		for (Cell cell : this.blockCells) {
			if (!cell.is().matches(probe.blockAt(cell.pos()))) {
				return false;
			}
		}
		for (Pos pos : this.blockMined) {
			if (!events.mined().contains(pos)) {
				return false;
			}
		}
		for (Pos pos : this.blockPlaced) {
			if (!events.placed().contains(pos)) {
				return false;
			}
		}
		for (Pos pos : this.blockUsed) {
			if (!events.used().contains(pos)) {
				return false;
			}
		}
		for (Pos pos : this.blockRemoved) {
			if (!BlockSpec.air().matches(probe.blockAt(pos))) {
				return false;
			}
		}
		for (Replacement replacement : this.blockReplaced) {
			if (!replacement.with().matches(probe.blockAt(replacement.pos()))) {
				return false;
			}
		}
		for (String uuid : this.mobKilled) {
			if (!events.killed().contains(uuid)) {
				return false;
			}
		}
		if (this.mobsCleared != null && (!events.monstersSeenOnPlate() || probe.monstersInPlate() > 0)) {
			return false;
		}
		if (this.mobsClearedArea != null && (!events.monstersSeenInArea(this.mobsClearedArea)
				|| probe.monstersInArea(this.mobsClearedArea.from(), this.mobsClearedArea.to()) > 0)) {
			return false;
		}
		if (this.chestFound != null && !events.chestFound()) {
			return false;
		}
		if (this.playerJoined != null && !events.playerJoined()) {
			return false;
		}
		return true;
	}

	/** One live block-state check: at {@code pos} the block matches {@code is}. */
	public record Cell(Pos pos, BlockSpec is) {
	}

	/** One live replacement check: at {@code pos} the block is now {@code with}. */
	public record Replacement(Pos pos, BlockSpec with) {
	}

	/** A plate-relative axis-aligned box between {@code from} and {@code to}. */
	public record Area(Pos from, Pos to) {
	}

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private final List<Cell> blockCells = new ArrayList<>();
		private final List<Pos> blockMined = new ArrayList<>();
		private final List<Pos> blockPlaced = new ArrayList<>();
		private final List<Pos> blockUsed = new ArrayList<>();
		private final List<Pos> blockRemoved = new ArrayList<>();
		private final List<Replacement> blockReplaced = new ArrayList<>();
		private final List<String> mobKilled = new ArrayList<>();
		private Boolean mobsCleared;
		private Area mobsClearedArea;
		private Boolean chestFound;
		private Boolean playerJoined;

		private Builder() {
		}

		public Builder blockCell(Pos pos, BlockSpec is) {
			this.blockCells.add(new Cell(pos, is));
			return this;
		}

		public Builder blockCell(Pos pos, String is) {
			return this.blockCell(pos, BlockSpec.parse(is));
		}

		public Builder blockMined(Pos pos) {
			this.blockMined.add(pos);
			return this;
		}

		public Builder blockPlaced(Pos pos) {
			this.blockPlaced.add(pos);
			return this;
		}

		public Builder blockUsed(Pos pos) {
			this.blockUsed.add(pos);
			return this;
		}

		public Builder blockRemoved(Pos pos) {
			this.blockRemoved.add(pos);
			return this;
		}

		public Builder blockReplaced(Pos pos, BlockSpec with) {
			this.blockReplaced.add(new Replacement(pos, with));
			return this;
		}

		public Builder blockReplaced(Pos pos, String with) {
			return this.blockReplaced(pos, BlockSpec.parse(with));
		}

		public Builder mobKilled(String uuid) {
			this.mobKilled.add(uuid);
			return this;
		}

		public Builder mobsCleared() {
			this.mobsCleared = true;
			return this;
		}

		public Builder mobsClearedArea(Pos from, Pos to) {
			this.mobsClearedArea = new Area(from, to);
			return this;
		}

		public Builder chestFound() {
			this.chestFound = true;
			return this;
		}

		public Builder playerJoined() {
			this.playerJoined = true;
			return this;
		}

		public Condition build() {
			return new Condition(this);
		}
	}

	/** Read-only view of the world's live state the trigger parts check against. */
	public interface WorldProbe {
		/** The canonical state string at the given position (e.g. {@code minecraft:lever[powered=true]}). */
		String blockAt(Pos pos);

		/** How many monsters are alive anywhere on the plate. */
		int monstersInPlate();

		/** How many monsters are alive inside the given plate-relative box. */
		int monstersInArea(Pos from, Pos to);

		/**
		 * How many players are inside the plate bounds right now (the same
		 * footprint the plate-wide monster checks use) — {@code player.joined()}
		 * latches the first tick this is above zero.
		 */
		int playersOnPlate();
	}

	/** The latched events of one playtest session. */
	public static final class EventLog {
		private final Set<Pos> mined = new LinkedHashSet<>();
		private final Set<Pos> placed = new LinkedHashSet<>();
		private final Set<Pos> used = new LinkedHashSet<>();
		private final Set<String> killed = new LinkedHashSet<>();
		private final Set<Area> areasWithMonsters = new LinkedHashSet<>();
		private volatile boolean chestFound;
		private volatile boolean playerJoined;
		private volatile boolean monstersOnPlate;

		public void noteMined(Pos pos) {
			this.mined.add(pos);
		}

		public void notePlaced(Pos pos) {
			this.placed.add(pos);
		}

		public void noteUsed(Pos pos) {
			this.used.add(pos);
		}

		public void noteKilled(String uuid) {
			this.killed.add(uuid);
		}

		/** Primes the plate-wide {@code mobsCleared} arm (a monster is on the plate right now). */
		public void noteMonstersOnPlate() {
			this.monstersOnPlate = true;
		}

		/** Primes the {@code mobsClearedArea} arm for one box (a monster is in it right now). */
		public void noteMonstersInArea(Area area) {
			this.areasWithMonsters.add(area);
		}

		public void noteChestFound() {
			this.chestFound = true;
		}

		public void notePlayerJoined() {
			this.playerJoined = true;
		}

		public Set<Pos> mined() {
			return new HashSet<>(this.mined);
		}

		public Set<Pos> placed() {
			return new HashSet<>(this.placed);
		}

		public Set<Pos> used() {
			return new HashSet<>(this.used);
		}

		public Set<String> killed() {
			return new HashSet<>(this.killed);
		}

		public boolean chestFound() {
			return this.chestFound;
		}

		public boolean playerJoined() {
			return this.playerJoined;
		}

		/** Whether at least one monster was seen on the plate during this session. */
		public boolean monstersSeenOnPlate() {
			return this.monstersOnPlate;
		}

		/** Whether at least one monster was seen inside the given box during this session. */
		public boolean monstersSeenInArea(Area area) {
			return this.areasWithMonsters.contains(area);
		}
	}
}
