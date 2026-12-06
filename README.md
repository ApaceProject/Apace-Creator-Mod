<p align="center">
  <img src="assets/logo.png" alt="Apace Creator Mod" width="140">
</p>

<h1 align="center">Apace Creator Mod</h1>

<p align="center">Build Minecraft Earth™ buildplates in singleplayer Minecraft and export them to Apace — right from the in-game game menu.</p>

<p align="center">
  <a href="https://github.com/ApaceProject/Apace-Creator-Mod/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/ApaceProject/Apace-Creator-Mod/build.yml?logo=github&style=flat-square&label=build" alt="Build"></a>
  <img src="https://img.shields.io/badge/Minecraft-Java_1.20.4-62BE47?logo=minecraft&logoColor=white&style=flat-square" alt="Minecraft Java 1.20.4">
  <img src="https://img.shields.io/badge/Fabric-Loader_%3E%3D_0.15-C0B283?style=flat-square" alt="Fabric Loader 0.15 or newer">
  <a href="./LICENSE"><img src="https://img.shields.io/badge/license-MIT-green?style=flat-square" alt="License"></a>
  <a href="https://discord.gg/5K8HJukMSX"><img src="https://img.shields.io/badge/Discord-join_us-5865F2?logo=discord&logoColor=white&style=flat-square" alt="Discord"></a>
</p>

The easiest and fastest way to build Minecraft Earth™ buildplates — a client-side Fabric mod for Minecraft Java Edition 1.20.4 from the Minecraft Earth revival project [Apace](https://github.com/ApaceProject/Apace). Create a buildplate world in singleplayer, build it like any other world, and export it in the Apace buildplate format without ever leaving the game.

> [!NOTE]
> **Under active development.** No releases are published — grab the latest jar from the [GitHub Actions build artifacts](#getting-the-mod).

## Disclaimer

**Apace Creator Mod** is an independent, community-driven project and is **not affiliated with, authorized, maintained, endorsed, or sponsored** by Microsoft Corporation or Mojang Studios.

* *Minecraft Earth™* and *Minecraft* are trademarks of Microsoft Corporation. All trademarks and registered trademarks are the property of their respective owners.
* No game assets or proprietary binaries are distributed here — the mod runs on top of your own legally obtained copy of Minecraft Java Edition.
* This software is provided "as-is" without any warranty of any kind, express or implied. In no event shall the authors be held liable for any claim, damages, or other liability.

## What it does

* **Buildplate world type** — the world creation screen opens with the **Buildplate** world type preselected. A **Plate Size** button on the **Game** tab (right under **Allow Cheats**) picks the plate: 8×8 Small, 16×16 Medium or 32×32 Adventure. Creating the world builds exactly that plate — a bedrock floor, dirt and stone, grass on top, centered on (0, 0), with a world border exactly on the plate bounds, spawn on the plate, a clear morning sky and a one-line chat hint on how to export. The rest of the world is a true void — there is no hidden ground or bottom bedrock layer anywhere — so stepping or falling off the plate edge drops you into the void; you respawn on the plate, since the spawn point always sits on the plate surface.
* **Import existing buildplates** — drop Apace buildplate files (`.zip` or `.buildplate`) into `.minecraft/Apace-Creator/Buildplates/` and pick one on the world creation screen (**Game** tab, "Load Buildplate…" under **Allow Cheats**). The world is created empty and the buildplate — blocks, chests with contents, block entities, mobs and other entities — is placed inside the plate bounds on first launch.
* **Build with full vanilla tools** — the plate is an ordinary singleplayer world; everything placed inside the plate area becomes part of the buildplate, entities included. Your gamemode is never changed.
* **One hub, everything Buildplate** — the pause menu (and the title screen) has an **Apace Buildplate** button: it shows the current plate status and leads to the export screen and the buildplate library.
* **Export from the game menu** — the export screen shows a summary of your plate, lets you tweak the ground level and the night flag, and produces a `.buildplate` file (a regular ZIP) in the Apace buildplate format, warning you about blocks Minecraft Earth cannot display. Every export also embeds a **preview render** of the whole plate (`preview.png` inside the file), shown in the export screen and as thumbnails in the buildplate library.
* **Adventures** — author Minecraft Earth-style adventures on your plate: trigger rules written in command blocks (`adventure trigger when block.is(...) and mobs.cleared() then chest.appear()`), a hidden chest with per-rarity loot, `/adventure start|stop|status` playtests where mobs wake up, and the compiled adventure travels inside the export as `adventure.json`. See **[docs/adventures.md](docs/adventures.md)** and **[docs/triggers.md](docs/triggers.md)**.
* **Client-side only** — works in regular singleplayer; no server-side mod and no Fabric API required.

## Requirements

* Minecraft Java Edition **1.20.4**
* **Fabric Loader** 0.15 or newer
* **Java 17**
* An [Apace](https://github.com/ApaceProject/Apace) server panel to import and play your buildplates

## Getting the mod

No releases are published — builds are produced by GitHub Actions on every commit:

1. Open the [Actions tab](https://github.com/ApaceProject/Apace-Creator-Mod/actions/workflows/build.yml).
2. Click the latest successful **build** run.
3. Download the **Apace-Creator-Mod** artifact from the run page and unzip it.
4. Drop the jar into your `mods` folder (`.minecraft/mods`) and launch the game with Fabric Loader.

## How to use

1. **Create** — on the title screen (or in-game) open **Apace Buildplate** → **New singleplayer world…**. On the world creation screen the **Buildplate** world type is preselected; on the **Game** tab, under **Allow Cheats**, pick a **Plate Size** (8×8 Small, 16×16 Medium, 32×32 Adventure) or press **Load Buildplate…** to import an existing buildplate instead, and click **Create New World**. The mod lays out the plate (or places the imported buildplate), sets the border, spawn, time and weather automatically, and greets you with one chat message.
2. **Build** — treat it like any singleplayer world. Everything placed inside the border ends up in the buildplate.
3. **Export** — open the game menu (Esc), choose **Apace Buildplate → Export Buildplate (.buildplate)**. Check the summary, adjust the ground level (Y) or the night flag if needed, and hit **Export Buildplate**. The mod writes an Apace buildplate file named `<name>.buildplate` (see [Buildplate format](#buildplate-format)) into the dedicated exports folder `.minecraft/Apace-Creator/Exports/`, shows its file name and an **Open folder** button that reveals that folder.
4. **Import** — in the Apace panel, go to **Admin → Import Buildplate** and upload the `.buildplate` file. It becomes a template players can pick.
5. **Play in AR** — grab the buildplate in the Apace app and place it in the real world.

## Adventures

Buildplates can carry a full Minecraft Earth-style adventure — hidden chest,
trigger rules, mobs, per-rarity loot. Author it on the plate with command
blocks and the `/adventure` commands, playtest it in place (the mobs wake up,
the chest hides under its cover), and export: the adventure travels inside the
`.buildplate` file as `adventure.json`, while the authoring command blocks are
stripped from the exported region data. Full guides:

* **[docs/adventures.md](docs/adventures.md)** — how adventures worked in
  Minecraft Earth (with sources), the `adventure.json` schema, the `/adventure`
  commands, playtest semantics, export/import, and the complete
  *The Lever Cellar* example from zero to export.
* **[docs/triggers.md](docs/triggers.md)** — the command-block DSL reference:
  every trigger condition and action, with DSL and JSON forms.

## Buildplate library

The library folder `.minecraft/Apace-Creator/Buildplates/` collects your buildplate files:

* Open it from the world creation screen (**Load Buildplate…**) to pick a plate for a new world, or through the **Apace Buildplate** hub (**Open Buildplate library**) to browse what you have.
* The **Game** tab of the world creation screen also has an **Open Folder** button (under **Load Buildplate…**, only shown for Buildplate worlds) that reveals the library folder in your file explorer.
* The library screen shows a short `.minecraft/Apace-Creator/Buildplates` hint, every `*.buildplate`/`*.zip` file with its plate size, ground level and night flag (or the reason a file is not a valid buildplate), plus **Open folder**, **Refresh**, **Select** and **Back** buttons. Files carrying a `preview.png` show its thumbnail next to the name.
* The **Open folder** button reveals the folder in your file explorer.
* Files without valid metadata or with missing region files cannot be selected.
* Both extensions are accepted as the same container: `.buildplate` (what exports come out as) and `.zip` (older exports and third-party tools) — the contents are parsed identically.
* Picking a plate on the world creation screen imports it into the new world on first launch — blocks, chests with their contents, block entities, mobs and other entities are placed inside the plate bounds.
* Imported buildplates should come from the same Minecraft version (1.20.4).

## Recommended: WorldEdit

For larger builds the [WorldEdit](https://enginehub.org/worldedit) mod (Fabric 1.20.4 build) is a great companion inside a Buildplate world: copy, paste, undo and import schematics on your plate, then export it as usual. The plate world is an ordinary singleplayer world, so WorldEdit works without any special setup. WorldEdit blocks are subject to the same Minecraft Earth supported-blocks check at export time.

## Buildplate format

The exported file is named `<name>.buildplate` and is a **regular ZIP archive** — open it with any ZIP tool and rename it to `.zip` if a consumer needs that. It contains the region and entity files of a standard Anvil world centered on (0, 0) — the four region files that cover the buildplate area — plus a metadata file and a preview image:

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
├── buildplate_metadata.json
└── preview.png
```

Key rules of the format:

* The file extension is `.buildplate`; the container is a regular ZIP with the entries above.
* The mod's importer accepts **both** `.buildplate` and `.zip` files — same container, same parsing.
* The format allows **additional entries** beyond the documented set (extra data, future improvements). Readers must **ignore or drop unknown entries** — the mod's importer and the Apace panel both do, so files with extra entries stay fully valid.

Every export lands in the dedicated exports folder `.minecraft/Apace-Creator/Exports/` (created on demand) — the **Open folder** button on the export screen reveals it in your file explorer.

`preview.png` is a 512×512 render of the whole plate, written at export time from a dedicated camera pass (corner view, 30° downward tilt, daytime, the entire plate framed) — not a screenshot of the player's screen. It is optional: consumers that only understand the base format (like the Apace panel importer) drop unknown entries, and older exports without a preview stay fully valid. The mod's own library and export screens display it as a thumbnail.

### Corner marker: choosing the preview angle

Normally the preview is taken from a fixed corner view (45°). To choose the viewing corner yourself, place **exactly one barrier block** on one of the **four corner columns** of the plate (any height — only X and Z matter). The preview camera then rotates in 90° steps so that the corner carrying the barrier is the one **nearest to the camera**; pitch, distance and framing stay the same.

The marker barrier never travels with the export: it is excluded from `preview.png` and from the exported region data, so importing the file back (or uploading it to the Apace panel) reproduces the plate **without** that barrier.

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

## License

Released under the [MIT License](./LICENSE).

## Community

Questions, setup help, and development news — join the Discord: **https://discord.gg/5K8HJukMSX**
