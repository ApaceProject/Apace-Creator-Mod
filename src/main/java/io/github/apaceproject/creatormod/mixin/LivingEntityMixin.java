package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.adventure.AdventureRuntime;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adventure playtest event: a mob died. Latches {@code mob.killed(<uuid>)}
 * and re-evaluates {@code mobs.cleared} rules.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "onDeath", at = @At("HEAD"))
	private void apace$onMobDeath(DamageSource source, CallbackInfo ci) {
		if ((Object) this instanceof net.minecraft.entity.mob.MobEntity mob) {
			AdventureRuntime.onMobKilled(mob.getWorld(), mob.getUuid());
		}
	}
}
