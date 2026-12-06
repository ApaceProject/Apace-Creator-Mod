package io.github.apaceproject.creatormod.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Round-trips the adventure JSON schema, including the exact Minecraft-Earth
 * style example the Apace ecosystem builds on (docs/triggers.md shows the
 * same document's rule shapes).
 */
class AdventureJsonTest {
	/** The reference document: "The Lever Cellar" (schema, format 1). */
	private static final String LEVER_CELLAR_JSON = """
			{ "format": 1, "template": "the_lever_cellar", "name": "The Lever Cellar",
			  "author": "KotPasztet", "rarity": "rare",
			  "chest": { "pos": [1,1,-2], "carrier": "minecraft:ochre_froglight[axis=z]", "cover": "minecraft:cobblestone" },
			  "rules": [ { "id": "chest",
			    "when": { "blocks": { "cells": [ { "pos": [-3,-6,-3], "is": "minecraft:lever[powered=true]" } ] }, "mobsCleared": true },
			    "then": [ { "chest": {} } ] } ] }
			""";

	@Test
	void parsesTheLeverCellarExample() {
		AdventureSpec spec = AdventureJson.parse(LEVER_CELLAR_JSON);
		assertEquals(1, spec.format());
		assertEquals("the_lever_cellar", spec.template());
		assertEquals("The Lever Cellar", spec.name());
		assertEquals("KotPasztet", spec.author());
		assertEquals(Rarity.RARE, spec.rarity());
		assertEquals(new Pos(1, 1, -2), spec.chest().pos());
		assertEquals("minecraft:ochre_froglight[axis=z]", spec.chest().carrier().toString());
		assertEquals("minecraft:cobblestone", spec.chest().cover().toString());
		assertEquals(1, spec.rules().size());
		Rule rule = spec.rules().get(0);
		assertEquals("chest", rule.id());
		assertEquals(1, rule.when().blockCells().size());
		assertEquals(new Pos(-3, -6, -3), rule.when().blockCells().get(0).pos());
		assertEquals("minecraft:lever[powered=true]", rule.when().blockCells().get(0).is().toString());
		assertEquals(true, rule.when().mobsCleared());
		assertEquals(Action.Type.CHEST, rule.then().get(0).type());
	}

	@Test
	void roundTripsEveryTriggerAndActionKind() {
		AdventureSpec spec = new AdventureSpec(
				AdventureSpec.FORMAT,
				"template_id",
				"Kitchen Sink",
				"An Author",
				Rarity.EPIC,
				new ChestSpec(new Pos(0, 8, 0), BlockSpec.parse("minecraft:gilded_blackstone"),
						BlockSpec.parse("minecraft:gravel")),
				List.of(
						new Rule("cb_0_10_0", Condition.builder()
								.blockCell(new Pos(1, 1, 1), BlockSpec.parse("minecraft:lever[powered=true]"))
								.blockMined(new Pos(2, 1, 2))
								.blockPlaced(new Pos(3, 1, 3))
								.blockUsed(new Pos(4, 1, 4))
								.blockRemoved(new Pos(5, 1, 5))
								.blockReplaced(new Pos(6, 1, 6), BlockSpec.parse("minecraft:stone"))
								.mobKilled("123e4567-e89b-12d3-a456-426614174000")
								.mobsClearedArea(new Pos(-16, -64, -16), new Pos(16, 320, 16))
								.chestFound()
								.playerJoined()
								.build(),
								List.of(
										Action.chest(),
										Action.setBlock(new Pos(7, 1, 7), BlockSpec.parse("minecraft:oak_planks")),
										Action.removeBlock(new Pos(8, 1, 8)),
										Action.spawnMob("minecraft:zombie", new Pos(9, 1, 9), 3),
										Action.playSound("minecraft:block.note_block.pling", null, 1.0F, 1.0F),
										Action.message("It is open!")))));

		String json = AdventureJson.write(spec);
		AdventureSpec parsed = AdventureJson.parse(json);
		assertEquals(spec, parsed);
	}

	@Test
	void serializesCompactWithTheSchemaFieldOrder() {
		AdventureSpec spec = new AdventureSpec(AdventureSpec.FORMAT, "t", "N", null, Rarity.COMMON,
				null, List.of());
		String json = AdventureJson.write(spec);
		assertEquals("{\"format\":1,\"template\":\"t\",\"name\":\"N\",\"rarity\":\"common\","
				+ "\"rules\":[]}", json);
	}

	@Test
	void roundTripsThroughTheDslPipelineToo() {
		AdventureSpec spec = new AdventureSpec(AdventureSpec.FORMAT, "t", "N", null, Rarity.COMMON,
				null,
				List.of(new Rule("cb_1_2_3", Condition.builder().blockMined(new Pos(1, 2, 3)).build(),
						List.of(Action.chest()))));
		assertEquals(spec, AdventureJson.parse(AdventureJson.write(spec)));
	}

	@Test
	void chestCarrierAndCoverAreOptionalAndDefaultToCobblestone() {
		// The chest is just placed and marked: "pos" alone is a complete chest
		// definition, and the defaults round-trip through the omitted fields.
		AdventureSpec spec = AdventureJson.parse("""
				{ "format": 1, "template": "t", "name": "N", "rarity": "common",
				  "chest": { "pos": [0, 10, 0] },
				  "rules": [] }
				""");
		assertEquals("minecraft:cobblestone", spec.chest().carrier().toString());
		assertEquals("minecraft:cobblestone", spec.chest().cover().toString());
		String json = AdventureJson.write(spec);
		assertEquals("{\"format\":1,\"template\":\"t\",\"name\":\"N\",\"rarity\":\"common\","
				+ "\"chest\":{\"pos\":[0,10,0]},\"rules\":[]}", json,
				"default carrier/cover are omitted on the wire");
		assertEquals(spec, AdventureJson.parse(json));
	}

	@Test
	void respectsExplicitCarrierAndCover() {
		AdventureSpec spec = AdventureJson.parse("""
				{ "format": 1, "template": "t", "name": "N", "rarity": "common",
				  "chest": { "pos": [-5, 6, -5], "carrier": "minecraft:polished_andesite",
				             "cover": "minecraft:gravel" },
				  "rules": [] }
				""");
		assertEquals("minecraft:polished_andesite", spec.chest().carrier().toString());
		assertEquals("minecraft:gravel", spec.chest().cover().toString());
		assertTrue(AdventureJson.write(spec).contains("\"carrier\":\"minecraft:polished_andesite\""));
	}

	@Test
	void toleratesTheLegacyModeField() {
		// Chests used to carry a "mode"; the reader simply ignores it now —
		// whether the chest waits for a trigger is inferred from the rules.
		AdventureSpec spec = AdventureJson.parse("""
				{ "format": 1, "template": "t", "name": "N", "rarity": "common",
				  "chest": { "pos": [0, 10, 0], "mode": "after_trigger" },
				  "rules": [] }
				""");
		assertEquals(new Pos(0, 10, 0), spec.chest().pos());
		assertFalse(AdventureJson.write(spec).contains("mode"), "mode never travels anymore");
	}

	@Test
	void toleratesTheLegacyStartField() {
		// Older exports carried authored "start" actions; that DSL is gone —
		// the reader ignores the key and keeps the rules intact.
		AdventureSpec spec = AdventureJson.parse("""
				{ "format": 1, "template": "t", "name": "N", "rarity": "common",
				  "start": [ { "message": { "text": "Beware the cellar." } } ],
				  "rules": [ { "id": "cb_0_10_0",
				    "when": { "playerJoined": true },
				    "then": [ { "message": { "text": "Welcome to my adventure!" } } ] } ] }
				""");
		assertTrue(AdventureJson.write(spec).contains("\"playerJoined\":true"));
		assertFalse(AdventureJson.write(spec).contains("\"start\""), "start never travels anymore");
	}

	@Test
	void infersWhetherTheChestWaitsForATrigger() {
		// Some rule fires chest.appear() → the chest waits for that trigger.
		AdventureSpec waits = AdventureJson.parse("""
				{ "format": 1, "template": "t", "name": "Waits", "rarity": "common",
				  "chest": { "pos": [0, 10, 0] },
				  "rules": [ { "id": "cb_0_10_0",
				    "when": { "mobsCleared": true },
				    "then": [ { "chest": {} } ] } ] }
				""");
		assertTrue(waits.chestWaitsForTrigger());
		// No rule fires it → the chest is findable from the start.
		AdventureSpec fromStart = AdventureJson.parse("""
				{ "format": 1, "template": "t", "name": "FromStart", "rarity": "common",
				  "chest": { "pos": [0, 10, 0] },
				  "rules": [ { "id": "cb_0_10_0",
				    "when": { "mobsCleared": true },
				    "then": [ { "message": { "text": "cleared!" } } ] } ] }
				""");
		assertFalse(fromStart.chestWaitsForTrigger());
	}

	@Test
	void rejectsMalformedDocumentsWithReadableReasons() {
		assertThrows(IllegalArgumentException.class, () -> AdventureJson.parse("not json"));
		assertThrows(IllegalArgumentException.class, () -> AdventureJson.parse("{\"format\":2}"));
		assertThrows(IllegalArgumentException.class, () -> AdventureJson.parse("{}"));
		assertThrows(IllegalArgumentException.class,
				() -> AdventureJson.parse("{\"format\":1,\"template\":\"t\",\"name\":\"n\",\"rarity\":\"nope\"}"));
		assertThrows(IllegalArgumentException.class, () -> AdventureJson.parse("""
				{"format":1,"template":"t","name":"n","rarity":"common",
				 "rules":[{"id":"x","when":{},"then":[{"chest":{}}]}]}"""));
		assertThrows(IllegalArgumentException.class, () -> AdventureJson.parse("""
				{"format":1,"template":"t","name":"n","rarity":"common",
				 "chest":{"carrier":"minecraft:stone"},"rules":[]}"""),
				"chest.pos is required");
	}
}
