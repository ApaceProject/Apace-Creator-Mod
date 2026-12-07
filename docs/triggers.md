# Adventure triggers and actions — the command-block DSL

The complete reference for authoring adventure logic: how command blocks
become trigger rules, every trigger condition and action with its DSL and JSON
forms, and how the playtest engine evaluates them. For what adventures are and
the end-to-end workflow, see **[docs/adventures.md](adventures.md)**.

---

## The authoring model: one command block = one trigger

Adventures are authored **inside the buildplate world** with ordinary command
blocks. Put command blocks anywhere inside the plate footprint (any height —
a common spot is a small authoring nook below the plate floor); the compiler
scans the plate area on `/adventure start` and at export time.

* A command block whose whole command is one DSL **trigger statement** becomes
  **one trigger rule** of the adventure.
* Command blocks holding anything else are ignored for logic — but still count
  as authoring scaffolding: **command blocks never travel into an exported
  buildplate** (they are rewritten to air, their block entities dropped).
* Only command blocks **inside the plate footprint** are found — a command
  block outside the border is invisible to the compiler *and* survives the
  export unscathed, so keep your authoring blocks on the plate.

The rule id of a compiled rule is derived from the authoring command block's
position — `cb_<x>_<y>_<z>` — which is what `/adventure status` lists and what
error messages reference.

## The chest

The hidden adventure chest is not written in the DSL: place an ordinary chest
(or trapped chest) on the plate, look straight at it and run

```
/adventure set chest
```

It raycasts from your eyes (~6 blocks) and marks that chest. During play the
chest cell hides under a cover block (cobblestone by default), and whether it
waits for a trigger is **inferred**: when any rule fires `chest.appear()`, the
chest appears only when that rule fires; with no such rule, digging through
the cover reveals it immediately. In the exported `adventure.json` the chest
is `{"pos": [x,y,z]}` — `pos` required, `carrier`/`cover` optional block specs
overriding the cobblestone defaults (see
[docs/adventures.md](adventures.md#the-chest)).

## The grammar

```
adventure trigger when <condition> [and <condition>]* then <action> [+ <action>]*
```

* **Parentheses guard spaces.** The statement is split into words at whitespace
  *outside* parentheses, so coordinates are written space-separated inside the
  call (`block.mined(10 4 2)`) and a message is free text inside
  `message.show(...)`.
* **Keyword and function names are case-insensitive** (`Adventure Trigger`
  works); arguments are kept verbatim (block ids, sound ids and UUIDs keep
  their case).
* A **leading `/` is tolerated** (`/adventure trigger ...`) — useful when the
  command is pasted from chat.
* `then` separates the conditions from the actions; `+` chains actions; `and`
  chains conditions.
* The whole command text is **one statement** — one trigger per block. Use more
  blocks for more triggers.

### Positions and block specs

* Positions are the world coordinates of your buildplate world, written
  `x y z` in the DSL and `[x, y, z]` in JSON. The plate is centered on (0, 0),
  so x/z are plate-relative (a 16×16 plate spans `-8..7`); Y is the real height.
* Block specs are written the way Minecraft prints block states:
  `minecraft:lever[powered=true]` — a block id plus optional
  `[key=value,...]` properties.
* **Spec matching is a subset match**: the block must have the same id and
  every listed property with the listed value; *unlisted* properties never
  fail the match. `minecraft:lever[powered=true]` accepts a powered lever
  facing any direction.

## Trigger conditions

Two kinds:

* **Latched events** — they become true when the event happens during the
  playtest and stay true for the rest of the session (the player mined that
  block once; that fact does not change when the block is replaced).
* **Live state checks** — they are re-checked against the world every server
  tick, so e.g. a lever flipped back off stops matching again.

Conditions on one trigger are combined with **`and`** — the rule fires only
when **every** one of them holds (see [AND semantics](#and-semantics)).

| DSL | Kind | Fires when… |
| --- | --- | --- |
| `block.is(x y z, <block>)` | live | the block at the position matches the block spec *right now* |
| `block.mined(x y z)` | latched | a player broke a block at the position during the playtest |
| `block.placed(x y z)` | latched | a player placed a block at the position during the playtest |
| `block.used(x y z)` | latched | a player's right-click on the block at the position was accepted |
| `block.removed(x y z)` | live | the position is air right now |
| `block.replaced(x y z, <block>)` | live | the block at the position is now the given spec |
| `mob.killed(<uuid>)` | latched | that specific mob died during the playtest |
| `mobs.cleared()` | live | no monsters are alive anywhere on the plate — armed only once at least one monster was seen there |
| `mobs.cleared(x1 y1 z1, x2 y2 z2)` | live | no monsters are alive inside the box from..to — armed only once the box held at least one monster |
| `chest.found()` | latched | the adventure chest's hiding cell was mined through/uncovered |
| `player.joined()` | latched | any player is inside the plate bounds — true from the first tick someone is on the plate |

Details and examples:

```
adventure trigger when block.is(-3 8 -3, minecraft:lever[powered=true]) then chest.appear()
```
The classic lever puzzle (cf. Earth's *Pull my Lever*): the rule can fire only
while the lever at (-3, 8, -3) is powered — flip it back and a second,
not-yet-fired rule using the same condition could fire again later.

```
adventure trigger when block.mined(-1 6 -1) then mob.spawn(minecraft:zombie, -1 8 -1, 2)
```
A trap floor: the instant the loose block is broken, the ambush spawns.

```
adventure trigger when mobs.cleared() then chest.appear()
```
The Earth "kill all hostile mobs" classic: the chest appears when the last
monster on the plate dies. The area form scopes it —
`mobs.cleared(-6 6 -6, 0 12 0)` — so monsters elsewhere on the plate do not
block the rule.

A `cleared` check counts only after at least one monster was actually seen on
the plate / in the box during the playtest. An adventure whose guardians
spawn when the player joins does not hand out the chest on the empty first
tick — the check waits until its monsters exist, then waits for them to die.

```
adventure trigger when mob.killed(7f3d9a2e-...) then message.show(The pack leader is down!)
```
`mob.killed` targets one specific mob by UUID (advanced use; the UUID is read
from `/data get entity` while authoring). Most adventures want
`mobs.cleared()` instead.

```
adventure trigger when chest.found() then message.show(You found the hiding spot!)
```
`chest.found` latches the moment a player mines through the chest cell — when
no rule fires `chest.appear()`, that is the moment the chest is revealed; when
a rule does, it can latch early (digging then leaves a hole), so use it for
optional "you're close!" hints rather than gating the chest.

```
adventure trigger when player.joined() then message.show(Welcome to my adventure!)
```
`player.joined` latches on the first tick **any** player stands inside the
plate bounds (the same footprint the plate-wide monster checks use). A tester
already on the plate when the playtest begins is joined from the very first
tick, so this fires right after `/adventure start` — it is the ordinary-rule
way to greet players (the old `adventure start message.show(...)` syntax is
gone; there are no start actions, only trigger rules).

### AND semantics

```
adventure trigger when block.is(-3 8 -3, minecraft:lever[powered=true]) and mobs.cleared() then chest.appear()
```

All conditions of one trigger must hold on the **same tick** for the rule to
fire (latched events stay true, live checks must hold right then). Each rule
fires its actions **exactly once** per playtest, in the order they are written.

## Actions

| DSL | What it does |
| --- | --- |
| `chest.appear()` | Reveals the adventure chest (per-rarity loot; once per playtest) |
| `block.set(x y z, <block>)` | Changes the block at the position to the given spec |
| `block.remove(x y z)` | Removes the block at the position (becomes air) |
| `mob.spawn(<type>, x y z, [count])` | Spawns `count` (default 1) mobs of the entity id at the position, initialized like a natural spawn (a skeleton comes with its bow) |
| `sound.play(<sound>, [x y z])` | Plays a sound — at the position, or to every player when the position is omitted |
| `message.show(<text>)` | Shows a chat message to every player on the plate |

Examples:

```
adventure trigger when block.mined(-1 10 -1) then mob.spawn(minecraft:zombie, -1 12 -1, 2) + sound.play(minecraft:entity.zombie.ambient)
adventure trigger when mobs.cleared() then chest.appear() + sound.play(minecraft:block.note_block.pling) + message.show(Clear!)
adventure trigger when block.used(2 10 2) then block.set(3 11 3, minecraft:redstone_lamp[lit=true]) + sound.play(minecraft:block.lever.click)
adventure trigger when player.joined() then message.show(The old inn hides a cellar. Something stirs below...)
```

Notes:

* `chest.appear()` is idempotent — firing it twice (or a dig plus a rule)
  reveals the chest once. When no rule fires `chest.appear()`, digging
  through the cover reveals the chest immediately without this action; when
  some rule does, the reveal waits for it.
* Mob types are entity ids (`minecraft:zombie`); sound ids are vanilla sound
  ids (`minecraft:block.note_block.pling`). Both are validated before a
  playtest or export runs.
* Spawned mobs live by vanilla rules: undead guardians burn on a daytime
  plate. If the adventure's mobs must survive sunlight, either author the
  plate as night or pick mobs that do not burn.
* Messages are free text (spaces allowed inside the parentheses); there is no
  text formatting in the DSL.

## JSON forms

The same conditions and actions travel inside the exported
[`adventure.json`](adventures.md#the-buildplate-file). Rule ids
are free-form strings in JSON; command-block-authored rules get
`cb_<x>_<y>_<z>` ids automatically.

**Conditions** — all present keys of one rule's `when` must hold (same AND
semantics):

| DSL | `when` JSON |
| --- | --- |
| `block.is(p, b)` | `{"blocks": {"cells": [{"pos": [x,y,z], "is": "spec"}]}}` |
| `block.mined(p)` | `{"blockMined": [[x,y,z], ...]}` |
| `block.placed(p)` | `{"blockPlaced": [[x,y,z], ...]}` |
| `block.used(p)` | `{"blockUsed": [[x,y,z], ...]}` |
| `block.removed(p)` | `{"blockRemoved": [[x,y,z], ...]}` |
| `block.replaced(p, b)` | `{"blockReplaced": [{"pos": [x,y,z], "with": "spec"}]}` |
| `mob.killed(u)` | `{"mobKilled": ["<uuid>", ...]}` |
| `mobs.cleared()` | `{"mobsCleared": true}` |
| `mobs.cleared(a, b)` | `{"mobsClearedArea": {"from": [x,y,z], "to": [x,y,z]}}` |
| `chest.found()` | `{"chestFound": true}` |
| `player.joined()` | `{"playerJoined": true}` |

**Actions** — one object per action, keyed by the action name:

| DSL | JSON |
| --- | --- |
| `chest.appear()` | `{"chest": {}}` |
| `block.set(p, b)` | `{"setBlock": {"pos": [x,y,z], "block": "spec"}}` |
| `block.remove(p)` | `{"removeBlock": {"pos": [x,y,z]}}` |
| `mob.spawn(t, p, n)` | `{"spawnMob": {"type": "minecraft:zombie", "pos": [x,y,z], "count": 2}}` (count optional, default 1) |
| `sound.play(s, p)` | `{"playSound": {"sound": "id", "pos": [x,y,z], "volume": 1.0, "pitch": 1.0}}` (pos optional; volume/pitch optional, default 1.0) |
| `message.show(t)` | `{"message": {"text": "..."}}` |

A rule in full — the Lever Cellar's main rule:

```json
{ "id": "cb_2_3_0",
  "when": { "blocks": { "cells": [ { "pos": [-3, 8, -3], "is": "minecraft:lever[powered=true]" } ] },
            "mobsCleared": true },
  "then": [ { "chest": {} },
            { "playSound": { "sound": "minecraft:block.note_block.pling", "volume": 1.0, "pitch": 1.0 } } ] }
```

## Validation and common errors

`/adventure start` and **Export Buildplate** both validate the compiled
adventure and refuse with every problem listed:

* block specs must be known block states (chest carrier/cover, `block.is`,
  `block.replaced`, `block.set`),
* `spawnMob` types and `playSound` ids must exist,
* the chest position and every `block.is`/`block.replaced` position must sit
  inside the plate bounds,
* a trigger needs at least one condition and at least one action.

Typical parser errors (surfacing as `Adventure error: …` in chat or on the
export screen, referencing the offending rule id):

```
adventure trigger when block.mined(-1 6 -1) then chest.appear
→ the action 'chest.appear' is not a name(arguments) call — e.g. block.mined(10 4 2)

adventure trigger when block.is(-1 -6, minecraft:lever[powered=true]) then chest.appear()
→ in block.is(...): '-1 -6' is not x y z (three integers separated by spaces)

adventure trigger when mobs.cleared() then door.open()
→ unknown action 'door.open' (known: chest.appear, block.set, block.remove, mob.spawn,
  sound.play, message.show)

adventure trigger when lever.pulled(-3 8 -3) then chest.appear()
→ unknown condition 'lever.pulled' (known: block.mined, block.placed, block.used,
  block.removed, block.replaced, block.is, mobs.cleared, mob.killed, chest.found, player.joined)

adventure start message.show(The cellar door creaks open...)
→ 'start' is not 'trigger' (expected: adventure trigger when <condition> then <action>) —
  a welcome message is an ordinary rule: adventure trigger when player.joined()
  then message.show(Welcome to my adventure!)

adventure trigger when block.is(-3 8 -3, minecraft:lever[powered=treu]) then chest.appear()
→ Adventure has problems: rule 'cb_2_3_0' is 'minecraft:lever[powered=treu]' is not a known block state
```

A statement that is not an adventure statement at all (e.g. a leftover
`say hello` block) is simply ignored for logic — and still stripped from the
export, so no test scaffolding ever reaches Minecraft Earth.
