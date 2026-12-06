package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.util.MobFreeze;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Freezes mob AI in buildplate worlds: {@code tickNewAi} is vanilla's single
 * AI step for mobs — it ticks the goal and target selectors, the navigation
 * and the look/move/jump controls (and the per-mob {@code mobTick()} override,
 * which is where e.g. slime jumping or creeper swelling live). Cancelling it
 * at the head leaves the mob standing still without touching physics, so
 * gravity and collisions still behave normally — a chicken placed on a plate
 * just stands there instead of wandering off.
 *
 * <p>The freeze is a per-tick runtime decision ({@link MobFreeze#shouldFreeze})
 * — no NBT is ever written, so nothing about it can end up in an exported
 * {@code .buildplate}. See {@link io.github.apaceproject.creatormod.util.MobFreeze}
 * for the exact rules (configured buildplate worlds only, suspended while an
 * adventure playtest is armed).
 */
@Mixin(MobEntity.class)
public abstract class MobEntityMixin {
	@Inject(method = "tickNewAi", at = @At("HEAD"), cancellable = true)
	private void apace$freezeMobAi(CallbackInfo ci) {
		if (MobFreeze.shouldFreeze(((MobEntity) (Object) this).getWorld())) {
			ci.cancel();
		}
	}
}
