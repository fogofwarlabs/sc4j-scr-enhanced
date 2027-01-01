# Enhanced Script API

**English** | [한국어](script-api.ko.md)

The globals and interfaces of the SC:R Enhanced script API, one line each, with the markers of their members. The members, their parameters and their errors are declared in [`scr-enhanced.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/scr-enhanced.d.ts) and [`core.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/core.d.ts). How to write scripts: [Enhanced Script](script.md).

- [1. Conventions](#1-conventions)
- [2. Runtime](#2-runtime)
- [3. Hooks](#3-hooks)
- [4. Game](#4-game)
- [5. Players](#5-players)
- [6. Units, sprites, images and bullets](#6-units-sprites-images-and-bullets)
- [7. Game data types](#7-game-data-types)
- [8. Map files and terrain](#8-map-files-and-terrain)
- [9. Channels](#9-channels)
- [10. Local](#10-local)
- [11. Drawing](#11-drawing)
- [12. Presentation and console](#12-presentation-and-console)
- [13. Command card](#13-command-card)
- [14. Events and decisions](#14-events-and-decisions)
- [15. Constants](#15-constants)
- [16. The lower API: core](#16-the-lower-api-core)
- [17. Standard objects](#17-standard-objects)

## 1. Conventions

### 1.1 Upper API and core

The upper API is a set of globals over objects: units, players, types. The lower API `core` works on ids and raw values; the upper API is built on it, and scripts may call both.

| Global | What it holds | Example |
|---|---|---|
| `game` | the game: frame, timers, players, units, map, switches, countdown, leaderboard, settings, vision, combat | `game.units.find({type: UnitType.TerranMarine, owner: player})` |
| `local` | what only this machine knows: local player, screen, mouse, zoom, camera lock, pause switches, local selection, command card state | `local.getPlayer()` |
| `display` | presentation: console, stat_txt strings, message lines, sounds, image graphics, command card | `display.messages.clear()` |
| `sync` | channels between the games | `sync.createChannel(handler)` |
| `random` | the script random numbers | `random.nextInt(4)` |
| `log` | the module's log | `log.info('frame', game.getFrame())` |
| `Position`, `Time` | positions in map pixels, durations in frames | `Position.of(320, 640)`, `Time.fromSeconds(10)` |
| `UnitType`, `WeaponType`, `UpgradeType`, `TechType`, `Order`, `ImageType`, `SpriteType`, `FlingyType` | the game data types, one object per id, with their DAT values | `UnitType.ProtossZealot.getMaxHp()` |
| `Color`, `Font`, `Align`, `Key`, `MouseButton`, `Modifier`, `EventKind`, `ButtonCondition`, `ButtonAction`, ... | constant tables | `Color.fromRgb(255, 128, 0)` |
| `core` | the lower API: ids, raw values, frame records | `core.player.getMinerals(0)` |

### 1.2 Markers

A member's documentation in the declarations says where it works. The Marker columns below copy these texts.

| Marker | Meaning |
|---|---|
| `Shared code only` | throws a `TypeError` in local code; changes the game unless also marked as below |
| `works while the game is read-only` | shared code only; changes no game state and also works inside a decision hook |
| `Changes graphics only` | shared code only; changes only what is drawn |
| set functions: shared code only | the interface says its set functions change the game and work in shared code only |
| `Local code only` | throws a `TypeError` in shared code |
| `Only in onRender` | throws a `TypeError` outside `onRender` |
| - | works in shared and local code |

- A member that changes the game also throws a `TypeError` while the game is read-only, inside a decision hook.
- `pack` picks the compatibility mark of a map from these markers ([script.md chapter 9](script.md#9-map-compatibility)).
- In the tables a member marked `works while the game is read-only` is listed under that marker only.

### 1.3 Units, ids and errors

- Positions and distances are map pixels unless a member names tiles (32 pixels).
- Player slots and type ids start at 0. In `core`, ids are slot or table indices, and -1 stands for none.
- Types compare with `===`: `unit.getType() === UnitType.TerranMarine`. A table gives a type by id too: `UnitType.get(0)`.
- An object that stays with a unit, sprite, image or bullet throws an `Error` once that thing is gone; check `exists()` first when unsure.
- A value outside its range throws a `RangeError`, an argument of the wrong kind a `TypeError`. In `core` an integer argument must be an integral number inside the signed 32-bit range.
- `core` reads and writes raw values: hit points, shields, energy and damage in 1/256, supply in halves, DAT values as the tables hold them.

### 1.4 Example

```js
const player = game.players.get(0);
const marines = player.units.count(UnitType.TerranMarine);
const spawn = game.map.locations.findByName('Spawn');

log.info(player.getName(), 'has', marines, 'Marines');

if (spawn !== null) {
    game.units.create(UnitType.TerranMarine, player, spawn.getCenter());
}

game.switches.set(3, true);
display.strings.setStatText(1, 'Marine');
```

## 2. Runtime

| Name | Description | Marker |
|---|---|---|
| `module`, `Module` | The module object of a script: each script runs once, in its own top-level scope, and shares its values through `module.exports`. | - |
| `exports` | The first value of `module.exports`: properties added to it are exported. | - |
| `require` | Loads a script of the package as a module and returns its `module.exports`; local code may require a loaded script but loads no new one. | - |
| `log`, `Log` | Writes lines to the SC:R Enhanced log, prefixed with the module name. | - |
| `random`, `Random` | The script random numbers: seeded from the game seed, the same on every player's game, separate from the game's own random numbers. | `Shared code only` (interface) |

## 3. Hooks

| Name | Description | Marker |
|---|---|---|
| `defineHooks` | Defines hooks of this module from the methods of an object; called while the module loads. | - |
| `Hooks` | The hooks a script may define: `onStart`, `onFrame`, the 18 event hooks, the 3 decision hooks (`onBefore...`), the 7 local input hooks (`onLocal...`), `onLocalFrame` and `onRender`. | the `onLocal...` hooks and `onRender` are local code; the others shared code |

The hooks, their order and their sides are described in [script.md section 4.1](script.md#41-hooks-and-the-frame).

## 4. Game

| Name | Description | Marker |
|---|---|---|
| `game`, `Game` | The game, the same on every player's game: frame, pause, timers, cheats, effects, bullets, and the groups below. | `Shared code only`: pause, resume, setCheatEnabled, createEffect, createBullet; `works while the game is read-only`: print, every, after |
| `GameMap` | The map: size, walkable positions and reachability, tileset, terrain, locations, resource files. | - |
| `Locations` | The locations of the map by id or name. | - |
| `Location` | A map location by its 0-based index; its bounds are map pixels. | `Shared code only`: setBounds, setCenter, setFlag |
| `Players` | The players by slot, from 0 to 11, and the human players. | - |
| `Units` | The units of the game: finding, counting, searching and creating them. | `Shared code only`: create; `works while the game is read-only`: findInRectangle, findInRadius, findPlacement |
| `UnitFilter` | A unit filter: a function, or a unit type and an owner, each optional. | - |
| `Switches` | The switches of the trigger state, 0 to 255. | `Shared code only`: set, toggle |
| `Countdown` | The countdown timer of the trigger state, in seconds of the trigger clock. | `Shared code only`: set, add, subtract, pause, resume |
| `Leaderboard` | The leaderboards of the leaderboard actions, with a text label. | `Shared code only`: showControl, showResources, showKills, showPoints, showGreed, setComputersIncluded |
| `LeaderboardOptions` | The options of a leaderboard: the goal. | - |
| `ControlLeaderboardOptions` | The options of a control leaderboard: the goal and the location. | - |
| `GameSettings` | The settings the game started with. | `Shared code only`: setExpansion |
| `GameVision` | The sight of the players: reveal, fog brightness, explored brightness. | `Shared code only`: reveal |
| `RevealOptions` | The options of `GameVision.reveal`. | - |
| `GameCombat` | The combat tables: the flee distances. | `Shared code only`: setFleeDistances |
| `Timer` | A timer of `game.every` or `game.after`. | `works while the game is read-only`: cancel |
| `Position`, `PositionStatic` | An immutable map position in pixels; `Position.of(x, y)` creates one. | - |
| `Time`, `TimeStatic` | Converts seconds, minutes and milliseconds to frames. | - |

## 5. Players

| Name | Description | Marker |
|---|---|---|
| `Player` | A player by slot, from 0 (the game's player 1) to 11; one object per slot. | `Shared code only`: setMinerals, addMinerals, subtractMinerals, setGas, addGas, subtractGas, win, lose, draw, setAlliance, runAiScript, setMissionObjectives, setSelection, setGatheredMinerals, setGatheredGas, setPausesLeft, setStartLocation; `works while the game is read-only`: print, pingMinimap, playSound, showTalkingPortrait, setUnitSpeechMuted, centerView |
| `PlayerVision` | The vision of a player: shared vision and explored tiles. | `Shared code only`: setSharedWith, shareWith, setExplored |
| `PlayerUpgrades` | The upgrade levels of a player. | `Shared code only`: setLevel, setMaxLevel |
| `PlayerTechs` | The technologies of a player. | `Shared code only`: setResearched, setAvailable |
| `PlayerUnits` | The units of a player: counts, kills, removals, availability. | `Shared code only`: kill, remove, setAvailable |
| `PlayerDeaths` | The death counters of a player by unit type or unit group. | `Shared code only`: set, add, subtract |
| `PlayerKills` | The kill counters of a player by unit type or unit group. | - |
| `PlayerScore` | The scores of a player by score type. | `Shared code only`: set, add, subtract |
| `UnitCountOptions` | The options of a unit count. | - |
| `UnitRemovalOptions` | The options of a unit removal. | - |

## 6. Units, sprites, images and bullets

| Name | Description | Marker |
|---|---|---|
| `Unit` | A unit: one object while the unit lives; hit points, shields and energy are the shown values. | `Shared code only`: every set function, enableDoodad, disableDoodad, addHangarCount, kill, damage, applyDamage, remove, issueOrder, useWeapon, playAnimation |
| `IssueOrderOptions` | The options of `Unit.issueOrder`. | - |
| `QueuedOrder` | An order waiting in a unit's queue. | - |
| `UnitTimers` | The status timers and spell timers of a unit. | set functions: shared code only |
| `DamageOptions` | The options of `Unit.applyDamage`: the weapon and the damage type. | - |
| `EffectOptions` | The options of `Game.createEffect`: the owner and the elevation. | - |
| `Sprite` | A sprite of the sprite pool; the object stays with its sprite. | `Shared code only`: remove, playAnimation |
| `SpriteImage` | An image of the image pool; its frame, draw function and graphics change only what is drawn. | - |
| `PlayOptions` | The options of `SpriteImage.play`. | - |
| `Bullet` | A bullet of the bullet table, from its creation until it is released after dying. | `Shared code only`: setTarget, setRemainingTime, setHeld, detonate |
| `BulletOptions` | The options of `Game.createBullet`: the target, the flingy type and the direction. | - |

## 7. Game data types

| Name | Description | Marker |
|---|---|---|
| `GameType` | A type of the game data or a constant: one object per id, compare with `===`. | - |
| `ConstantTable` | A table of constants by id; the named constants are also its properties. | - |
| `UnitType`, `UnitTypeTable` | A unit type of units.dat, by the identifier of its original name (`TerranMarine`). | `Shared code only`: setMaxHp, setMaxShields, setAiStrength, setSightless |
| `WeaponType`, `WeaponTypeTable` | A weapon type of weapons.dat. | - |
| `FlingyType`, `FlingyTypeNames`, `FlingyTypeTable`, `FlingyTypeOptions` | A flingy type of flingy.dat, named after its sprite type, and the flingy types a script registers. | `Shared code only`: create |
| `SpriteType`, `SpriteTypeNames`, `SpriteTypeTable`, `SpriteTypeOptions` | A sprite type of sprites.dat, named after its image type, and the sprite types a script registers. | `Shared code only`: create |
| `UpgradeType`, `UpgradeTypeTable` | An upgrade type of upgrades.dat. | - |
| `TechType`, `TechTypeTable` | A technology of techdata.dat. | - |
| `Order`, `OrderTable` | An order of orders.dat. | - |
| `ImageType`, `ImageTypeNames`, `ImageTypeTable`, `ImageTypeOptions` | An image type of images.dat, named after its GRP path, and the image types a script registers. | `Shared code only`: setDamageOverlayCount, create |
| `ImageScript`, `ImageScriptTable` | The generic iscript scripts of registered image types: `Still`, `Projectile`, `Unit`. | - |
| `UnitTypeData`, `WeaponTypeData`, `FlingyTypeData`, `SpriteTypeData`, `ImageTypeData`, `UpgradeTypeData`, `TechTypeData`, `OrderData` | The DAT values of each type: raw values of the current game. | set functions: shared code only |

## 8. Map files and terrain

| Name | Description | Marker |
|---|---|---|
| `Resources` | The files of the map's resource folder; a file is read once. | - |
| `Resource` | A file of the resource folder, named by its path relative to `resources/`. | - |
| `Grp` | An SD GRP file of the resource folder. | - |
| `Anim` | A single-entry HD or HD2 anim file of the resource folder. | - |
| `Image` | A PNG or DDS picture of the resource folder to draw or to show on the console. | - |
| `Sound` | A sound file of the resource folder to play at a position. | - |
| `Sheet` | A PNG or DDS picture read as frames, drawn as a GRP in SD and as compressed frames in HD and HD2. | - |
| `SheetLayout` | The frame layout of a sheet: frame size, directions, scale, anchor, team color, shadow. | - |
| `ImageGraphics` | Replacement graphics: an SD GRP, an HD anim and an HD2 anim, or a sheet alone. | - |
| `Tile` | A tile of the map's tileset: a CV5 group and an index from 0 to 15. | - |
| `Tileset` | The tileset of the map and its tiles. | - |
| `Terrain` | The tiles of the map by tile coordinates; changes apply together at the next trigger step. | `Shared code only`: setTile, fillTiles, copyTiles, setTiles; `Changes graphics only`: replaceTileImage |
| `Creep` | The creep of the map by tile coordinates. | `Shared code only`: fill, spread, fillTiles, remove, recede |

## 9. Channels

| Name | Description | Marker |
|---|---|---|
| `sync`, `Sync` | Creates channels; every player's game creates the same channels in the same order. | `works while the game is read-only`: createChannel, createPlayerValue |
| `Channel` | A channel: a value one player sends reaches the handler on every player's game and in every replay. | - |
| `PlayerValue` | A value per player on a channel of its own. | - |

## 10. Local

| Name | Description | Marker |
|---|---|---|
| `local`, `Local` | What only this player's machine knows: local player, screen, pointer, zoom, camera lock, pause switches, local selection, command card state. | `Local code only` (every member) |
| `ScreenPoint` | A point in interface units. | - |
| `CameraInput`, `CameraInputTable` | A kind of the local player's camera input that local code may lock. | - |

## 11. Drawing

| Name | Description | Marker |
|---|---|---|
| `Screen` | The game screen that `onRender` receives, in interface units, with the spaces `world`, `ground` and `minimap`. | `Local code only`: getWidth, getHeight, getScale, getGraphics, snap |
| `Drawing` | Draws in one space: rectangles, circles, lines, points, texts, images. | `Only in onRender`: fillRectangle, drawRectangle, fillCircle, drawCircle, drawLine, drawPoint, drawText, drawImage; `Local code only`: measureText |
| `LineOptions` | The options of an outline or a line: color and thickness. | - |
| `TextOptions` | The options of a text: font, color and alignment. | - |
| `ImageRegion` | A rectangle of an image in its pixels. | - |
| `ImageOptions` | The options of a drawn image. | - |
| `Color`, `ColorStatic` | A color packed 0xAARRGGBB, and the color constants and constructors. | - |
| `Font`, `FontTable` | The fonts of the game interface. | - |
| `Align`, `AlignTable` | The text alignments. | - |
| `Graphics`, `GraphicsKind`, `GraphicsTable` | The graphics sets this machine draws. | - |

## 12. Presentation and console

| Name | Description | Marker |
|---|---|---|
| `display`, `Display` | The presentation that stays until it is changed: console, strings, messages, sounds, image graphics, command card; shared code changes it on every player's game, local code on this machine only. | - |
| `Console` | The console: its parts, console art files, minimap size and resource icons. | `Local code only`: getMinimapRectangle |
| `ConsoleControlHandle` | One console part: position, visibility, anchor and the controls of its dialog. | `Local code only`: getRectangle, getChildRectangle |
| `ConsoleControl`, `ConsoleControlTable` | The console parts: the dialogs, the readouts GameTimer, Apm and Messages, and the console art. | - |
| `ConsoleImage`, `ConsoleImageTable` | The art files of the shown race console that an image can replace. | - |
| `ConsoleAnchor`, `ConsoleAnchorTable` | The interface edge the positions of a console dialog are aligned to. | - |
| `ConsoleChild`, `ConsoleChildTable` | The identifiers of the well-known controls of the console dialogs. | - |
| `ScreenRectangle` | A rectangle in interface units. | - |
| `Strings` | The stat_txt strings. | - |
| `Messages` | The message lines on the screen, 0 to 12. | - |
| `DisplaySound` | The game sounds: a sfxdata.dat sound or a sound file at a position. | - |
| `DisplayImages` | The graphics of the game's images, by image type or by unit. | - |
| `ImagePartOptions` | The graphics of the shadow and the remains of `DisplayImages.replace`. | - |
| `UnitImageOptions` | The options of `DisplayImages.replaceUnit`. | - |

## 13. Command card

| Name | Description | Marker |
|---|---|---|
| `CommandCard` | The command card: its button sets and the script buttons. | `works while the game is read-only`: createButton |
| `ScriptButtonOptions` | The options of a script button: set, position, look, `isEnabled`, `onLocalPressed`, `onPressed`. | - |
| `ScriptButton` | A script button; its id is its condition value and action value. | - |
| `ButtonTarget` | The target of a script target button that `onPressed` receives. | - |
| `ButtonSet` | A button set of the command card's table, 0 to 249; shared code changes it on every player's game, local code on this machine only. | - |
| `Button` | A button of a set by its index. | - |
| `ButtonOptions` | The options of a button inserted into a button set. | - |
| `ButtonCondition`, `ButtonConditionTable` | The button conditions of the native list; `Script` gives the local state of its condition value. | - |
| `ButtonAction`, `ButtonActionTable` | The button actions of the native list; `Script` and `ScriptTarget` send no command. | - |
| `ButtonState`, `ButtonStateTable` | The states of the `Script` button condition. | - |
| `ButtonKind`, `ButtonKindTable` | The kind of a button's text, which chooses the costs the tooltip shows. | - |

## 14. Events and decisions

| Name | Description | Marker |
|---|---|---|
| `UnitEvent` | An event of a unit, with the values of the moment it happened. | - |
| `UnitCreatedEvent` | A unit that was created (`onUnitCreated`). | - |
| `UnitCompletedEvent` | A unit whose construction, training or morph completed (`onUnitCompleted`). | - |
| `UnitDiedEvent` | A unit that started to die, with its killer and weapon (`onUnitDied`). | - |
| `UnitDamagedEvent` | Hit point damage to a unit (`onUnitDamaged`). | - |
| `OrderIssuedEvent` | An order issued to a unit (`onOrderIssued`). | - |
| `TargetAcquiredEvent` | A target that an automatic target search found (`onTargetAcquired`). | - |
| `UnitTrainedEvent` | A unit that a producer trained (`onUnitTrained`). | - |
| `ResearchCompletedEvent` | A tech that a unit finished researching (`onResearchCompleted`). | - |
| `UpgradeCompletedEvent` | An upgrade level that a unit finished (`onUpgradeCompleted`). | - |
| `SpellCastEvent` | A spell that a unit cast (`onSpellCast`). | - |
| `OwnerChangedEvent` | A unit that changed its owner (`onOwnerChanged`). | - |
| `UnitLoadedEvent` | A unit that entered a transport or a Bunker (`onUnitLoaded`). | - |
| `UnitUnloadedEvent` | A unit that left a transport or a Bunker (`onUnitUnloaded`). | - |
| `BulletEvent` | An event of a bullet, with the values of the moment it happened. | - |
| `BulletCreatedEvent` | A bullet that was created (`onBulletCreated`). | - |
| `BulletHitEvent` | A bullet that hit or missed (`onBulletHit`). | - |
| `PlayerLeftEvent` | A player who left the game or was dropped (`onPlayerLeft`). | - |
| `PlayerResultEvent` | The result a player received (`onPlayerResult`). | - |
| `GameSavedEvent` | A save of the game (`onGameSaved`). | - |
| `LocalEvent` | An input of the local player that a local input hook receives; consuming it keeps it from the game. | - |
| `LocalInputEvent` | A key, mouse button or mouse wheel input of the local player, with its modifiers and map position. | - |
| `LocalKeyEvent` | A key the local player pressed or released (`onLocalKeyDown`, `onLocalKeyUp`). | - |
| `LocalMouseButtonEvent` | A mouse button the local player pressed or released (`onLocalMouseDown`, `onLocalMouseUp`). | - |
| `LocalMouseWheelEvent` | A turn of the mouse wheel by the local player (`onLocalMouseWheel`). | - |
| `LocalChatEvent` | A chat line of the local player (`onLocalChat`). | - |
| `LocalButtonPressedEvent` | A command card button the local player pressed (`onLocalButtonPressed`). | - |
| `LocalButtonTargetedEvent` | The target of a `ScriptTarget` button (`onLocalButtonTargeted`). | - |
| `DamageDecision` | The damage of a weapon hit (`onBeforeDamage`). | - |
| `OrderDecision` | An order a unit receives (`onBeforeOrder`). | - |
| `TargetAcquisitionDecision` | The target an automatic target search found (`onBeforeTargetAcquired`). | - |

## 15. Constants

| Name | Description | Marker |
|---|---|---|
| `EventKind`, `EventKindTable` | The event kinds of the frame records; the hook of a kind is `on` and its name. | - |
| `InputKind`, `InputKindTable` | The input kinds of the local input records; the hook of a kind is `onLocal` and its name. | - |
| `DecisionKind`, `DecisionKindTable` | The decision kinds; the hook of a kind is `onBefore` and its name. | - |
| `Modifier`, `ModifierTable` | The bits of the modifier mask of a key, mouse button or mouse wheel input. | - |
| `Key`, `KeyTable` | The keys by Windows virtual-key code, 0 to 255. | - |
| `MouseButton`, `MouseButtonTable` | The mouse buttons: 0 left, 1 right, 2 middle. | - |
| `UnitGroup`, `UnitGroupTable` | The unit groups of the triggers: any unit, men, buildings, factories. | - |
| `ScoreType`, `ScoreTypeTable` | The score types of the triggers, 0 (total) to 7 (custom). | - |
| `ResourceType`, `ResourceTypeTable` | The resource types: minerals, gas, both, supply. | - |
| `Alliance`, `AllianceTable` | The alliance states between two players. | - |
| `GameSpeed`, `GameSpeedTable` | The game speeds, slowest to fastest, and their frame durations. | `Shared code only`: setFrameDuration |
| `Cheat`, `CheatTable` | The cheats, each with its bit of the cheat flags. | - |
| `GameMode`, `GameModeTable` | The game types of the game header (Melee, Use Map Settings, ...). | - |
| `UnitSize`, `UnitSizeTable` | The unit sizes of units.dat. | - |
| `DamageType`, `DamageTypeTable` | The damage types of weapons.dat and their multipliers. | `Shared code only`: setMultiplier |
| `LocationFlag`, `LocationFlagTable` | The elevation flags of a location. | - |
| `DrawFunction`, `DrawFunctionTable` | The draw functions of images.dat, 0 to 17. | - |
| `BulletState`, `BulletStateTable` | The order states of a bullet. | - |
| `Animation`, `AnimationTable` | The iscript animations, in the order of an iscript entry's animation table. | - |

## 16. The lower API: core

`core` works on ids, raw values and plain records; no function takes a callback.

| Name | Description | Marker |
|---|---|---|
| `core`, `Core` | The lower API: its namespaces `game`, `player`, `unit`, `location`, `terrain`, `creep`, `sprite`, `image`, `bullet`, `vision`, `leaderboard`, `combat`, `ai`, `requirements`, `unitType`, `weaponType`, `flingyType`, `spriteType`, `imageType`, `upgradeType`, `techType`, `orderType`, `dat`, `events`, `command`, `resources`, `graphics`, `local`, `screen`, `world`, `ground`, `minimap`, `console`, `strings`, `messages`, `sound`, `buttons`. | - |
| `CoreEventRecord` | An event of the frame, read-only. | - |
| `CoreDecisionRecord` | A decision that the decision hooks receive through their decision objects. | - |
| `CoreInputRecord` | A local input; read-only once it went to the game. | - |
| `CoreCommandRecord` | A script command that ran. | - |
| `CoreOrderRecord` | An order waiting in a unit's queue. | - |
| `CoreDat`, `CoreDatUnits`, `CoreDatWeapons`, `CoreDatFlingy`, `CoreDatSprites`, `CoreDatImages`, `CoreDatUpgrades`, `CoreDatTechdata`, `CoreDatOrders` | The DAT tables of the current game (`core.dat`) by column. | set functions: shared code only |
| `CoreGame` | The game state, the trigger state and the game settings (`core.game`). | `Shared code only`: setSwitch, toggleSwitch, setCountdownTimer, addCountdownTimer, subtractCountdownTimer, setCountdownTimerPaused, pause, resume, setSpeedDuration, setExpansion, setCheatFlags, applyCheats; `works while the game is read-only`: print |
| `CorePlayer` | The players by slot id, 0 to 11 (`core.player`). | `Shared code only`: every set function but setUnitColor and setMinimapColor, addMinerals, subtractMinerals, addGas, subtractGas, endGame, addDeaths, subtractDeaths, addScore, subtractScore, killUnits, removeUnits, runAiScript, runAiScriptAt; `works while the game is read-only`: print, pingMinimap, playSound, showTalkingPortrait, setUnitSpeechMuted, centerView |
| `CoreUnit` | The units by slot id (`core.unit`). | `Shared code only`: every set function, enableDoodad, disableDoodad, addHangarCount, create, kill, damage, applyDamage, remove, move, give, issueOrder, useWeapon, playAnimation; `works while the game is read-only`: findPlacement, findInRectangle, findAtPoint |
| `CoreLocation` | The map locations by id (`core.location`). | `Shared code only`: setBounds, setCenter, setFlags |
| `CoreTerrain` | The tiles of the map as MTXM values (`core.terrain`). | `Shared code only`: setTile, fillTiles, copyTiles, setTiles; `Changes graphics only`: replaceTileImage |
| `CoreCreep` | The routines of the game that add and remove creep (`core.creep`). | `Shared code only`: fill, spread, fillTiles, removeTile, recede |
| `CoreSprite` | The sprites of the sprite pool by slot (`core.sprite`). | `Shared code only`: createEffect, remove, playAnimation |
| `CoreImage` | The images of the image pool by slot (`core.image`). | - |
| `CoreBullet` | The bullets of the bullet table by entry (`core.bullet`). | `Shared code only`: setTarget, setTargetPosition, setRemainingTime, setHeld, create, detonate |
| `CoreVision` | The sight of the players on the map (`core.vision`). | `Shared code only`: setTileVisibility, reveal |
| `CoreCombat` | The damage multipliers and the flee distances (`core.combat`). | `Shared code only`: setDamageMultiplier, setFleeDistance |
| `CoreRequirements` | The requirement scripts and the native requirement tests (`core.requirements`). | `Shared code only`: setScriptWord |
| `CoreAi` | The state of the computer players (`core.ai`). | `Shared code only`: setUnitStrength |
| `CoreLeaderboard` | The leaderboards of the triggers (`core.leaderboard`). | `Shared code only`: show, showAt, showGreed, setComputersIncluded |
| `CoreTypes` | The entries of a DAT file by index, with their names: `core.weaponType`, `core.upgradeType`, `core.techType`, `core.orderType`, and the base of the other type namespaces. | - |
| `CoreUnitTypes` | The unit types with their sight (`core.unitType`). | `Shared code only`: setSightless |
| `CoreFlingyTypes` | The flingy types and those a script registers (`core.flingyType`). | `Shared code only`: create |
| `CoreSpriteTypes` | The sprite types and those a script registers (`core.spriteType`). | `Shared code only`: create |
| `CoreImageTypes` | The image types with their HD anims and damage overlays, and those a script registers (`core.imageType`). | `Shared code only`: create, setDamageOverlayCount |
| `CoreResources` | The GRPs, anims, sheets, images, sounds and texts of the map's resources (`core.resources`). | - |
| `CoreGraphics` | The replacements of the graphics that images draw (`core.graphics`). | - |
| `CoreEvents` | What happened in the simulation, delivered at the frame start after it happened (`core.events`). | `works while the game is read-only`: getFrameEvents |
| `CoreCommand` | The script commands that carry one value from a player to the scripts of every player's game (`core.command`). | `works while the game is read-only`: getExecuted |
| `CoreLocal` | The information only this machine has (`core.local`). | `Local code only` (every member) |
| `CoreButtons` | The command card's button set table (`core.buttons`). | - |
| `CoreDrawing` | The drawing of one space with numbers (`core.screen`, `core.world`, `core.ground`, `core.minimap`). | `Only in onRender`: the draw functions, drawImageRegion included; `Local code only`: measureText |
| `CoreScreen` | The game screen with numbers and the classic 640 by 480 palette screen (`core.screen`). | `Local code only`: getWidth, getHeight, getScale, getGraphics |
| `CoreConsole` | The console with numbers (`core.console`). | `Local code only`: getDialogRectangle, getControlRectangle, getMinimapRectangle |
| `CoreStrings` | The game strings (`core.strings`). | - |
| `CoreMessages` | The message lines on the screen (`core.messages`). | - |
| `CoreSound` | The game sounds (`core.sound`). | - |

## 17. Standard objects

| Name | Description | Marker |
|---|---|---|
| `Object`, `Function`, `String`, `Boolean`, `Number`, `Symbol`, `BigInt`, `Array`, typed arrays, `ArrayBuffer`, `DataView`, `Map`, `Set`, `WeakMap`, `WeakSet`, `Promise`, `JSON`, `Reflect`, `Proxy`, `RegExp`, the errors, iterators and generators, the utility types, the global functions | The ECMAScript 2023 standard objects, with `Math.f16round` and `Math.sumPrecise`; declared at the start of `scr-enhanced.d.ts`. | - |
| `Math` | The standard `Math` with the same results on every machine; `Math.random` draws from `random`. | - |

[script.md chapter 8](script.md#8-limits) names the globals that scripts do not have.
