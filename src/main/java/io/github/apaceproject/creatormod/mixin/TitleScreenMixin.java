package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.screen.ApaceMenuScreen;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds an "Apace Buildplate" button to the title screen: the fourth row of the
 * main button column (below Singleplayer / Multiplayer / Realms), so the
 * Buildplate library and world creation are reachable before any world is
 * open.
 *
 * <p>The vanilla layout keeps its rhythm: the main column uses 24px rows
 * (20px buttons + 4px gap), so our button slots in at the next 24px row; the
 * small bottom row (language / options / quit / accessibility) sits 16px below
 * the last main row in vanilla and is shifted down by one row to keep exactly
 * that 16px gap. The demo world layout is left untouched.
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
	private static final Text BUTTON_LABEL = Text.literal("Apace Buildplate");

	/** Row pitch of the main title-screen column: 20px button + 4px gap. */
	private static final int ROW_HEIGHT = 24;

	protected TitleScreenMixin(Text title) {
		super(title);
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void apace$addTitleButton(CallbackInfo ci) {
		if (this.client != null && this.client.isDemo()) {
			return; // The demo layout has its own rows; do not touch it.
		}
		// Vanilla init(): main column starts at height/4 + 48 with 24px rows —
		// singleplayer, multiplayer, realms — and the small bottom row
		// (language/options/quit/accessibility) sits at height/4 + 132.
		int mainColumnY = this.height / 4 + 48;
		int ourButtonY = mainColumnY + 3 * ROW_HEIGHT;
		int smallRowY = mainColumnY + 84;

		// Shift every widget of the small bottom row down one slot.
		for (Element element : this.children()) {
			if (element instanceof ClickableWidget widget && widget.getY() == smallRowY) {
				widget.setY(widget.getY() + ROW_HEIGHT);
			}
		}

		this.addDrawableChild(ButtonWidget.builder(BUTTON_LABEL,
				btn -> this.client.setScreen(new ApaceMenuScreen(this, false)))
				.dimensions(this.width / 2 - 100, ourButtonY, 200, 20)
				.build());
	}
}
