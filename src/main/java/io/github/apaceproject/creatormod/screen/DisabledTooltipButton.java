package io.github.apaceproject.creatormod.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * A vanilla {@link ButtonWidget} that only shows its tooltip while it is
 * disabled. Used to explain why an action is unavailable (e.g. exporting a
 * buildplate requires a singleplayer world).
 */
public class DisabledTooltipButton extends ButtonWidget {
	@Nullable
	private final Text disabledTooltip;

	public DisabledTooltipButton(int x, int y, int width, int height, Text message, PressAction onPress,
			@Nullable Text disabledTooltip) {
		super(x, y, width, height, message, onPress, DEFAULT_NARRATION_SUPPLIER);
		this.disabledTooltip = disabledTooltip;
	}

	@Override
	public void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		// ClickableWidget.render is final; it draws the widget via renderWidget and
		// then renders whatever tooltip is currently set, so picking the tooltip
		// here shows it exactly while the button is disabled.
		this.setTooltip(!this.active && this.disabledTooltip != null ? Tooltip.of(this.disabledTooltip) : null);
		super.renderWidget(context, mouseX, mouseY, delta);
	}
}
