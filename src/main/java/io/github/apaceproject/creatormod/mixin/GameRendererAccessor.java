package io.github.apaceproject.creatormod.mixin;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Read access to the two private render-chrome fields of
 * {@code GameRenderer} (yarn 1.20.4+build.1): {@code renderHand} gates the
 * hand pass at the end of {@code renderWorld} ({@code setRenderHand} is
 * public, but there is no getter to restore a previous value), and
 * {@code blockOutlineEnabled} gates the targeted-block wireframe drawn inside
 * the world pass.
 */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
	@Accessor("renderHand")
	static boolean getRenderHand(GameRenderer renderer) {
		throw new AssertionError();
	}

	@Accessor("blockOutlineEnabled")
	static boolean getBlockOutlineEnabled(GameRenderer renderer) {
		throw new AssertionError();
	}
}
