# Adventures

Adventures were Minecraft Earth's survival pockets: a small plate with hostile
mobs and a hidden chest, scaled by rarity (Common → Epic) — players fought,
dug and solved to reach the adventure chest. The Apace Creator Mod recreates
that on your buildplate world: author the adventure in place, playtest it
exactly the way Earth would have run it, and export it inside the
`.buildplate` file.

Reference material:

* Every trigger condition and action, DSL and JSON: **[docs/triggers.md](triggers.md)**
* Trigger generator — fill in a form, get the statement: **[docs/trigger-builder.html](trigger-builder.html)**

## Quickstart

1. **Build the plate** — title screen → **Apace Buildplate → New singleplayer
   world…** (the **Buildplate** type is preselected; pick a plate size on the
   **Game** tab — 16×16 or 32×32 for adventures). Build your terrain and spawn
   the mobs (`/summon minecraft:zombie -4 10 -2`); in a buildplate world they
   stand frozen while you author.
2. **Place the chest** — put an ordinary chest where the loot should hide,
   look straight at it and run:
   ```
   /adventure set chest
   ```
   No coordinates, no arguments — that chest is now the adventure chest.
3. **Author the triggers** — command blocks hold the adventure logic, one
   statement each (`/give @s minecraft:command_block`). Put them anywhere on
   the plate (a nook under the floor is fine) — they are authoring scaffolding
   and never reach Minecraft Earth. [docs/trigger-builder.html](trigger-builder.html)
   writes the statements for you; all syntax: [docs/triggers.md](triggers.md).
   Positions are your buildplate world's coordinates (the plate is centered on
   0, 0). `/adventure wand` hands you the creator wand: right-click a block to
   copy its position, shift+right-click two blocks for an area — no typing.
   For example, this block reveals the chest — with a pling — when the
   lever at (-3, 10, -3) is flipped:
   ```
   adventure trigger when block.is(-3 10 -3, minecraft:lever[powered=true]) then chest.appear() + sound.play(minecraft:block.note_block.pling)
   ```
   And this one greets the players the moment anyone steps onto the plate
   (a tester already standing there when the playtest begins is greeted
   immediately) — a welcome message is just an ordinary rule:
   ```
   adventure trigger when player.joined() then message.show(The old inn hides a cellar. Something stirs below...)
   ```
4. **Set name and rarity** (optional; rarity drives the chest loot):
   ```
   /adventure set name The Lever Cellar
   /adventure set rarity rare
   ```
5. **Check & playtest** — `/adventure check` prints the adventure summary or
   every problem, numbered; then `/adventure start` drops you into survival:
   mobs wake up, command blocks vanish and the chest goes into hiding. Play it
   through, then `/adventure stop` restores the authoring world exactly
   (blocks and chest contents back, command blocks back, mobs back at their
   authored spots — killed ones respawn, rule-spawned ones vanish — your
   game mode back).
6. **Export** — game menu → **Apace Buildplate → Export Buildplate
   (.buildplate)**. The file lands in `.minecraft/Apace-Creator/Exports/`;
   upload it in the Apace panel (**Admin → Import Buildplate**) and it becomes
   a playable adventure template on your server.

Bare `/adventure` lists every command. An adventure that playtests cleanly
exports cleanly: both flows validate the same authored spec and refuse with a
readable reason otherwise — and the export screen shows the same status line.

## The chest

Place it, look at it, mark it — done. During a playtest the chest cell hides
under a cover block (cobblestone by default). If none of your rules fires
`chest.appear()`, the chest is findable from the start: digging through the
cover reveals it immediately, filled with loot for your adventure's rarity.
If some rule fires `chest.appear()`, the chest waits for that trigger — early
digging only leaves a hole. The chest travels in `adventure.json` as
`{"pos": [x,y,z]}`, with optional `carrier`/`cover` block specs overriding the
cobblestone defaults.

The placed chest is a **marker, not a container**: the rewards are rolled
from the adventure's rarity when the chest is found — exactly how the Apace
panel serves adventures to real players, and the playtest mirrors it. The
buildplate format carries no chest inventory, so items you leave in the
placed chest never travel and never become the loot; they stay in your
authoring world (a playtest hands them back on `/adventure stop`). When
`/adventure check` sees items inside the marked chest, it appends a yellow
note saying so — the surprise stays out.

While a playtest is armed, the authoring command blocks are *removed from the
world* — their rules run from the armed session. That means **you cannot
export while a playtest runs**: the export would find no command blocks and
`adventure.json` would ship with empty `rules`. The export screen refuses
with a yellow status line and a clear error instead — `/adventure stop`
(brings the blocks back), then export. Closing the world mid-playtest is
safe too: the blocks are restored before the world saves.

## The `.buildplate` file

A regular ZIP carrying the plate twice:

```text
My_Adventure_16.buildplate
├── region/r.*.mca             the clean plate — command blocks gone,
├── entities/r.*.mca           carrier block at the chest cell; this is
│                              what the Apace panel imports to play
├── authoring/region/r.*.mca   the plate as built — command blocks with
├── authoring/entities/r.*.mca their NBT, marker and chest untouched;
│                              for re-import in the creator
├── adventure.json             the compiled adventure (optional)
├── buildplate_metadata.json   size, ground level, night flag, plus the
└── preview.png                512×512 render (optional)
```

`buildplate_metadata.json` also carries the plate's optional **community
fields** — `name`, `description`, `tags`, `type` (`buildplate`, `adventure`
or `both`) and a suggested `price` in rubies — authored with the
`/buildplate` commands and written only when set, so files without them stay
plain v1 and every reader keeps ignoring unknown or missing properties.

Importing a `.buildplate` in the creator (**New singleplayer world… →
Load Buildplate…**) prefers the `authoring/` part, so the plate comes back
with its command blocks and chest exactly as you left them; the panel and
older files simply use the clean `region/` + `entities/` at the root. When the
file carries `adventure.json`, its rules are stored with the world —
`/adventure start` plays them whenever the plate has no command blocks of its
own, and a re-export keeps the adventure embedded.

## Commands

All commands run in the buildplate world (singleplayer / LAN).

| Command | What it does |
| --- | --- |
| `/adventure` or `/adventure help` | The command list |
| `/adventure start` | Arms a playtest two seconds after the command (the reply says how many rules armed): survival mode, mobs awake, chest hidden, command blocks compiled in, barriers gone, time flowing |
| `/adventure stop` | Ends the playtest and restores the authoring world exactly (blocks and chest contents back, authored mobs respawn at their spots, rule-spawned mobs vanish, the authored diorama time back) |
| `/adventure status` | Playtest progress (which rules fired) or the authored adventure summary |
| `/adventure set name <text>` | Display name |
| `/adventure set author <text>` | Author name |
| `/adventure set rarity <common\|uncommon\|rare\|epic>` | Rarity tier — drives the default chest loot |
| `/adventure set chest` | Marks the chest you are looking at (raycast, ~6 blocks; plain or trapped chest) |
| `/adventure set loot <item> <chance> constant <count>` | Chest loot entry: an exact count, at a percent chance |
| `/adventure set loot <item> <chance> random <floor> <ceiling>` | Chest loot entry: a random count in a range |
| `/adventure set loot clear` | Clears the custom loot table — back to the rarity defaults |
| `/adventure trigger when ... then ...` | Command-block authoring text (parses as a valid command; arms with `/adventure start`) |
| `/adventure check` | Validates the adventure before export — every problem, numbered |
| `/adventure wand` | Gives the creator wand: right-click a block to copy its position, shift+right-click for an area |
| `/buildplate` or `/buildplate help` | The community-metadata command list |
| `/buildplate status` | The plate's community metadata and what is still missing for publication |
| `/buildplate set name <text>` | Display name (falls back to the file name when unset) |
| `/buildplate set description <text>` | What the plate is about — required for community publishing |
| `/buildplate set type <buildplate\|adventure\|both>` | Pure build, playable adventure, or both — required for community publishing |
| `/buildplate set price <rubies>` | Suggested price in rubies (the panel sets the final price) |
| `/buildplate clear name\|description\|price` | Remove one value (price off = no suggested price) |
| `/buildplate tags add\|remove <tag>` | Manage the short lowercase labels — required for community publishing |
| `/buildplate tags clear` | Remove every label |

## Playtest chest loot

The revealed chest rolls its stacks — **custom loot first**: every
`/adventure set loot` entry drops independently at its chance, in a constant
or random count:

```
/adventure set loot apple 100 random 1 5    — always an apple, 1–5 of them
/adventure set loot diamond 10 constant 1    — 10% for exactly one diamond
/adventure set loot clear                              — back to the rarity defaults
```

An empty table — or one whose every roll missed — falls back to the rarity
defaults, modeled on the Earth adventure-chest drop tables: a guaranteed
base drop plus chance-gated extras, so two chests of the same rarity never
look the same.

| Rarity | Guaranteed | Chance-gated extras |
| --- | --- | --- |
| Common | torch ×2–4, apple ×1–2 | bone ×1–3 @80%, wheat seeds ×1–3 @60%, bread ×1–2 @50%, wooden axe @30%, leather ×1–2 @25% |
| Uncommon | cooked chicken ×1–3 | arrows ×4–8 @80%, string ×1–3 @70%, bow @60%, stone shovel @50%, bookshelf @40%, iron ingot ×1–2 @30% |
| Rare | glowstone dust ×2–4 | TNT ×1–2 @65%, polished granite ×1–4 @60%, terracotta ×2–6 @55%, name tag @25%, saddle @20%, golden apple @15% |
| Epic | iron block | golden apple ×1–2 @60%, emerald ×1–3 @50%, diamond ×1–2 @35%, experience bottle ×1–2 @20%, minecart @30% |
