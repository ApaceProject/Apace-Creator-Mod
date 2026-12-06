# Adventures

This document explains how **adventures** worked in Minecraft Earth, how the
Apace Creator Mod recreates them for your private Apace (Minecraft Earth 0.33.0)
server, and how to author one end to end: metadata, playtest, export, import.

* Full trigger/action reference with DSL syntax: **[docs/triggers.md](triggers.md)**
* The buildplate format itself: [README — Buildplate format](../README.md#buildplate-format)

---

## Adventures in Minecraft Earth (research)

> The behavior summarized here is reconstructed from the Minecraft Wiki:
> [Earth:Adventure](https://minecraft.wiki/w/Earth:Adventure),
> [Earth:Adventure Chest](https://minecraft.wiki/w/Earth:Adventure_Chest),
> [Earth:Adventure Crystal](https://minecraft.wiki/w/Earth:Adventure_Crystal) and
> [Earth:Buildplate](https://minecraft.wiki/w/Earth:Buildplate).

**An adventure was a location on the map where one or more players could have a
survival-mode experience: fight mobs, collect resources that tappables did not
give, and collect rewards.** Adventures appeared on the map as a beacon,
typically persisted for about **7 minutes**, and several players could join the
same one. Tapping *Play* opened the device camera and let the player place an
**adventure buildplate** on a real-world surface.

**The adventure buildplate was a small survival pocket, not a flat showcase:**

* It was typically a **4×4 or 5×5** plate, but the *playable volume extended
  beyond the visible surface boundary* — mobs wandered past the visible edge,
  and water and lava flowed on the real-world surface beyond it. The rim was
  **bedrock** that could not be mined (though it was often possible to mine
  under the rim).
* Structures generated both **above ground and underground**: cobblestone,
  grass, fences, animals above ground — and, in "hole in the ground"
  adventures, tunnels, rails, torches, coal ore, iron veins and rarer ores
  below. **Hostile mobs appeared above ground and underground.**

**The Adventure Chest** was the goal. From the wiki:

> "In some adventures, the chest would generate with the adventure, but in
> others the players would have to either solve a puzzle or kill all the
> hostile mobs in the level for it to appear. The chest wasn't always
> immediately visible, so players may have had to mine in the adventure in
> order to uncover it."

The chest was a **block-like entity** (solid collision box, smoke-like
particles) that came in **four variants by rarity — Common, Uncommon, Rare and
Epic — with rarer types containing more valuable items**. Breaking it gave all
participating players "a couple of rare items, which included a minecart,
glazed terracotta, or even a block of iron". The full drop tables (per rarity,
with real percentage chances — from the Common chest's wooden axes and carrots
up to the Epic chest's diamond tools and gold blocks) are preserved on the
[wiki's Adventure Chest page](https://minecraft.wiki/w/Earth:Adventure_Chest).

**Adventures themselves came in the same four tiers** — Common, Uncommon, Rare
and Epic — with names like *Jumbo in the Desert*, *Pull my Lever*, *Combination
Lock*, *Bank Heist* and, at the top, *Castle Siege*, *Open the Gates* or
*Dimension Portal*. Rarer **adventure crystals** "generated larger adventures,
and contained more valuable loot in the adventure chest." The lever-and-puzzle
tradition of the Rare tier (*Pull my Lever*, *Lever Puzzle*, *Combination
Lock*) is exactly the genre the reference example below belongs to.

Key dates from the wiki's history tables: adventures were **added in 0.2.0**,
adventure chests became findable in **0.14.0**, **Epic** adventures and chests
arrived in **0.18.0**, and the game was discontinued in 2021.

## How the Apace Creator Mod recreates that

| Minecraft Earth | In this mod |
| --- | --- |
| Adventure placed on a real surface | A **buildplate world** (16×16 or 32×32 recommended) with an `adventure.json` embedded in the exported `.buildplate` |
| Adventure tiers Common / Uncommon / Rare / Epic | The `rarity` field (`/adventure set rarity`), which also drives the playtest chest loot |
| Chest generated with the adventure, mine to uncover | Chest mode `from_start` — the cover block hides the chest cell; digging through the cover reveals the chest immediately |
| Chest appears after killing all hostile mobs / solving a puzzle | Chest mode `after_trigger` — the cover hides the chest until a rule fires the `chest` action (e.g. `mobs.cleared()` or a lever puzzle); digging early only leaves a hole |
| "The chest wasn't always immediately visible" | The **cover block** the runtime places over the chest cell during play |
| Chest embedded in the plate, broken for loot | The **carrier block** the exported plate holds at the chest cell; the playtest runtime replaces it with a loot-filled chest when revealed |
| Adventure mobs wandering and fighting | Mobs stand **frozen** in the authoring world (mob freeze, runtime-only) and **wake up** for the duration of an armed playtest |
| Drop tables per chest rarity | Per-rarity playtest loot tables (below) modeled on the Earth tables |

Two worlds, one plate: while you **author**, the plate is a normal buildplate
world (frozen mobs, command blocks visible). When you **playtest**
(`/adventure start`), the mod arms the adventure exactly the way Minecraft
Earth would have run it; when you **export**, the authoring scaffolding is
stripped and only the playable plate plus `adventure.json` travel.

## The adventure model

An adventure consists of:

* **Metadata** — name, author, rarity (`common` / `uncommon` / `rare` /
  `epic`), and the chest definition: position, *carrier* block, *cover* block
  and chest mode. Set with `/adventure set ...` (stored per world in
  `data/apace_adventure.dat`).
* **Start actions** — run once when the adventure begins (e.g. an intro
  message or sound). Authored in a command block holding an
  `adventure start ...` statement.
* **Trigger rules** — each rule is *when → then*: a set of trigger conditions
  (all must hold) and actions fired **exactly once** when they do. Authored in
  command blocks — **one command block = one trigger rule** (see
  [docs/triggers.md](triggers.md)).

Rule ids are derived from the authoring command block's position
(`cb_<x>_<y>_<z>`), which is what `/adventure status` lists.

### Coordinates

All positions in an adventure are the **actual world coordinates of your
buildplate world**. The plate is centered on (0, 0), so the x/z axes are
plate-relative: a 16×16 plate spans `-8 .. 7` in x and z, a 32×32 plate spans
`-16 .. 15`, an 8×8 plate `-4 .. 3`. Y is the real height (fresh plates have
their grass surface at Y = 10). Write them space-separated in the DSL
(`-3 8 -3`) and as a `[x, y, z]` array in JSON.

## The `adventure.json` schema (format 1)

The export embeds the adventure as a root `adventure.json` entry in the
`.buildplate` ZIP. The full schema:

```jsonc
{
  "format": 1,                          // required, must be 1
  "template": "the_lever_cellar",        // required, plate template id (generated)
  "name": "The Lever Cellar",            // required, display name
  "author": "KotPasztet",                // optional
  "rarity": "common|uncommon|rare|epic", // required

  "chest": {                             // optional (an adventure may be rules-only)
    "pos": [ -5, 6, -5 ],                // required: [x, y, z], inside the plate
    "carrier": "minecraft:polished_andesite", // block the plate holds at pos
    "cover":   "minecraft:cobblestone",       // block hiding it during play
    "mode":    "from_start|after_trigger"     // optional, default from_start
  },

  "start": [ /* actions run when the adventure begins, e.g. ... */ ],
  "rules": [
    {
      "id": "cb_2_3_0",                   // required, unique; derived from the
                                          // authoring command block's position
      "when": { /* trigger conditions, all must hold — see below */ },
      "then": [ /* actions fired once when `when` holds */ ]
    }
  ]
}
```

Actions are written as one object keyed by the action name, Minecraft-Earth
style — `{"chest": {}}`, `{"spawnMob": {...}}`. The complete `when` keys and
action bodies are documented with examples in
[docs/triggers.md](triggers.md#json-forms). Unknown keys are tolerated by the
reader (newer formats degrade instead of failing the import); malformed values
produce human-readable errors.

A minimal valid document needs `format`, `template`, `name`, `rarity`, `start`
and `rules`; a rules-only adventure without a chest is legal (`"chest"`
omitted), but an adventure needs at least one rule or a chest to be considered
authored at all.

## The `/adventure` commands

All commands run in the buildplate world (singleplayer / LAN — the mod is
client-side). They are registered on every non-dedicated server.

| Command | What it does |
| --- | --- |
| `/adventure start` | Arms a **playtest** of the authored adventure (see below) |
| `/adventure stop` | Ends the playtest and restores the authoring world exactly |
| `/adventure status` | Shows the armed playtest progress (which rules fired) or the authored adventure summary |
| `/adventure set name <text>` | Display name |
| `/adventure set author <text>` | Author name |
| `/adventure set rarity <common\|uncommon\|rare\|epic>` | Rarity tier (drives playtest chest loot) |
| `/adventure set mode <from_start\|after_trigger>` | Chest mode (requires the chest to be set) |
| `/adventure set chest <x> <y> <z> <carrier> <cover>` | Chest position, carrier and cover blocks — everything after `<carrier>` is the cover spec, so it goes last |

Notes on `/adventure set chest`: `<carrier>` and `<cover>` are block specs the
way Minecraft prints them, e.g. `minecraft:polished_andesite` or
`minecraft:ochre_froglight[axis=z]`. Place the **carrier block at the chest
position** in your build — the export forces the cell to the carrier anyway,
so the plate always ships with a natural-looking block there.

`/adventure status` (no playtest running) prints the authored adventure: name,
rarity, rule count, chest position and mode — or a hint when nothing is
authored yet. If the world was created by importing a buildplate, it also says
so ("Imported adventure present"), and `/adventure start` uses the imported
rules whenever the plate itself has no command blocks.

## Playtesting (`/adventure start` → `/adventure stop`)

`/adventure start` compiles the plate (command blocks + metadata), validates
it (below) and **arms** the adventure:

* **Mobs wake up.** The buildplate mob freeze is suspended for the session —
  zombies chase you, skeletons shoot — exactly like an Earth adventure.
* **Testers drop into survival.** Every player in the world is switched to
  survival so the test plays like Earth: you dig, fight and open the chest as
  a player would. Each player's previous game mode is restored on stop;
  players joining mid-playtest keep whatever game mode they joined with.
* **Command blocks disappear** from the play world (they are compiled into the
  armed session). Their blocks *and* block entities are snapshotted and
  restored on stop.
* **The chest goes into hiding.** The chest cell is replaced by the **cover**
  block. In `from_start` mode, mining through the cover reveals the chest
  immediately; in `after_trigger` mode, mining early only leaves a hole — the
  chest waits for the rule that fires `chest.appear()`.
* **Rules evaluate every server tick.** Each rule fires its actions **exactly
  once**, the first tick all of its conditions hold. Latched events (this mob
  was killed, this block was mined, the chest was found) stay true for the
  rest of the session; live checks (this lever is powered, all monsters
  cleared) track the world moment to moment.
* **The revealed chest carries loot** drawn from the per-rarity playtest table
  (below), placed into a real chest block you can open.

`/adventure stop` disarms and restores the authoring world exactly: command
blocks back with their commands, chest cell back to your carrier block, every
tester back to their previous game mode, mobs frozen again. **Nothing is ever
written to chunk or entity NBT** — an armed playtest can never leak into an
exported buildplate.

### Playtest chest loot (per rarity)

Modeled on the Earth adventure chest drop tables — the revealed playtest chest
is filled with the tier's stacks (five at Common, three at Epic):

| Rarity | Loot |
| --- | --- |
| Common | torch ×2–5, apple ×1–2, bone ×1–3, wheat seeds ×1–3, wooden axe |
| Uncommon | bow, bookshelf, cooked chicken ×1–3, stone shovel |
| Rare | TNT, terracotta ×1–3, glowstone dust ×2–4, polished granite ×1–3 |
| Epic | minecart, iron block, golden apple |

## Validation

Both `/adventure start` and **Export Buildplate** validate the authored
adventure and refuse with a readable reason listing every problem:

* block specs (chest carrier/cover, `block.is`, `block.replaced`, `block.set`)
  must be known block states,
* `spawnMob` types and `playSound` ids must exist in the registries,
* the chest position and every `block.is`/`block.replaced` position must sit
  inside the plate bounds,
* a `from_start`/`after_trigger` parse error names the exact command block
  position (e.g. the rule id `cb_-3_8_-3`).

So an adventure that playtests cleanly also exports cleanly.

## Export

The export flow (game menu → **Apace Buildplate → Export Buildplate
(.buildplate)**) builds and validates the adventure on the server thread, then:

* writes **`adventure.json`** (the compiled spec: metadata, chest, start
  actions, all rules) as a root entry of the ZIP — next to
  `buildplate_metadata.json` and the optional `preview.png`;
* **strips every command block** inside the plate from the copied region data —
  the block becomes air and its block entity is dropped. Command blocks are an
  authoring tool; they never travel in an exported buildplate. (This happens
  even when no adventure is authored, so no stray command block can ever reach
  Minecraft Earth.)
* **forces the chest cell to the carrier block** in the copied region data —
  even if your build has something else there — so the imported plate always
  looks natural and the chest position in `adventure.json` matches the terrain.

The export screen reports what went in: *Adventure 'The Lever Cellar'
embedded as adventure.json — 3 authoring command block(s) stripped from the
plate.* A plate without an adventure exports exactly like before (the format
allows extra entries, so older files stay fully compatible).

## Import and re-playtest

Importing a buildplate that carries an `adventure.json` (world creation screen
→ **Load Buildplate…**, or the Apace panel) does two things:

* the plate terrain, entities and block entities are placed inside the bounds
  as usual, and
* the adventure document is stored in the world's adventure state
  (`data/apace_adventure.dat`), filling in the `/adventure set` metadata
  (name, author, rarity, chest) when unset.

An imported adventure plays again with **`/adventure start`** — when the plate
has no command blocks of its own, the stored document's rules are the
adventure. Editing still works: place command blocks (they take precedence),
change `/adventure set ...` values, and re-export — the adventure stays
embedded. A broken `adventure.json` never fails the plate import itself; the
adventure is skipped with a logged warning.

---

## Complete example: *The Lever Cellar* — from zero to export

A Rare-tier puzzle adventure in the Earth tradition (*Pull my Lever*,
*Lever Puzzle*): a small inn hides a cellar; clear the dead, flip the lever,
and the chest appears.

### 1. Create the plate

Title screen → **Apace Buildplate → New singleplayer world…** — the
**Buildplate** world type is preselected. Name the world **The Lever Cellar**
(it becomes the file and template name), on the **Game** tab pick **Plate Size
16×16 Medium** and click **Create New World**. You get a 16×16 grass plate
(x and z from `-8` to `7`, grass surface at Y = 10) with a world border exactly
on the plate.

### 2. Build the cellar

* Dig a 5×5 cellar in the plate corner, x `-5..-1`, z `-5..-1`: air down to
  Y = 7, **floor of polished andesite at Y = 6**, cobblestone walls.
* Build a little inn on the surface above it, with a 1×1 hole in its floor
  leading down (the "creaky entrance").
* Put the **carrier block** at the chest spot: place polished andesite at
  `(-5, 6, -5)` — the floor stays flush, the hiding place is invisible.
* Place a **lever on the cellar wall** at `(-3, 8, -3)` — it starts unpowered.
* Make one floor block of the cellar look loose (cracked/odd) at
  `(-1, 6, -1)`: that block is the trap.
* Spawn the cellar's residents — they stand frozen in a buildplate world:
  ```
  /summon minecraft:zombie -4 7 -2
  /summon minecraft:zombie -2 7 -4
  ```

### 3. Author the adventure

Authoring needs cheats (the `/adventure` commands, `/summon` and command
blocks) — the **Game** tab's **Allow Cheats** row is right above the plate size
button. Get the command blocks:

```
/give @s minecraft:command_block
```

**Metadata:**

```
/adventure set name The Lever Cellar
/adventure set author KotPasztet
/adventure set rarity rare
/adventure set chest -5 6 -5 minecraft:polished_andesite minecraft:cobblestone
/adventure set mode after_trigger
```

(`after_trigger` — the Earth "solve a puzzle / kill the mobs" variant: the
chest appears only when the lever is flipped *and* the cellar is cleared.)

**Command blocks** never travel with the export, so put them somewhere they do
not disturb the build — e.g. carve a small authoring nook in the stone under
the plate floor. Place three command blocks and set their commands to:

```
adventure start message.show(The old inn hides a cellar. Something stirs below...)
```

```
adventure trigger when block.mined(-1 6 -1) then mob.spawn(minecraft:zombie, -1 8 -1, 2) + sound.play(minecraft:entity.zombie.ambient)
```

```
adventure trigger when block.is(-3 8 -3, minecraft:lever[powered=true]) and mobs.cleared() then chest.appear() + sound.play(minecraft:block.note_block.pling) + message.show(A click echoes through the cellar - the floor slab slides away!)
```

In words: the intro message plays when the adventure starts; stepping on (and
breaking) the loose floor block springs the trap and wakes two more zombies;
the chest is revealed only when the lever is powered *and* no monsters remain
— then the pling plays and the slab "slides away".

### 4. Playtest it

```
/adventure status     → Authored: 'The Lever Cellar' (rare), 2 rule(s), chest at -5 6 -5 (after_trigger).
/adventure start      → Adventure 'The Lever Cellar' (rare) started — 2 rule(s) armed.
```

The command blocks vanish, the chest cell hides under cobblestone, and the
zombies wake up. Climb down, break the loose floor block (ambush!), fight all
four zombies, and flip the lever — the polished andesite floor slab at
`(-5, 6, -5)` turns into a chest with Rare-tier loot. `/adventure status`
shows `[x] cb_1_3_0  [x] cb_2_3_0`. Break the chest, take the loot, then:

```
/adventure stop       → the authoring world is restored exactly: command blocks back, chest cell back to polished andesite, mobs frozen again.
```

### 5. Export

Game menu (Esc) → **Apace Buildplate → Export Buildplate (.buildplate)** →
**Export Buildplate**. The screen confirms:

> **Buildplate exported.**
> Adventure 'The Lever Cellar' embedded as adventure.json — 3 authoring
> command block(s) stripped from the plate.

The file `The_Lever_Cellar_16.buildplate` lands in
`.minecraft/Apace-Creator/Exports/` containing the region files (command
blocks gone, carrier block at the chest cell), `buildplate_metadata.json`,
`preview.png` and `adventure.json` (shown compact by the exporter;
pretty-printed here):

```jsonc
{ "format": 1, "template": "The_Lever_Cellar_16", "name": "The Lever Cellar",
  "author": "KotPasztet", "rarity": "rare",
  "chest": { "pos": [-5, 6, -5], "carrier": "minecraft:polished_andesite",
             "cover": "minecraft:cobblestone", "mode": "after_trigger" },
  "start": [ { "message": { "text": "The old inn hides a cellar. Something stirs below..." } } ],
  "rules": [
    { "id": "cb_1_3_0", "when": { "blockMined": [ [-1, 6, -1] ] },
      "then": [ { "spawnMob": { "type": "minecraft:zombie", "pos": [-1, 8, -1], "count": 2 } },
                { "playSound": { "sound": "minecraft:entity.zombie.ambient", "volume": 1.0, "pitch": 1.0 } } ] },
    { "id": "cb_2_3_0", "when": { "blocks": { "cells": [ { "pos": [-3, 8, -3], "is": "minecraft:lever[powered=true]" } ] }, "mobsCleared": true },
      "then": [ { "chest": {} },
                { "playSound": { "sound": "minecraft:block.note_block.pling", "volume": 1.0, "pitch": 1.0 } },
                { "message": { "text": "A click echoes through the cellar - the floor slab slides away!" } } ] } ] }
```

### 6. Import and re-playtest

* **Apace panel** — Admin → Import Buildplate, upload
  `The_Lever_Cellar_16.buildplate`; it becomes a Rare adventure template on
  your Minecraft Earth server.
* **In the creator again** — pick the file on the world creation screen
  (**Load Buildplate…**) to import it into a fresh plate world: the chat
  announces *"Adventure 'The Lever Cellar' (rare, 2 rule(s)) imported —
  /adventure start playtests it"* and the whole loop starts over.
