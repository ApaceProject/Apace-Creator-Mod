package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.adventure.AdventureRuntime;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adventure playtest events from player interactions: mined blocks (also the
 * cover dug through — finds the chest), used blocks (right-click) and placed
 * blocks. All hooks are no-ops unless a playtest is armed in that world.
 */
@Mixin(ServerPlayerInteractionManager.class)
public abstract class ServerPlayerInteractionManagerMixin {
	@Shadow
	protected ServerWorld world;

	@Inject(method = "tryBreakBlock", at = @At("RETURN"))
	private void apace$onBlockMined(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			AdventureRuntime.onBlockMined(this.world, pos);
		}
	}

	@Inject(method = "interactBlock", at = @At("RETURN"))
	private void apace$onBlockUsed(ServerPlayerEntity player, World world, ItemStack stack, Hand hand,
			BlockHitResult hitResult, CallbackInfoReturnable<ActionResult> cir) {
		ActionResult result = cir.getReturnValue();
		if (!result.isAccepted()) {
			return;
		}
		BlockPos pos = hitResult.getBlockPos();
		if (!(world instanceof net.minecraft.server.world.ServerWorld serverWorld)) {
			return;
		}
		AdventureRuntime.onBlockUsed(serverWorld, pos);
		// Placement detection: the block (type) at the clicked cell or the
		// adjacent face cell changed during the accepted interaction.
		if (stack.getItem() instanceof net.minecraft.item.BlockItem) {
			Direction side = hitResult.getSide();
			BlockPos adjacent = pos.offset(side);
			if (serverWorld.getBlockState(adjacent).isAir()) {
				// placing into air against the face — that cell is the placement
				AdventureRuntime.onBlockPlaced(serverWorld, adjacent);
			} else {
				AdventureRuntime.onBlockPlaced(serverWorld, pos);
			}
		}
	}
}
