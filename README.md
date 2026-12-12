<p align="center">
  <img src="assets/logo.png" alt="Apace Creator Mod" width="140">
</p>

<h1 align="center">Apace Creator Mod</h1>

<p align="center">Build Minecraft Earth™ buildplates in singleplayer Minecraft and export them to Apace — right from the in-game game menu.</p>

<p align="center">
  <a href="https://github.com/ApaceProject/Apace-Creator-Mod/releases"><img src="https://img.shields.io/github/downloads/ApaceProject/Apace-Creator-Mod/total?label=downloads&style=flat-square" alt="GitHub Downloads"></a>
  <img src="https://img.shields.io/badge/Minecraft-Java_1.20.4-62BE47?logo=minecraft&logoColor=white&style=flat-square" alt="Minecraft Java 1.20.4">
  <img src="https://img.shields.io/badge/Fabric-Loader_%3E%3D_0.15-C0B283?style=flat-square" alt="Fabric Loader 0.15 or newer">
  <a href="./LICENSE"><img src="https://img.shields.io/badge/license-MIT-green?style=flat-square" alt="License"></a>
  <a href="https://discord.gg/5K8HJukMSX"><img src="https://img.shields.io/badge/Discord-join_us-5865F2?logo=discord&logoColor=white&style=flat-square" alt="Discord"></a>
</p>

The easiest and fastest way to build Minecraft Earth™ buildplates — a client-side Fabric mod for Minecraft Java Edition 1.20.4 from the Minecraft Earth revival project [Apace](https://github.com/ApaceProject/Apace). Create a buildplate world in singleplayer, build it like any other world, and export it in the Apace buildplate format without ever leaving the game.

> [!NOTE]
> **Under active development.** No releases are published — grab the latest jar from the [GitHub Actions build artifacts](#getting-the-mod).

## What's new

* **Community metadata** — author the plate's publication metadata with `/buildplate set name|description|type <…>`, `/buildplate set price <rubies>` and `/buildplate tags add|remove|clear` (persisted per plate, listed by `/buildplate status`). The values travel in the exported `buildplate_metadata.json` as optional fields, imported plates carry them back on re-export, and the export screen warns — naming exactly what is missing — while description, tags or type are unset that community publication is not possible yet (exporting for local use stays allowed).
* **Custom chest loot** — `/adventure set loot <item> <chance> constant <count>` and `... random <floor> <ceiling>` stack per-item chances and counts (say, a 100% apple ×1–5 plus a 10% diamond); an empty table — or one whose every roll missed — still falls back to the rarity defaults, which are richer and more varied now.
* **Smoother playtests** — `/adventure start` arms two seconds after the command, the playtest runs in flowing time with the plate's barrier blocks out of the way, and `/adventure stop` brings back the authored diorama time exactly; trigger lines in command blocks now parse as valid (green) commands instead of the misleading red.
* **Adventures end-to-end** — author hidden-chest adventures with the trigger DSL (`adventure trigger when mobs.cleared() then chest.appear()`), playtest them in place (`/adventure start` arms survival mode, awake mobs and the hidden chest; `/adventure stop` restores the authoring world block by block, chest contents included), validate with `/adventure check`, and export everything as `adventure.json` inside the `.buildplate`.
* **The demo plate** — `The_Ruined_Shrine.buildplate` (in the repo's docs and the [dev site](https://apaceproject.github.io/dev/mod.html)) is a complete reference adventure: a night plate with zombie and skeleton guardians, a plate-wide `mobs.cleared()` chest reveal and a dig-for-gold secret.
* **Night plates** — a plate keeps its authored time forever, so a night plate's undead guardians never burn at sunrise; the export screen's night flag travels with the file.
* **Honest chest checks** — `/adventure check` notes when the marked chest holds items: adventure rewards are rolled from the rarity, not the chest contents (the buildplate format carries no inventory).
* **Panel import, passively** — on the Apace panel's `dev` branch, `.buildplate` import starts nothing on its own: the file is accepted, stored as the clean plate, and applied when the server next starts.

## What it does

* **Buildplate world type** — the world creation screen opens with the **Buildplate** world type preselected. A **Plate Size** button on the **Game** tab (right under **Allow Cheats**) picks the plate: 8×8 Small, 16×16 Medium or 32×32 Adventure. Creating the world builds exactly that plate — a bedrock floor, dirt and stone, grass on top, centered on (0, 0), with a world border exactly on the plate bounds, spawn on the plate, a clear morning sky and a one-line chat hint on how to export. The rest of the world is a true void — there is no hidden ground or bottom bedrock layer anywhere — so stepping or falling off the plate edge drops you into the void; you respawn on the plate, since the spawn point always sits on the plate surface.
* **Import existing buildplates** — drop Apace buildplate files (`.zip` or `.buildplate`) into `.minecraft/Apace-Creator/Buildplates/` and pick one on the world creation screen (**Game** tab, "Load Buildplate…" under **Allow Cheats**). The world is created empty and the buildplate — blocks, chests with contents, block entities, mobs and other entities — is placed inside the plate bounds on first launch.
* **Build with full vanilla tools** — the plate is an ordinary singleplayer world; everything placed inside the plate area becomes part of the buildplate, entities included. Your gamemode is never changed.
* **One hub, everything Buildplate** — the pause menu (and the title screen) has an **Apace Buildplate** button: it shows the current plate status and leads to the export screen and the buildplate library.
* **Export from the game menu** — the export screen shows a summary of your plate, lets you tweak the ground level and the night flag, and produces a `.buildplate` file (a regular ZIP) in the Apace buildplate format, warning you about blocks Minecraft Earth cannot display. Every export also embeds a **preview render** of the whole plate (`preview.png` inside the file), shown in the export screen and as thumbnails in the buildplate library.
* **Adventures** — author Minecraft Earth-style adventures on your plate: place a chest and mark it by looking at it (`/adventure set chest`), write trigger rules in command blocks (`adventure trigger when block.is(...) and mobs.cleared() then chest.appear()` — or generate them in [docs/trigger-builder.html](docs/trigger-builder.html); `/adventure wand` clicks you copy-ready positions instead of typing), then playtest in place with `/adventure start|stop|status` (survival mode, mobs awake, chest hidden under its cover). `/adventure check` validates the adventure before export — the export screen shows the same status line. The export carries the adventure as `adventure.json` plus a clean plate for the panel and an authoring part for re-import here. See **[docs/adventures.md](docs/adventures.md)** and **[docs/triggers.md](docs/triggers.md)**.
* **Client-side only** — works in regular singleplayer; no server-side mod and no Fabric API required.

## Requirements

* Minecraft Java Edition **1.20.4**
* **Fabric Loader** 0.15 or newer
* **Java 17**
* An [Apace](https://github.com/ApaceProject/Apace) server panel to import and play your buildplates

Suggested, not required: [WorldEdit](#recommended-worldedit--shaders) for building big plates fast, and a shader pack — the automatic export thumbnail is rendered with your installed shaders, so the plate's picture comes out looking far better with them on.

## Getting the mod

No releases are published — builds are produced by GitHub Actions on every commit:

1. Open the [Actions tab](https://github.com/ApaceProject/Apace-Creator-Mod/actions/workflows/build.yml).
2. Click the latest successful **build** run.
3. Download the **Apace-Creator-Mod** artifact from the run page and unzip it.
4. Drop the jar into your `mods` folder (`.minecraft/mods`) and launch the game with Fabric Loader.

## How to use

1. **Create** — on the title screen (or in-game) open **Apace Buildplate** → **New singleplayer world…**. On the world creation screen the **Buildplate** world type is preselected; on the **Game** tab, under **Allow Cheats**, pick a **Plate Size** (8×8 Small, 16×16 Medium, 32×32 Adventure) or press **Load Buildplate…** to import an existing buildplate instead, and click **Create New World**. The mod lays out the plate (or places the imported buildplate), sets the border, spawn, time and weather automatically, and greets you with one chat message.
2. **Build** — treat it like any singleplayer world. Everything placed inside the border ends up in the buildplate. [WorldEdit and shaders](#recommended-worldedit--shaders) are suggested companions for this step.
3. **Export** — open the game menu (Esc), choose **Apace Buildplate → Export Buildplate (.buildplate)**. Check the summary and the adventure status line, adjust the ground level (Y) or the night flag if needed, and hit **Export Buildplate**. The mod writes an Apace buildplate file named `<name>.buildplate` (see [Buildplate format](#buildplate-format)) into the dedicated exports folder `.minecraft/Apace-Creator/Exports/` and shows its file name — the buildplate library's **Open folder** button reveals the library folder next to it.
4. **Import** — in the Apace panel, go to **Admin → Import Buildplate** and upload the `.buildplate` file. It becomes a template players can pick.
5. **Play in AR** — grab the buildplate in the Apace app and place it in the real world.

## Adventures

Buildplates can carry a full Minecraft Earth-style adventure — hidden chest,
trigger rules, mobs, per-rarity loot. Authoring is one command long: place a
chest, look at it, run `/adventure set chest`; trigger rules are written in
command blocks (`adventure trigger when block.is(...) and mobs.cleared() then
chest.appear()` — [docs/trigger-builder.html](docs/trigger-builder.html)
generates them for you, [docs/triggers.md](docs/triggers.md) is the full
reference). Whether the chest waits for a trigger or is found by digging is
inferred from your rules — nothing to configure. `/adventure wand` hands out
the creator wand (right-click a block to copy its position, shift+right-click
for an area — copy-ready for the trigger syntax), `/adventure check`
validates the adventure before export, and bare `/adventure` lists every
command. `/adventure start` playtests it in place (survival mode, mobs awake,
chest hidden); the export carries the clean playable plate for the Apace
panel **and** an `authoring/` part, so the file also re-imports in the
creator with command blocks and chest intact.

* **[docs/adventures.md](docs/adventures.md)** — quickstart, the chest, the `.buildplate` layout, commands, loot.
* **[docs/triggers.md](docs/triggers.md)** — every trigger condition and action, with DSL and JSON forms.

## Buildplate library

The library folder `.minecraft/Apace-Creator/Buildplates/` collects your buildplate files:

* Open it from the world creation screen (**Load Buildplate…**) to pick a plate for a new world, or through the **Apace Buildplate** hub (**Open Buildplate library**) to browse what you have.
* The library screen shows a short `.minecraft/Apace-Creator/Buildplates` hint, every `*.buildplate`/`*.zip` file with its plate size, ground level and night flag (or the reason a file is not a valid buildplate), plus **Open folder**, **Refresh**, **Select** and **Back** buttons — **Open folder** reveals the library folder in your file explorer. Files carrying a `preview.png` show its thumbnail next to the name.
* Files without valid metadata or with missing region files cannot be selected.
* Both extensions are accepted as the same container: `.buildplate` (what exports come out as) and `.zip` (older exports and third-party tools) — the contents are parsed identically.
* Picking a plate on the world creation screen imports it into the new world on first launch — blocks, chests with their contents, block entities, mobs and other entities are placed inside the plate bounds.
* Imported buildplates should come from the same Minecraft version (1.20.4).

## Recommended: WorldEdit & shaders

Two suggested companions — neither required — make plate building faster and the results better looking:

### WorldEdit

For larger builds the [WorldEdit](https://enginehub.org/worldedit) mod (Fabric 1.20.4 build) is a great companion inside a Buildplate world: copy, paste, undo and import schematics on your plate, then export it as usual. The plate world is an ordinary singleplayer world, so WorldEdit works without any special setup. WorldEdit blocks are subject to the same Minecraft Earth supported-blocks check at export time.

### Shaders

Every export writes an automatic 512×512 thumbnail of the whole plate (`preview.png`) — the picture the buildplate library, the export screen and the community catalog all show. The thumbnail is rendered from the world with your **installed shaders active**, so with a shader pack on it comes out looking far better than the vanilla render. Install your favorite shader pack before exporting and the nicer thumbnail rides along in the file.

## Buildplate format

The exported file is named `<name>.buildplate` and is a **regular ZIP archive** — open it with any ZIP tool and rename it to `.zip` if a consumer needs that. It contains the region and entity files of a standard Anvil world centered on (0, 0) — the four region files that cover the buildplate area — in two parts: the **clean playable plate** (command blocks stripped, adventure chest cell forced to its carrier block) and the **authoring part** carrying the plate as built (command blocks with their NBT, the placed chest), which the mod's own importer prefers so an export re-imports with all authoring intact:

```text
my_world_16.buildplate
├── region/
│   ├── r.-1.-1.mca
│   ├── r.-1.0.mca
│   ├── r.0.-1.mca
│   └── r.0.0.mca
├── entities/
│   ├── r.-1.-1.mca
│   ├── r.-1.0.mca
│   ├── r.0.-1.mca
│   └── r.0.0.mca
├── authoring/
│   ├── region/
│   │   ├── r.-1.-1.mca
│   │   ├── r.-1.0.mca
│   │   ├── r.0.-1.mca
│   │   └── r.0.0.mca
│   └── entities/
│       ├── r.-1.-1.mca
│       ├── r.-1.0.mca
│       ├── r.0.-1.mca
│       └── r.0.0.mca
├── buildplate_metadata.json
└── preview.png
```

Key rules of the format:

* The file extension is `.buildplate`; the container is a regular ZIP with the entries above.
* The mod's importer accepts **both** `.buildplate` and `.zip` files — same container, same parsing.
* The format allows **additional entries** beyond the documented set (extra data, future improvements). Readers must **ignore or drop unknown entries** — the mod's importer and the Apace panel both do, so files with extra entries stay fully valid.

Every export lands in the dedicated exports folder `.minecraft/Apace-Creator/Exports/` (created on demand), a sibling of the buildplate library folder — the library screen's **Open folder** button reveals the library folder.

`preview.png` is a 512×512 render of the whole plate, written at export time from a dedicated camera pass (corner view, 30° downward tilt, daytime, the entire plate framed) — not a screenshot of the player's screen. It is rendered with whatever shaders are active, so a shader pack makes it look its best. It is optional: consumers that only understand the base format (like the Apace panel importer) drop unknown entries, and older exports without a preview stay fully valid. The mod's own library and export screens display it as a thumbnail.

### Corner marker: choosing the preview angle

Normally the preview is taken from a fixed corner view (45°). To choose the viewing corner yourself, place **exactly one barrier block** on one of the **four corner columns** of the plate (any height — only X and Z matter). The preview camera then rotates in 90° steps so that the corner carrying the barrier is the one **nearest to the camera**; pitch, distance and framing stay the same.

The marker barrier never travels in the clean part of the export: it is excluded from `preview.png` and from the clean region data, so the Apace panel reproduces the plate **without** that barrier. (The authoring part carries it — the mod's re-import reproduces the plate exactly as built, marker included.)

The condition is strict: **exactly one** barrier block in the whole plate area **and** sitting on a corner column. With zero barriers, more than one barrier, or a single barrier anywhere else, nothing changes — the camera keeps the fixed 45° corner view and barriers are exported as ordinary content (subject to the usual Minecraft Earth supported-blocks check).

`buildplate_metadata.json`:

```json
{"version":1,"size":16,"offset":10,"night":false}
```

| Field     | Type | Meaning                                                |
|-----------|------|--------------------------------------------------------|
| `version` | int  | Format version, currently `1`                          |
| `size`    | int  | Plate edge length: `8`, `16` or `32` (adventure scale) |
| `offset`  | int  | Y level of the ground surface: `10` for Buildplate worlds |
| `night`   | bool | Whether the buildplate plays at night                  |

On top of the core fields, the metadata carries the optional **community fields** when the plate has them — each written only when set, so an export without any stays a byte-identical v1 file, and readers ignore unknown or missing properties:

| Field | Type | Meaning |
|-----------|------|---------|
| `name` | string | Display name — falls back to the file name when absent |
| `description` | string | What the plate is about — required for community publishing |
| `tags` | string[] | Short lowercase labels, e.g. `["parkour","pvp"]` — required for community publishing |
| `type` | string | `"buildplate"`, `"adventure"` or `"both"` — required for community publishing |
| `price` | int | Suggested price in rubies; absent when unset (the panel sets the final price) |

Author them with `/buildplate set name|description|type <…>`, `/buildplate tags add|remove|clear <tag>` and `/buildplate set price <rubies>` (bare `/buildplate` lists every command); `/buildplate status` shows the values and what is still missing for publication. The export screen shows the same warning — community publication waits for description, tags and type, the export itself never does.

## Building from source

Requires JDK 17:

```bash
git clone https://github.com/ApaceProject/Apace-Creator-Mod.git
cd Apace-Creator-Mod
./gradlew build
```

The built jar lands in `build/libs/`.

## Development

The mod is developed alongside [Apace](https://github.com/ApaceProject/Apace), whose server panel imports the exported buildplates — see the [project site](https://apaceproject.github.io/). Bug reports and pull requests are welcome.

## Community

Questions, setup help, and development news — join the Discord: **https://discord.gg/5K8HJukMSX**

Built something yourself? Community buildplates — curated, each with its own code and its author's profile — are browsable on the project site: **https://apaceproject.github.io/community.html**

## License

Released under the [MIT License](./LICENSE).

## Disclaimer

**Apace Creator Mod** is an independent, community-driven project and is **not affiliated with, authorized, maintained, endorsed, or sponsored** by Microsoft Corporation or Mojang Studios.

* *Minecraft Earth™* and *Minecraft* are trademarks of Microsoft Corporation. All trademarks and registered trademarks are the property of their respective owners.
* No game assets or proprietary binaries are distributed here — the mod runs on top of your own legally obtained copy of Minecraft Java Edition.
* This software is provided "as-is" without any warranty of any kind, express or implied. In no event shall the authors be held liable for any claim, damages, or other liability.
