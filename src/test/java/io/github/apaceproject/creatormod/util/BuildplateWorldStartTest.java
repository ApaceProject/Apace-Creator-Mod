package io.github.apaceproject.creatormod.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.junit.jupiter.api.Test;

/**
 * The join hint shown in buildplate worlds: the wording, and the link that
 * opens the site's Creator Mod documentation page. (The world detection and
 * the sending itself are server-side — see PlayerManagerMixin.)
 */
class BuildplateWorldStartTest {
	@Test
	void hintOpensTheSiteDocsPage() {
		Text hint = BuildplateWorldStart.adventuresHint();
		assertEquals("You can learn how to create adventures here: apaceproject.github.io/mod.html",
				hint.getString());
		assertEquals(1, hint.getSiblings().size(), "the hint is the lead-in plus the link");
		Text link = hint.getSiblings().get(0);
		assertEquals(new ClickEvent(ClickEvent.Action.OPEN_URL, "https://apaceproject.github.io/mod.html"),
				link.getStyle().getClickEvent(), "the link opens the stable site, not the /dev preview");
		assertEquals(Formatting.AQUA.getColorValue().intValue(), link.getStyle().getColor().getRgb(),
				"the link is aqua like the wand's copy button");
		assertTrue(link.getStyle().isUnderlined());
	}

	@Test
	void hintCarriesAHoverLabel() {
		HoverEvent hoverEvent = BuildplateWorldStart.adventuresHint().getSiblings().get(0).getStyle().getHoverEvent();
		assertNotNull(hoverEvent, "hovering the link says what it opens");
		assertEquals(HoverEvent.Action.SHOW_TEXT, hoverEvent.getAction());
	}
}
