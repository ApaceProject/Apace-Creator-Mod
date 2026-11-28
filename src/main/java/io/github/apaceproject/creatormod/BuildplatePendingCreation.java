package io.github.apaceproject.creatormod;

import java.nio.file.Path;
import org.jetbrains.annotations.Nullable;

/**
 * Hand-off between the world creation UI (client thread) and the integrated
 * server's first tick (server thread): describes the buildplate world that is
 * being created, so the world-start hook can lay out the plate ground or inject
 * an imported buildplate ZIP exactly once.
 *
 * <p>Lifecycle:
 * <ul>
 *   <li>Cleared when a fresh {@code CreateWorldScreen} opens
 *       (see {@code CreateWorldScreenMixin}).</li>
 *   <li>Kept up to date by the world-tab mixin whenever the Buildplate world
 *       type is selected (size cycling button and picked library ZIP).</li>
 *   <li>Consumed exactly once by the integrated server start hook
 *       ({@code BuildplateWorldStart}).</li>
 * </ul>
 */
public final class BuildplatePendingCreation {
	/** The creation pending at the moment: a plate size plus an optional ZIP to import. */
	public record Pending(int size, @Nullable Path zipPath, @Nullable String zipName) {
		public boolean hasZip() {
			return this.zipPath != null;
		}
	}

	private static volatile @Nullable Pending pending;

	private BuildplatePendingCreation() {
	}

	/** Replaces the pending creation (or drops the ZIP part when {@code zipPath} is null). */
	public static void set(int size, @Nullable Path zipPath, @Nullable String zipName) {
		pending = new Pending(size, zipPath, zipPath != null ? zipName : null);
	}

	/** Updates only the plate size, keeping a previously picked ZIP import intact. */
	public static void setSize(int size) {
		Pending current = pending;
		if (current != null) {
			pending = new Pending(size, current.zipPath(), current.zipName());
		} else {
			pending = new Pending(size, null, null);
		}
	}

	/** Sets a ZIP import; {@code size} must come from the ZIP's own metadata. */
	public static void setImport(Path zipPath, String zipName, int size) {
		pending = new Pending(size, zipPath, zipName);
	}

	/** Clears a picked ZIP, falling back to a freshly generated plate of the given size. */
	public static void clearImport(int size) {
		Pending current = pending;
		if (current != null && current.hasZip()) {
			pending = new Pending(size, null, null);
		} else if (current == null) {
			pending = new Pending(size, null, null);
		}
	}

	/** Clears everything (fresh world creation screen / non-buildplate world type). */
	public static void reset() {
		pending = null;
	}

	/** Read-only peek, used by the UI. */
	public static @Nullable Pending peek() {
		return pending;
	}

	/** Atomically takes the pending creation; returns null when nothing is pending. */
	public static @Nullable Pending consume() {
		Pending current = pending;
		pending = null;
		return current;
	}
}
