package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceState;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Runtime mob freeze for buildplate worlds: in every world configured by this
 * mod (a fresh Buildplate template world or an imported buildplate — see
 * {@link ApaceState#isConfigured()}) {@link net.minecraft.entity.mob.MobEntity
 * mobs} do not run their AI, so a placed chicken simply stands where it was
 * put instead of wandering off or fleeing.
 *
 * <p><b>Runtime-only by design:</b> the freeze is a per-tick decision made in
 * {@code MobEntityMixin} — no mob NBT is ever mutated, so nothing about it can
 * leak into an exported {@code .buildplate}. In Minecraft Earth (where the
 * Apace server imports the plate) mobs always keep their clean, normal AI.
 * As an extra guarantee the exporter strips any {@code NoAI} flag from entity
 * NBT so exported mobs always walk in Earth (see
 * {@code BuildplateExporter#stripNoAi}).
 *
 * <p><b>Suspension:</b> the adventure playtest ({@code /adventure start})
 * suspends the freeze per world with {@link #suspend(ServerWorld)} — while an
 * adventure is armed the session simulates Minecraft Earth, where mobs wander
 * and fight normally. {@link #resume(ServerWorld)} brings the freeze back.
 */
public final class MobFreeze {
	/**
	 * Worlds whose freeze is currently suspended (an armed adventure
	 * playtest). Concurrent because arming/disarming can race mob ticks while
	 * the world is starting; membership is tiny (0 or 1 worlds).
	 */
	private static final Set<ServerWorld> SUSPENDED =
			Collections.newSetFromMap(new ConcurrentHashMap<>(2));

	private MobFreeze() {
	}

	/**
	 * Whether mob AI in the given world is frozen right now. Client worlds are
	 * never frozen (the client only mirrors what the server authority sends);
	 * on the server thread this is the one decision the AI-cancel mixin makes.
	 */
	public static boolean shouldFreeze(@Nullable World world) {
		if (!(world instanceof ServerWorld serverWorld)) {
			return false;
		}
		if (SUSPENDED.contains(serverWorld)) {
			return false;
		}
		return ApaceState.get(serverWorld).isConfigured();
	}

	/** Suspends the mob freeze in one world (adventure playtest armed). */
	public static void suspend(ServerWorld world) {
		SUSPENDED.add(world);
	}

	/** Brings the mob freeze back after a playtest ended. */
	public static void resume(ServerWorld world) {
		SUSPENDED.remove(world);
	}

	/** Whether the freeze is currently suspended in the given world. */
	public static boolean isSuspended(ServerWorld world) {
		return SUSPENDED.contains(world);
	}

	/**
	 * The pure freeze decision, kept separate so tests can lock the contract
	 * in without a live world: a world's mobs are frozen exactly when it is a
	 * configured buildplate world and no playtest is currently armed.
	 */
	static boolean decide(boolean configuredBuildplateWorld, boolean suspendedByPlaytest) {
		return configuredBuildplateWorld && !suspendedByPlaytest;
	}
}
