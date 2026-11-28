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

* **Create a buildplate world** — the mod ships a dedicated **Buildplate** world type that is selected by default in the world creation screen (World tab). Pick a plate size of 8, 16 or 32 blocks (32 = adventure scale) and create the world: it is a plain void world with a safety bedrock floor, and the mod lays out the plate ground inside the plate bounds on first launch. The plate is centered on (0, 0), spans `-size/2 .. size/2-1` in both directions and the ground surface sits at Y=10. A world border is set exactly on the plate bounds, spawn is placed on the plate and the time is set to a bright morning.
* **Import existing buildplates** — drop Apace buildplate ZIPs into `.minecraft/Apace-Creator/Buildplates/` and pick one right in the world creation screen ("Load Buildplate…"). The world is created empty and the buildplate — blocks, chests with contents, block entities, mobs and other entities — is injected into it on first launch.
* **Build with full vanilla tools** — the plate is an ordinary singleplayer world; everything placed inside the plate area becomes part of the buildplate, entities included.
* **Export from the game menu** — one click produces a ZIP in the Apace buildplate format, ready to upload.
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

1. **Create a buildplate world** — on the world creation screen, open the **World** tab: the **Buildplate** world type is preselected and the plate controls sit right below the world-type selector. Choose a plate size: 8, 16 or 32 (adventure scale), or press **Load Buildplate…** to import an existing buildplate instead, and click **Create New World**. The mod lays out the plate (or injects the imported ZIP), sets the border, spawn and time automatically.
2. **Build** — treat it like any singleplayer world. Everything placed inside the plate area ends up in the buildplate.
3. **Export** — open the game menu (Esc), choose **Apace Buildplate** and hit **Export buildplate (.zip)**. The mod writes an Apace buildplate ZIP (see [Buildplate format](#buildplate-format)).
4. **Import** — in the Apace panel, go to **Admin → Import Buildplate** and upload the ZIP. It becomes a template players can pick.
5. **Play in AR** — grab the buildplate in the Apace app and place it in the real world.

## Buildplate library

The library folder `.minecraft/Apace-Creator/Buildplates/` collects your buildplate ZIPs:

* Open it from the world creation screen (**Load Buildplate…**) to pick a plate for a new world, or from the Apace hub (**Open Buildplate library**) to browse what you have.
* The **Open folder** button on the library screen reveals it in the file explorer.
* Every `*.zip` in the folder is listed with its parsed metadata (size, ground offset, night flag). Files without valid metadata or with missing region files are shown as *(invalid)* and cannot be selected.
* Picking a plate in the world creation screen imports it into the new world on first launch — blocks, chests with their contents, block entities, mobs and other entities are recreated inside the plate bounds.
* Imported buildplates should come from the same Minecraft version (1.20.4).

## Buildplate format

The exported file is a ZIP archive containing the region and entity files of a standard Anvil world centered on (0, 0) — the four region files that cover the buildplate area — plus a metadata file:

```text
buildplate.zip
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
└── buildplate_metadata.json
```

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
