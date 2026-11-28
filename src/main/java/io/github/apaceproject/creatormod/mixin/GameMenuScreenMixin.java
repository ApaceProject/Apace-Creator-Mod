package io.github.apaceproject.creatormod.mixin;

import io.github.apaceproject.creatormod.screen.ApaceMenuScreen;
import io.github.apaceproject.creatormod.screen.DisabledTooltipButton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the "Apace Buildplate" button to the pause menu (game menu).
 *
 * <p>Standard mod-menu pattern implemented defensively: the row holding the
 * exit button ("Save and Quit to Title" / "Disconnect") is located by scanning
 * the current children, every widget on that row is shifted down one slot and
 * our button is placed in the freed row. No index assumptions are made.
 */
@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin extends Screen {
	private static final Text BUTTON_LABEL = Text.literal("Apace Buildplate");
	private static final Text DISABLED_TOOLTIP = Text.literal(
			"Apace buildplates can only be prepared and exported in singleplayer worlds.");

	/** Row height used by the pause menu grid; shifting by this frees exactly one row. */
	private static final int ROW_HEIGHT = 24;
	/** Same dimensions as GameMenuScreen's full-width buttons (204 = 2x98 + gap). */
	private static final int BUTTON_WIDTH = 204;
	private static final int BUTTON_HEIGHT = 20;

	protected GameMenuScreenMixin(Text title) {
		super(title);
	}

	/**
	 * Injected at the tail of {@code initWidgets()}: by then all vanilla buttons
	 * have been added AND positioned (the grid is resolved inside that method),
	 * so row positions are final.
	 */
	@Inject(method = "initWidgets", at = @At("TAIL"))
	private void apace$addBuildplateButton(CallbackInfo ci) {
		int exitRowY = this.findExitRowY();
		if (exitRowY < 0) {
			return;
		}

		// Shift every widget sitting on the exit row down one row.
		for (Element element : this.children()) {
			if (element instanceof ClickableWidget widget && widget.getY() == exitRowY) {
				widget.setY(widget.getY() + ROW_HEIGHT);
			}
		}

		MinecraftClient client = this.client;
		// Exporting needs local world files: singleplayer only (an opened-to-LAN
		// world still counts, since its files stay on this machine).
		boolean singleplayer = client != null && client.isIntegratedServerRunning() && client.getCurrentServerEntry() == null;

		DisabledTooltipButton button = new DisabledTooltipButton(
				this.width / 2 - BUTTON_WIDTH / 2,
				exitRowY,
				BUTTON_WIDTH,
				BUTTON_HEIGHT,
				BUTTON_LABEL,
				btn -> client.setScreen(new ApaceMenuScreen(this, true)),
				singleplayer ? null : DISABLED_TOOLTIP);
		button.active = singleplayer;
		this.addDrawableChild(button);
	}

	/**
	 * Finds the Y coordinate of the pause menu's exit row: the row holding the
	 * "Save and Quit to Title" / "Disconnect" button. Matched by translation key
	 * so it works in every language; falls back to the lowest row of widgets
	 * (the exit button is always the bottom row in vanilla).
	 */
	private int findExitRowY() {
		int lowestY = -1;
		for (Element element : this.children()) {
			if (!(element instanceof ClickableWidget widget)) {
				continue;
			}
			if (isExitButtonMessage(widget.getMessage())) {
				return widget.getY();
			}
			lowestY = Math.max(lowestY, widget.getY());
		}
		return lowestY;
	}

	private static boolean isExitButtonMessage(Text message) {
		if (message.getContent() instanceof TranslatableTextContent content) {
			String key = content.getKey();
			return key.equals("menu.returnToMenu") || key.equals("menu.disconnect");
		}
		return false;
	}
}
