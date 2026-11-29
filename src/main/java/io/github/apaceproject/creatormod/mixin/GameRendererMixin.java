package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.util.BuildplatePreview;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The buildplate preview grab point: the tail of
 * {@code GameRenderer#renderWorld(float, long, MatrixStack)}.
 *
 * <p>That exact point has a pure-world frame on the main framebuffer: the
 * world (terrain, entities, sky) and — normally — the first-person hand are
 * drawn inside {@code renderWorld}, while the HUD and the open screen are
 * drawn later by {@code GameRenderer#render}. The preview flow additionally
 * hides the hand ({@code GameRenderer#setRenderHand}, gated by the private
 * {@code renderHand} field right before the hand pass) and the HUD
 * ({@code GameOptions#hudHidden}), so the grabbed frame contains nothing but
 * the world. The hook itself is guarded: it is one volatile read per idle
 * frame and never lets a capture error escape into world rendering.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "renderWorld", at = @At("TAIL"))
	private void apace$onWorldRendered(float tickDelta, long limitTime, MatrixStack matrices,
			CallbackInfo ci) {
		BuildplatePreview.onWorldRendered(MinecraftClient.getInstance());
	}
}
