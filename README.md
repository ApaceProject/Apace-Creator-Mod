<p align="center">
  <img src="assets/logo.png" alt="Apace Creator Mod" width="140">
</p>

<h1 align="center">Apace Creator Mod</h1>

<p align="center">Build Minecraft Earth™ buildplates in singleplayer Minecraft and export them to Apace — right from the in-game menu.</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-Java_1.20.4-62BE47?logo=minecraft&logoColor=white&style=flat-square" alt="Minecraft Java 1.20.4">
  <img src="https://img.shields.io/badge/Fabric-Loader_%3E%3D_0.15-C0B283?style=flat-square" alt="Fabric Loader 0.15 or newer">
  <a href="./LICENSE"><img src="https://img.shields.io/badge/license-MIT-green?style=flat-square" alt="License"></a>
  <img src="https://img.shields.io/github/downloads/ApaceProject/Apace-Creator-Mod/total?style=flat-square" alt="GitHub Downloads">
  <a href="https://discord.gg/5K8HJukMSX"><img src="https://img.shields.io/badge/Discord-join_us-5865F2?logo=discord&logoColor=white&style=flat-square" alt="Discord"></a>
</p>

A client-side Fabric mod from the Minecraft Earth revival project [Apace](https://github.com/ApaceProject/Apace): create a buildplate world in singleplayer, build it like any other world, export it as an Apace `.buildplate` file without ever leaving the game.

## Requirements

* Minecraft Java Edition **1.20.4**
* **Fabric Loader** 0.15 or newer
* **Java 17**
* An [Apace](https://github.com/ApaceProject/Apace) server panel to import and play your buildplates

Suggested, not required: [WorldEdit and shaders](#worldedit--shaders) — WorldEdit makes big plates fast, and every export's automatic thumbnail is rendered with the installed shaders, so the plate's picture comes out looking far better with a shader pack on.

## Getting the mod

Download the jar from the [Releases page](https://github.com/ApaceProject/Apace-Creator-Mod/releases) — grab the `.jar` from the newest release, drop it into your `mods` folder (`.minecraft/mods`) and launch the game with Fabric Loader.

GitHub Actions builds every commit too (the [build](https://github.com/ApaceProject/Apace-Creator-Mod/actions/workflows/build.yml) workflow uploads the jar as an artifact), but the Releases page always carries the newest published version — that is the one to install.

## What it does

* **Buildplate world type** — the world creation screen opens with the **Buildplate** type preselected; **Plate Size** (Game tab, under **Allow Cheats**) picks 8×8 Small, 16×16 Medium or 32×32 Adventure. The world is laid out as exactly that plate — bedrock floor, dirt and stone, grass on top, world border on the plate bounds, spawn on the plate, clear morning sky — and the rest is a true void.
* **Import existing buildplates** — drop `.buildplate` or `.zip` files into `.minecraft/Apace-Creator/Buildplates/` and pick one on the world creation screen (**Load Buildplate…**); blocks, chests with contents, entities and mobs are placed inside the plate bounds on first launch.
* **One hub** — the pause menu and the title screen have an **Apace Buildplate** button: plate status, the export screen and the buildplate library.
* **Export from the game menu** — the export screen summarizes the plate, lets you tweak the ground level and the night flag, and writes a `.buildplate` file, warning about blocks Minecraft Earth cannot display. Every export embeds a **preview render** of the whole plate (`preview.png`), shown in the export screen and as thumbnails in the library. The export refuses while an adventure playtest is running — `/adventure stop` brings the authoring blocks back and unblocks the export (a playtest hides them, so rules would be lost otherwise).
* **Adventures** — author Minecraft Earth-style adventures on the plate: mark a chest, write trigger rules in command blocks, playtest in place, validate and export as `adventure.json` inside the file. See [Adventures](#adventures).
* **Client-side only** — works in regular singleplayer; no server-side mod and no Fabric API required.

## How to use

1. **Create** — **Apace Buildplate → New singleplayer world…**; the Buildplate world type is preselected. Pick a **Plate Size** or press **Load Buildplate…**, click **Create New World**.
2. **Build** — treat it like any singleplayer world; everything inside the border ends up in the buildplate. [WorldEdit and shaders](#worldedit--shaders) are suggested companions.
3. **Export** — game menu (Esc) → **Apace Buildplate → Export Buildplate (.buildplate)**; check the summary and the adventure status line, adjust the ground level (Y) or night flag, hit **Export**. The file lands in `.minecraft/Apace-Creator/Exports/`.
4. **Import** — in the Apace panel, **Admin → Import Buildplate**, upload the `.buildplate` file.
5. **Play in AR** — grab the buildplate in the Apace app and place it in the real world.

## Adventures

Buildplates can carry a full adventure — hidden chest, trigger rules, mobs, per-rarity loot. Place a chest, look at it, `/adventure set chest`; write triggers in command blocks (`adventure trigger when block.is(...) and mobs.cleared() then chest.appear()` — [docs/trigger-builder.html](docs/trigger-builder.html) generates them for you); `/adventure start` playtests in place (survival mode, mobs awake, chest hidden), `/adventure check` validates, `/adventure stop` restores the authoring world block by block. The export carries the clean playable plate for the Apace panel **and** an `authoring/` part, so the file re-imports in the creator with command blocks and chest intact.

* **[docs/adventures.md](docs/adventures.md)** — quickstart, the chest, the `.buildplate` layout, commands, loot.
* **[docs/triggers.md](docs/triggers.md)** — every trigger condition and action, with DSL and JSON forms.

## Buildplate library

`.minecraft/Apace-Creator/Buildplates/` collects your buildplate files. Open it through **Apace Buildplate → Open Buildplate library** or **Load Buildplate…** on the world creation screen. Every `*.buildplate`/`*.zip` file shows its plate size, ground level, night flag and thumbnail — or the reason it is not a valid buildplate — plus **Open folder**, **Refresh**, **Select** and **Back** buttons. Both extensions parse identically; imported plates should come from the same Minecraft version (1.20.4).

## WorldEdit & shaders

[WorldEdit](https://enginehub.org/worldedit) (Fabric 1.20.4 build) works in a Buildplate world like in any singleplayer world — copy, paste, undo, import schematics on your plate, then export it as usual; WorldEdit blocks go through the same Minecraft Earth supported-blocks check at export. And every export writes an automatic 512×512 thumbnail of the whole plate (`preview.png`) — the picture the buildplate library, the export screen and the community catalog all show — **rendered with your installed shaders**: install a shader pack before exporting and the nicer picture rides along in the file.

## Buildplate format

The export is a **regular ZIP** named `<name>.buildplate` holding a standard Anvil world centered on (0, 0) in two parts: the **clean playable plate** (command blocks stripped, adventure chest forced to its carrier block) and the **authoring part** (the plate as built, command blocks with their NBT), which the mod's own importer prefers:

```text
my_world_16.buildplate
├── region/ + entities/
├── authoring/ (region/ + entities/)
├── buildplate_metadata.json
└── preview.png
```

`buildplate_metadata.json`:

```json
{"version":1,"size":16,"offset":10,"night":false}
```

| Field | Type | Meaning |
|-------|------|---------|
| `version` | int | Format version, currently `1` |
| `size` | int | Plate edge length: `8`, `16` or `32` (adventure scale) |
| `offset` | int | Y level of the ground surface |
| `night` | bool | Whether the buildplate plays at night |

Optional **community fields**, written only when set (readers ignore unknown or missing properties): `name` (display name), `description`, `tags` (short lowercase labels), `type` (`"buildplate"`, `"adventure"` or `"both"`), `price` (suggested rubies), and `recommendedItems` — an array of `{"id":"<bare minecraft item id>","count":<1-64>}` entries (max 16) the Apace panel maps to the item references the game's plate details show. Author them with `/buildplate set name|description|type <…>`, `/buildplate tags add|remove|clear`, `/buildplate set price <rubies>` and `/buildplate recommend add [count]` (the item held in your main hand joins the list; `recommend remove` takes the held item back out, `recommend clear` empties it); `/buildplate status` and the export screen name what is still missing for community publication — the export itself never blocks.

Key rules of the format:

* `.buildplate` and `.zip` are the same container and parse identically; **additional entries are allowed** and readers must ignore or drop unknown ones (the mod's importer and the Apace panel both do).
* `preview.png` is an optional 512×512 render of the whole plate from a dedicated camera pass (corner view, 30° downward tilt) with your active shaders. To pick the viewing corner yourself, place exactly one barrier block on one of the four corner columns of the plate — the camera rotates so that corner is nearest; zero, several or off-corner barriers change nothing, and the marker never travels in the clean part.
* Exports land in `.minecraft/Apace-Creator/Exports/` (created on demand), a sibling of the library folder.

## Building from source

Requires JDK 17:

```bash
git clone https://github.com/ApaceProject/Apace-Creator-Mod.git
cd Apace-Creator-Mod
./gradlew build
```

The jar lands in `build/libs/`.

## Community

Questions, setup help and development news — join the Discord: **https://discord.gg/5K8HJukMSX**. The mod is developed alongside [Apace](https://github.com/ApaceProject/Apace), whose server panel imports the exported buildplates — see the [project site](https://apaceproject.github.io/). Bug reports and pull requests are welcome.

Built something yourself? Community buildplates — curated, each with its own code and its author's profile — are browsable on the project site: **https://apaceproject.github.io/community.html**

## License

Released under the [MIT License](./LICENSE).

## Disclaimer

**Apace Creator Mod** is an independent, community-driven project and is not affiliated with, authorized by, or endorsed by Microsoft Corporation or Mojang Studios. *Minecraft Earth™* and *Minecraft* are trademarks of Microsoft Corporation; no game assets or proprietary binaries are distributed here — the mod runs on your own legally obtained copy of Minecraft Java Edition. This software is provided "as-is" without warranty of any kind.
