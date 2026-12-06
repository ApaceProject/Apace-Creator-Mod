package io.github.apaceproject.creatormod.adventure;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One armed playtest session: evaluates the adventure's rules until they all
 * fired, against a {@link Condition.WorldProbe} (live world state) plus the
 * {@link Condition.EventLog} (latched events), executing fired actions
 * through {@link ActionExecutor}.
 *
 * <p>Pure logic on purpose — the Minecraft side only wires a real probe and
 * executor in (see {@code AdventureRuntime}), so rule evaluation is
 * unit-testable without a live world.
 */
public final class AdventureSession {
	private final AdventureSpec spec;
	private final Condition.WorldProbe probe;
	private final ActionExecutor executor;
	private final Condition.EventLog events = new Condition.EventLog();
	private final Set<String> firedRules = new LinkedHashSet<>();
	private boolean started;

	public AdventureSession(AdventureSpec spec, Condition.WorldProbe probe, ActionExecutor executor) {
		this.spec = spec;
		this.probe = probe;
		this.executor = executor;
	}

	public AdventureSpec spec() {
		return this.spec;
	}

	/** Runs the adventure's start actions (once — repeated calls are no-ops). */
	public void begin() {
		if (this.started) {
			return;
		}
		this.started = true;
		for (Action action : this.spec.start()) {
			this.executor.execute(action);
		}
	}

	/**
	 * One evaluation pass: every unfired rule whose condition holds right now
	 * fires its actions exactly once.
	 */
	public void tick() {
		for (Rule rule : this.spec.rules()) {
			if (this.firedRules.contains(rule.id())) {
				continue;
			}
			if (rule.when().satisfied(this.probe, this.events)) {
				this.firedRules.add(rule.id());
				for (Action action : rule.then()) {
					this.executor.execute(action);
				}
			}
		}
	}

	// --- latched events fed by the game hooks -------------------------------

	/** A player mined a block (the cover dug through also finds the chest). */
	public void noteBlockMined(Pos pos) {
		this.events.noteMined(pos);
		if (this.spec.chest() != null && this.spec.chest().pos().equals(pos)) {
			this.events.noteChestFound();
		}
	}

	public void noteBlockPlaced(Pos pos) {
		this.events.notePlaced(pos);
	}

	public void noteBlockUsed(Pos pos) {
		this.events.noteUsed(pos);
	}

	public void noteMobKilled(String uuid) {
		this.events.noteKilled(uuid);
	}

	/** Direct latch for imported/synthetic sessions. */
	public void noteChestFound() {
		this.events.noteChestFound();
	}

	// --- status ---------------------------------------------------------------

	/** Which rule ids have already fired (in firing order). */
	public Set<String> firedRules() {
		return new LinkedHashSet<>(this.firedRules);
	}

	public boolean chestFound() {
		return this.events.chestFound();
	}

	public List<Rule> pendingRules() {
		return this.spec.rules().stream().filter(rule -> !this.firedRules.contains(rule.id())).toList();
	}

	/** Executes one action; the Minecraft implementation does the real work. */
	public interface ActionExecutor {
		void execute(Action action);
	}
}
