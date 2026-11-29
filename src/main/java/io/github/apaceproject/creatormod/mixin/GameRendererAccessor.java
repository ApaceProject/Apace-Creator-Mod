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
 *
 * <p>Instance-style accessors: Mixin makes the target class implement this
 * interface at runtime, so call sites cast the renderer instance —
 * {@code ((GameRendererAccessor) renderer).getRenderHand()}. Static-style
 * accessors taking the instance as an argument are NOT a Mixin feature;
 * declaring them crashes mixin application at class load (0.3.4 regression,
 * fixed here).</p>
 */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
	@Accessor("renderHand")
	boolean getRenderHand();

	@Accessor("blockOutlineEnabled")
	boolean getBlockOutlineEnabled();
}
