<h1 align="center">
  <img src="https://raw.githubusercontent.com/fogofwarlabs/sc4j-scr-enhanced/main/docs/branding/icon.svg" alt="SC:R Enhanced logo" width="160">
  <br>
  SC:R Enhanced
</h1>

<p align="center">The SC:R mod with convenience and extension features.</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="License: Apache-2.0"></a>
</p>

<p align="center"><b>English</b> | <a href="README.ko.md">한국어</a></p>

---

SC:R Enhanced is an [SC4J](https://github.com/fogofwarlabs/sc4j) mod (id `scr-enhanced`, jar `scr-enhanced.jar`) built as a patch of the [SC:R mod](https://github.com/fogofwarlabs/sc4j-scr). It reads the game data from the player's own StarCraft: Remastered installation.

- [Features](#features)
- [Install](#install)
- [Build](#build)
- [Documentation](#documentation)
- [Licence](#licence)

## Features

### Network play

Beacon.Link rooms and games run on the SC4J engine's lobby, network protocol and map transfer. Beacon.Link games run in delay or rollback mode; in rollback mode a game predicts the other players' commands and rolls back when a prediction is wrong.

LAN rooms use the StarCraft: Remastered lobby, protocol and map transfer with a join version of their own. Both kinds of room take only SC:R Enhanced players.

In a network game with more than one human, a player can pause any number of times, but only 30 seconds of play after the end of their own last pause. The player who paused can resume at any time, the others after 10 seconds, and the game resumes by itself after 60 seconds.

The waiting-for-players dialog shows the connection state of each awaited player, and its Leave Game button leaves the game at any time.

### Large maps

StarCraft: Remastered refuses a map whose `scenario.chk` is larger than 256 MiB. SC:R Enhanced reads it up to 2 GiB, so maps that carry many EUD GRPs and anims play, and Beacon.Link rooms send such maps.

### EUD GRP

![A 1.16 EUD map drawing the GRPs it writes to memory](docs/images/eud-grp.webp)

As in StarCraft 1.16, an EUD map draws the GRP it writes to memory. Write the GRP's address to the image GRP table (`0x51CED0 + 4 * image id`) or to an image's GRP pointer (`+0x2C`). Copying image N's table entry draws image N's installed graphics.

SC:R Enhanced also draws the resource icons, terrain pictures and game screen pixels a map writes to memory. The console follows the dialog and control layout and the transparency a map changes.

### EUD ANIM

![An EUD map replacing the Marine's HD graphics with an anim](docs/images/eud-anim.webp)

An EUD map can replace HD and HD2 graphics with StarCraft: Remastered anims: write the anim's address where EUD GRP takes a GRP's address.

| Part | Value |
|---|---|
| header | `ANIM` |
| entries | one, scale 4 (HD) or 2 (HD2), frames placed on the anim canvas |
| `diffuse` layer | DXT1, DXT3 or DXT5 |
| `teamcolor` and lighting layers | optional |

To give an SD GRP as well, write the GRP's address and put 12 bytes right before the GRP: `HDAN`, then the offsets of the HD anim and the HD2 anim from the GRP (`0` for none). HD draws the HD anim, else the HD2 anim. HD2 draws the HD2 anim, else the HD anim at half size. Frame numbers are the GRP's.

StarCraft: Remastered and the SC:R mod ignore these writes and draw the installed graphics.

### Enhanced Script

A map can carry JavaScript, or TypeScript compiled to it, that runs on every player's game in lockstep: hooks for frames, events and input, timers, screen drawing, command card buttons, and access to units, players and the game data.

![A map script with hero picking, skill buttons, aimed skills and a reworked console](docs/images/enhanced-script.webp)

```js
game.every(Time.fromSeconds(30), () => {
    game.players.getHumans().forEach((player) => player.addMinerals(50));
});

/** @param {UnitDiedEvent} event */
function onUnitDied(event) {
    game.print(event.getUnitType().getName() + ' died.');
}
```

### Translation

Other players' chat and the texts of maps are shown in the text language, translated by the SC4J engine's translator. The mod settings `Translate chat` and `Translate map texts` turn this on and off.

Each request says whether the text is chat or a map text and carries a glossary: the names of units, buildings, upgrades and technologies in every game language of the installation, and common player terms ([`slang.json`](src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/translation/slang.json)).

While the chat line is closed, hold the key left of `1` to show the original texts.

### Computers in human slots

In a Use Map Settings game, the player slots a map leaves to humans can also hold computers. The host of a LAN or Beacon.Link room adds them as in a melee room, and the single-player game setup offers them for the other slots.

Such a computer has the slot's map race. Where the map lets the player choose, it starts as Random and its race can be changed. It has no AI of its own and acts only through the map's triggers, such as Run AI Script.

### Chat line keys

In the in-game chat line, Left and Right move the caret, Home and End jump to the start and the end, and Shift extends the selection. While the chat line takes these keys, they do not scroll the map.

### Continue a replay

In a replay, `/save <player> <name>` saves the replayed game at that moment. Load Game continues it as that player, `1` to `8`. The replay plays on.

## Install

1. Install [SC4J](https://github.com/fogofwarlabs/sc4j).
2. In the launcher, open Mods, choose Install mod and pick SC:R Enhanced, or type `fogofwarlabs/sc4j-scr-enhanced`.
3. The launcher looks for StarCraft: Remastered where the system usually has it. Otherwise set `StarCraft: Remastered folder` in the mod's settings.
4. At the first start, allow SC:R Enhanced to read the StarCraft: Remastered folder.

SC:R Enhanced runs without `scr.jar`. It shares the StarCraft: Remastered folder setting with the SC:R mod and has its own settings, saved files, logs and launcher art ([branding](docs/branding/README.md)).

## Build

Needs JDK 25. Commands run from the repository root. On Linux and macOS use `./gradlew` instead of `.\gradlew.bat` and `/` in paths.

```powershell
git clone --recurse-submodules https://github.com/fogofwarlabs/sc4j-scr-enhanced.git
cd sc4j-scr-enhanced
.\gradlew.bat build
```

The engine version is `sc4jVersion` in `scr/gradle.properties`, taken from Maven Central. An engine checkout at `../sc4j` (or `-Psc4j.engine.dir=<folder>`) is used instead; `-Psc4j.engine.local=false` turns that off.

With an engine checkout, `build`, `test` and the tools (`run --args="--tool ..."`) need the extracted wasmtime 50.0.3 C API release of this platform. Name its folder with `-Psc4j.wasmtime.dir=<folder>` or the environment variable `SC4J_WASMTIME_DIR`.

| Command | What it does |
|---|---|
| `.\gradlew.bat jar` | builds `build/libs/scr-enhanced.jar` |
| `.\gradlew.bat test` | runs the tests that need no installation |
| `.\gradlew.bat integrationTest` | runs the tests that need the installation (Gradle property `sc4j.data`, see the [SC:R mod](https://github.com/fogofwarlabs/sc4j-scr)) |
| `..\sc4j\gradlew.bat -p ..\sc4j devInstall` | builds the engine development install `../sc4j/build/dev-install/` |
| `.\gradlew.bat installMod` | copies the jar into `mods/` of the development install, or of `-Psc4j.install=<folder>` when there is none |
| `.\gradlew.bat run` | runs the jar with the user data of that install |
| `..\sc4j\gradlew.bat -p ..\sc4j runDevLauncher` | opens the launcher of the development install |
| `.\gradlew.bat run --args="--tool <command> -- <arguments>"` | runs a map script tool ([Enhanced Script](docs/script.md)) |

### Layout

| Path | Contents |
|---|---|
| `scr/` | the SC:R mod, git submodule of [sc4j-scr](https://github.com/fogofwarlabs/sc4j-scr) |
| `overlay/` | files that replace or add to the cloned sources (`overlay/<module>/src/main/...`) |
| `overlay.lock`, `overlay-base/` | SHA-256 and copy of each SC:R mod file an overlay file is based on |
| `src/mod` | the mod's own classes and resources |
| `src/test` | tests, which read the built jars |

### Clone and overlay

The Gradle plugin `org.fogofwarlabs.sc4j.scr.patch` of the SC:R mod (`scr/build-logic`) provides these tasks:

| Task | What it does |
|---|---|
| `cloneScrMod` | checks `overlay.lock`, copies `src/main` of every SC:R mod module into `build/clone`, then copies `overlay/` over it |
| `overlayDiff` | shows, for each overlay file whose SC:R mod file changed, the SC:R mod's change and the overlay's change |
| `acceptOverlay` | records the current SC:R mod file of each overlay file in `overlay.lock` and `overlay-base/` |

When the SC:R mod changes a file the overlay replaces, the build stops and names the file. Run `overlayDiff`, merge the change into the overlay file, then run `acceptOverlay`.

To update the SC:R mod, run `git submodule update --remote scr`, build, merge any overlay file the build names, and commit `scr` with `overlay/`, `overlay.lock` and `overlay-base/`.

## Documentation

- [Enhanced Script](docs/script.md): writing, checking and packing map scripts.
- [Enhanced Script API](docs/script-api.md): the globals and interfaces of the script API.
- [Branding](docs/branding/README.md): the launcher art.

## Licence

[Apache License 2.0](LICENSE). Third-party material: [NOTICE](NOTICE).

StarCraft is a trademark of Blizzard Entertainment, Inc. SC4J is not affiliated with or endorsed by Blizzard Entertainment.
