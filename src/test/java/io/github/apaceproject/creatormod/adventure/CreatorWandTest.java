package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.junit.jupiter.api.Test;

/**
 * The pure logic behind the creator wand: the click state machine (plain
 * click, first corner, completed area — with the exact position and area
 * syntax the trigger DSL uses), the chat message with its copy-to-clipboard
 * button, and the NBT marker that makes a stick the wand. (The registry-backed
 * ItemStack factory itself stays a thin wrapper — see build.gradle on the
 * test classpath.)
 */
class CreatorWandTest {
	@Test
	void plainClickReportsThePositionAndStoresItAsTheCorner() {
		CreatorWand.Outcome outcome = CreatorWand.click(null, new Pos(-3, 10, -3), false);
		assertEquals("Wand: -3 10 -3", outcome.report().line());
		assertEquals("-3 10 -3", outcome.report().copy());
		assertEquals(new Pos(-3, 10, -3), outcome.stored());
	}

	@Test
	void shiftClickWithoutACornerStartsAnArea() {
		CreatorWand.Outcome outcome = CreatorWand.click(null, new Pos(5, 12, 7), true);
		assertEquals("Wand first corner: 5 12 7 — shift+click the opposite corner for an area",
				outcome.report().line());
		assertEquals("5 12 7", outcome.report().copy());
		assertEquals(new Pos(5, 12, 7), outcome.stored());
	}

	@Test
	void shiftClickCompletesTheAreaFromTheStoredCorner() {
		// The area copy value is the exact two-position form the DSL uses
		// inside mobs.cleared(x1 y1 z1, x2 y2 z2) — pasting it right in works.
		CreatorWand.Outcome outcome = CreatorWand.click(new Pos(-3, 10, -3), new Pos(5, 12, 7), true);
		assertEquals("Wand area: -3 10 -3 .. 5 12 7", outcome.report().line());
		assertEquals("-3 10 -3, 5 12 7", outcome.report().copy());
		assertNull(outcome.stored(), "a completed area clears the corner — the next plain click starts fresh");
	}

	@Test
	void plainClickAfterAnAreaStartsAFreshCorner() {
		CreatorWand.Outcome outcome = CreatorWand.click(new Pos(-3, 10, -3), new Pos(0, 10, 0), false);
		assertEquals("Wand: 0 10 0", outcome.report().line());
		assertEquals(new Pos(0, 10, 0), outcome.stored(),
				"a plain click overwrites the remembered corner");
	}

	@Test
	void chatMessageCarriesAWorkingCopyButton() {
		Text message = CreatorWand.chatMessage(CreatorWand.click(null, new Pos(-3, 10, -3), false).report());
		assertEquals("Wand: -3 10 -3 [Copy -3 10 -3]", message.getString());
		assertEquals(1, message.getSiblings().size(), "the message is the line plus the copy button");
		Text button = message.getSiblings().get(0);
		ClickEvent clickEvent = button.getStyle().getClickEvent();
		assertEquals(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, "-3 10 -3"), clickEvent);
		assertEquals(Formatting.AQUA.getColorValue().intValue(), button.getStyle().getColor().getRgb(),
				"the copy button is aqua like the /adventure help commands");
	}

	@Test
	void theMarkerIsTheWandsNbtTag() {
		// The wand stack carries exactly {apace:{wand:1b}}; the marker decides
		// in isWand, so any stick marked that way (creative-mode NBT editing
		// included) works too.
		NbtCompound marker = CreatorWand.wandMarker();
		assertTrue(CreatorWand.isMarked(marker));
		assertEquals(true, marker.getBoolean(CreatorWand.WAND_KEY));
	}

	@Test
	void unmarkedAndForeignCompoundsAreNotTheWand() {
		assertFalse(CreatorWand.isMarked(null), "no apace compound at all");
		assertFalse(CreatorWand.isMarked(new NbtCompound()), "an empty apace compound");
		NbtCompound foreign = new NbtCompound();
		foreign.putBoolean("somethingElse", true);
		assertFalse(CreatorWand.isMarked(foreign), "a different key inside apace");
		NbtCompound wandFalse = new NbtCompound();
		wandFalse.putBoolean(CreatorWand.WAND_KEY, false);
		assertFalse(CreatorWand.isMarked(wandFalse), "wand must be 1b, not 0b");
	}
}
