# Enhanced Script

**English** | [한국어](script.ko.md)

How to write map scripts for SC:R Enhanced. The globals and interfaces of the script API are listed in [Enhanced Script API](script-api.md); their members are declared in [`scr-enhanced.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/scr-enhanced.d.ts) and [`core.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/core.d.ts).

- [1. Overview](#1-overview)
- [2. Getting started](#2-getting-started)
- [3. Tools](#3-tools)
- [4. Concepts](#4-concepts)
- [5. How-to](#5-how-to)
- [6. API reference](#6-api-reference)
- [7. Map protection](#7-map-protection)
- [8. Limits](#8-limits)
- [9. Map compatibility](#9-map-compatibility)

## 1. Overview

A map script is JavaScript stored inside the map file. SC:R Enhanced runs it with [QuickJS-ng](https://github.com/quickjs-ng/quickjs), compiled to WebAssembly, at the ECMAScript 2023 level; chapter 8 lists the limits.

- The map file keeps its own data as it is; the script package (the manifest, the scripts and the files of `resources/`) is stored after it.
- The script runs on every player's game in lockstep: the same code, at the same frame, with the same results. Every player of a game runs SC:R Enhanced.
- A replay holds the scripts and plays them again. It reads the resources from the map: keep the map in `<install>/userdata/mods/scr-enhanced/maps/`.

## 2. Getting started

These steps make a map with a script and play it. They need an SC4J install with SC:R Enhanced and a map made with a map editor, here `Map.scx`. Section 3.1 explains the commands.

### 2.1 Create a script folder

```powershell
SC4J.bat tool scr-enhanced script init my-map
```

The tool prints `Wrote the script folder my-map.` The folder `my-map` holds `manifest.json`, `main.js`, `jsconfig.json`, the declaration files `scr-enhanced.d.ts` and `core.d.ts`, and the empty folder `resources/` (section 3.3).

### 2.2 Write the first script

The new `main.js` prints `The script runs.` at the start of the game and writes a line to the log every game minute. Replace it with a script that also gives every human player 500 minerals:

```js
function onStart() {
    game.print('The script runs.');

    game.players.getHumans().forEach((player) => {
        player.addMinerals(500);
    });
}
```

`onStart` is a hook: the runtime calls it once, at the first frame (section 4.1).

### 2.3 Check and pack the map

```powershell
SC4J.bat tool scr-enhanced script check my-map
SC4J.bat tool scr-enhanced script pack Map.scx --script my-map -o Out.scx
```

`check` prints `No problems in my-map.` `pack` writes the map with the script package and prints the file and the compatibility mark:

```text
Packed 1 scripts and 0 resources into Out.sce.
The map is enhanced-only: the scripts change the game.
  main.js:5: CorePlayer.addMinerals or Player.addMinerals
```

`addMinerals` changes the game, so the map is `enhanced-only` and its file takes the extension `.sce` (chapter 9).

### 2.4 Play the map

```powershell
SC4J.bat tool scr-enhanced script run Map.scx --script my-map
```

`run` packs the folder into a copy of the map and starts SC:R Enhanced on it. The game shows `The script runs.`, and every human player starts with 500 more minerals.

To play the packed map without the tool, copy `Out.sce` to `<install>/userdata/mods/scr-enhanced/maps/` and choose it in the map list of SC:R Enhanced.

## 3. Tools

### 3.1 The script tool

The script tool is the tool `script` of the mod `scr-enhanced`. Run it with the start file of the SC4J install: `SC4J.bat` or the console program `SC4J-cli.exe` on Windows, `SC4J` on Linux and macOS.

```powershell
SC4J.bat tool scr-enhanced script <command> [arguments]
```

```sh
./SC4J tool scr-enhanced script <command> [arguments]
```

The examples use `SC4J.bat` and `.\gradlew.bat`; on Linux and macOS write `./SC4J` (or the path of the install's `SC4J`) and `./gradlew`. Relative paths are relative to the current folder.

| Command | What it does |
|---|---|
| `init <folder>` | writes a new script folder; the folder must be absent or empty |
| `init <folder> --ts` | writes a new TypeScript project (section 3.7); the folder must be absent or empty |
| `check <folder>` | prints the errors and warnings of a script folder |
| `run <map> --script <folder> [--melee] [--lan] [--watch] [--inspect[=<port>]] [--install <folder>]` | packs the folder into a copy of the map and starts SC:R Enhanced on it |
| `pack <map> --script <folder> -o <output>` | writes the map with the script package to `<output>`; an old package is replaced |
| `pack <map> --script <folder> -o <output> --protect` | the same, as a protected map (chapter 7) |
| `pack <map> --script <folder> -o <output> --compatibility <mark>` | the same, with the compatibility mark `enhanced-only`, `compatible` or `auto` (chapter 9) |
| `unpack <map> -o <folder>` | writes the script package of a map to a folder that is absent or empty |
| `trace <source map> --at <script>:<line>` | prints the original line of a line of a protected script |
| `trace <source map> --log <file>` | prints a file, such as a log, with the original lines |

The options of `run`:

- Without options `run` starts a Use Map Settings game. `--melee` starts a melee game against one computer of a random race.
- `--lan` hosts the game as a LAN game on UDP port 6118, which starts from its lobby by itself, so it runs with the rules of a multiplayer game (`game.settings.isMultiplayer()`, pause, cheats, saving).
- `--watch` packs the folder again after a change; the change loads when the map starts again.
- `--inspect` lets DevTools debug the script (section 3.8). `run` refuses `--inspect` together with `--lan`.
- `--install` names another SC4J install.

The copy of the map goes to `<install>/userdata/mods/scr-enhanced/script-run/`; the source map stays as it is. The client stays open after the game, and the command ends when it closes.

### 3.2 Running the tool from a clone

In a clone of this repository the same commands run with Gradle, paths relative to the repository root:

```powershell
.\gradlew.bat runScriptTool --args="init my-map"
```

```sh
./gradlew runScriptTool --args="init my-map"
```

- `run` starts SC:R Enhanced of the install that `installMod` uses, unless `--install` names another. Run `installMod` first.
- A build with an SC4J engine checkout makes the script host natives from the extracted wasmtime 50.0.3 C API release of this platform: name its folder with `-Psc4j.wasmtime.dir=<folder>` or the environment variable `SC4J_WASMTIME_DIR`. Without the natives `runScriptTool` fails.

### 3.3 The script folder

| File | Content |
|---|---|
| `manifest.json` | `{"name": "my-map", "main": "main.js", "api": "1"}`: the package name (the folder name), the script that runs first, the script API version; optionally `"compatibility"` (chapter 9) |
| `main.js` | the main script, an example with `onStart` and `onFrame` |
| `jsconfig.json` | editor settings: only the declaration files, scripts checked, every file its own module |
| `scr-enhanced.d.ts` | declarations of the upper API, the runtime and the standard objects |
| `core.d.ts` | declarations of the lower API `core` |
| `resources/` | files the script reads: GRP, anim, PNG and DDS, WAV and Ogg sounds, and any file as text or JSON |

- Only `manifest.json`, the `.js` files outside `resources/` and the files under `resources/` go into the map.
- Hidden files and folders, whose names start with `.` (such as `.DS_Store` and `.git`), stay out of the map and do not count when `init` and `unpack` need an empty folder.
- A `.js` file that names a source map file, as tsc writes it, takes the source map with it (section 3.7).

### 3.4 Editor completion

Open the folder in an editor with TypeScript-based JavaScript support, such as Visual Studio Code. `jsconfig.json` makes it complete and check the scripts against `scr-enhanced.d.ts` and `core.d.ts`, without browser or Node.js globals.

Give the parameter of a top-level function hook a type with JSDoc. The methods of `defineHooks` (section 4.1) get their types from the declarations without it.

```js
/** @param {UnitDiedEvent} event */
function onUnitDied(event) {
    log.info(event.getUnitType().getName());
}
```

### 3.5 Modules

Each `.js` file is a module with its own top level. `require` loads another script once and returns its `module.exports`; `./` and `../` are relative to the folder of the requiring script, other ids relative to the script folder, and `.js` may be left out. Add properties to `exports`, or assign `module.exports` to export another value.

```js
// bonus.js
exports.give = function (player, amount) {
    player.addMinerals(amount);
};
```

```js
// main.js
const bonus = require('./bonus');

function onStart() {
    game.players.getHumans().forEach((player) => bonus.give(player, 100));
}
```

Every module can define hooks (section 4.1). Call `require` in shared code (section 4.2): local code cannot load a new module.

### 3.6 Logs

`log.info`, `log.warn` and `log.error` write to the SC:R Enhanced log `<install>/userdata/logs/scr-enhanced/sc4j.log`, prefixed with the module name. Script errors go there too, with the script file and line that threw them (`main.js:12`); for an error of an API call, the line of the call. For TypeScript, see section 3.7.

### 3.7 TypeScript

Scripts can be written in TypeScript and compiled with `tsc` (checked with TypeScript 5.9). The map holds only the compiled JavaScript.

```powershell
SC4J.bat tool scr-enhanced script init my-map --ts
```

```text
my-map/                 the TypeScript project
  tsconfig.json         the tsc settings
  scr-enhanced.d.ts     declarations of the upper API, the runtime and the standard objects
  core.d.ts             declarations of the lower API core
  src/main.ts           the main source, an example with defineHooks
  script/               the script folder that is packed, filled by tsc
    manifest.json       {"name": "my-map", "main": "main.js", "api": "1"}
    resources/
```

`tsconfig.json`:

```json
{
    "compilerOptions": {
        "target": "ES5",
        "module": "commonjs",
        "moduleDetection": "force",
        "noLib": true,
        "types": [],
        "strict": true,
        "noImplicitReturns": true,
        "sourceMap": true,
        "rootDir": "src",
        "outDir": "script"
    },
    "files": ["scr-enhanced.d.ts", "core.d.ts"],
    "include": ["src/**/*.ts"]
}
```

- tsc writes `main.js` and its source map `main.js.map` next to `manifest.json`, and the same for each other source. It copies no other file: `manifest.json` and `resources/` stay in `script/`.
- `pack` and `run` read `script/` only. The `.ts` sources and the declaration files lie outside it and stay out of the map. A `.js.map` file is not packed itself: its `.js` file takes it inside the map.
- Define the hooks with `defineHooks` (section 4.1): tsc types their parameters and reports a misspelled hook name. tsc does not know that the runtime calls top-level function hooks: `noUnusedLocals` reports them, and a misspelled name goes unnoticed.
- Import modules with relative paths (`./bonus`).

```powershell
tsc -p my-map
SC4J.bat tool scr-enhanced script check my-map/script
SC4J.bat tool scr-enhanced script pack Map.scx --script my-map/script -o Out.scx
```

`tsc -w -p my-map` next to `run Map.scx --script my-map/script --watch` loads each compile when the map starts again. `--protect` works on the output too.

```ts
// main.ts
import { give } from './bonus';

defineHooks({
    onStart() {
        game.players.getHumans().forEach((player) => give(player, 100));
    }
});
```

```ts
// bonus.ts
export function give(player: Player, amount: number): void {
    player.addMinerals(amount);
}
```

What works with target ES5 (tsc writes its helpers into each file):

- classes with inheritance, `super`, getters and static members
- arrow functions, template strings, rest and default parameters
- `let` and `const`, also in loops with closures
- destructuring with defaults and rest elements
- spread in calls, arrays and objects
- optional chaining `?.` and `??`
- enums, const enums and namespaces
- generators
- `async` and `await` on the runtime's `Promise`; the jobs run as chapter 8 says
- `for...of` over arrays; over `Map`, `Set` and strings with `"downlevelIteration": true`
- imports between modules, default imports included

What does not:

- `noEmitHelpers` leaves the helpers out, and the scripts fail with a `ReferenceError`. `importHelpers` loads them from a module `tslib`: copy `tslib.js` of the npm package `tslib` into the script folder.
- `module` other than `commonjs`, `import()`, and the libraries of browsers and Node.js.

The runtime runs ECMAScript 2023, so the output of a higher target, up to ES2023, keeps more of the source as it is and runs as well. It also takes fewer steps (chapter 8) than the helpers that tsc writes for ES5. A new project uses ES5.

Errors in the log name the TypeScript file and line, relative to the project, such as `onFrame failed: Error: x (src/main.ts:12)`. This needs `"sourceMap": true` or `"inlineSourceMap": true`; without a source map an error names the compiled line (`main.js:72`). A line that tsc adds on its own, such as a helper, has no TypeScript line: its error names the compiled line too. `check` reports a source map file that a `.js` file names but that is missing or broken, and `pack` refuses it.

`pack` keeps only the lines of each source map: one entry per line, no names, no columns, no source contents, so the map and its replays stay small. `run` keeps the whole source map for DevTools. A protected map holds none (chapter 7).

`mapRoot` is not supported: keep each `.js.map` file next to its `.js` file.

### 3.8 DevTools

Chrome or Edge DevTools can debug the script of a running game: a console with completion, object previews and the script's log, the scripts in the Sources panel, breakpoints and stepping.

DevTools is off unless `run` starts the game with `--inspect`. The port is 9339; `--inspect=<port>` picks another.

```powershell
SC4J.bat tool scr-enhanced script run Map.scx --script my-map --inspect
```

- With `--inspect` the scripts of a single-player game or a replay run on a debug build of QuickJS, which has the debugger. Otherwise they run on the normal build; a multiplayer game always does.
- The debug build runs the same script with the same steps, a little slower; near the fuel and memory limits (chapter 8) it can stop at another point.
- With `--inspect` DevTools also debugs the other single-player games and the replays the client plays, such as the replay of the game just played.

When it attaches to a game, the message area shows `DevTools console: 127.0.0.1:9339, shared code` (`local code` in a replay).

To open it:

1. Open `chrome://inspect` (Edge: `edge://inspect`).
2. Choose Configure and add `127.0.0.1:9339`.
3. Click inspect under the target `SC:R Enhanced script`.

The log `<install>/userdata/logs/scr-enhanced/sc4j.log` also has the address of the DevTools window (`devtools://devtools/bundled/js_app.html?...`); paste it into the address bar to open it directly.

Console code runs between frames, at the frame start after `onFrame`. Its context decides what it may do (section 4.2); pick the context in the context menu at the top of the Console panel.

| Game | Contexts |
|---|---|
| single player, also `run` without `--lan` | `Shared code` (the default): may change the game and the script's variables; `Local code` |
| replay | `Local code` only: the shared-only functions throw |
| multiplayer | none: DevTools does not attach to the game, so a debugger can never make the games of the players differ |

What the console has:

- The main script's top-level names, `require`, `log` and the globals. Names that the console declares stay in the console.
- `$_`: the last result.
- `modules`: the top level of each loaded module by file name, such as `modules['bonus.js'].count`.
- Assigning a top-level name of the script, such as `score = 10`, changes it in shared code and throws a `TypeError` in local code.
- Objects expand. A unit, player, type or position shows its name (`Unit 12`, `Player 0`) and the values of its `get`, `is` and `has` methods.
- `log.info`, `log.warn`, `log.error` and the script's errors appear in the console, an error with its file and line. The error texts are those of QuickJS.
- A line has the step limit of one call (chapter 8). A line over the limit ends with an error; the script runs on.

The debugger:

- The Sources panel lists the scripts of the map by file name, read only. With TypeScript it shows the compiled `.js` files, and DevTools gets the source map of each one (section 3.7). With `"inlineSources": true` in `tsconfig.json` the source maps of `run` also hold the TypeScript sources; `pack` leaves them out.
- Breakpoints on a line, also with a condition; `debugger` statements; Pause on exceptions. With Pause on caught exceptions every thrown error pauses where it is thrown; otherwise only an error that no `catch` of the script stops pauses, at the last script frame it leaves.
- At a pause: the call stack; the variables of each frame (Local), of the functions around it (Closure) and the globals; Step over, into and out, Resume; console code runs in the selected frame and can change its variables, but not its constants.
- A pause holds the game: the game and its window stop until Resume. The console and the Scope panel still work while it is paused.

What it does not have:

- No column breakpoints, no Restart frame, no editing of the scripts, no profiler.
- Console code waits while the game runs no frame: while the game menu pauses the game, or while a replay is paused. After 5 seconds DevTools shows an error. While the debugger is paused, console code runs at once.
- While you type, DevTools previews names and property reads only; it calls no function.
- In local code, changing an object of the script, such as `state.score = 1`, or calling a function that does is not refused. As in the local hooks, do not change what shared code reads (section 4.4).
- The replay of a game whose console changed the game does not have those changes.
- The runtime's own code, its prelude, is never shown, and stepping never enters it.

Security:

- The server listens on 127.0.0.1 only.
- It refuses a request whose `Host` header is not a loopback host, and a request whose `Origin` header is neither DevTools (`devtools://`) nor a page on this machine (`http://127.0.0.1` or `http://localhost`, any port).

## 4. Concepts

### 4.1 Hooks and the frame

A hook is a function with a known name: a method of an object given to `defineHooks`, or a top-level function.

```js
defineHooks({
    onStart() {
        game.print('Defend the base.');
    },

    onFrame(frame) {
        if (frame === Time.fromMinutes(10)) {
            game.print('You won.');
        }
    }
});
```

```js
function onStart() {
    game.print('Defend the base.');
}
```

Both kinds run the same way: in every module that has the hook, in load order, with the same step limit and errors. Use `defineHooks` in TypeScript (section 3.7); in JavaScript it is an option that gives the editor the parameter types.

- Call `defineHooks` while the module loads, at its top level. A call from a hook or a timer throws.
- Every property of the object must be a function with a hook name; any other name throws a `TypeError` that names it, and `check` reports it.
- A module may call `defineHooks` more than once with other hooks. A hook defined twice in a module, by two calls or by a call and a top-level function, throws, and the module does not load.
- A method runs with `this` set to the object, a top-level function with `this` set to the module's top level.
- A top-level function, or a variable holding one, with a hook name is a hook of its module, exported or not. Give helpers other names: a helper `onLocalFrame` that another module calls every frame runs twice per frame. `check` warns of an exported hook name.

| Hook | When |
|---|---|
| `onStart()` | once, at the first frame |
| `onFrame(frame)` | every frame, before the triggers |
| `onUnitCreated`, `onUnitCompleted`, `onUnitDied`, `onUnitDamaged`, `onOrderIssued`, `onTargetAcquired`, `onUnitTrained`, `onResearchCompleted`, `onUpgradeCompleted`, `onSpellCast`, `onBulletCreated`, `onBulletHit`, `onOwnerChanged`, `onUnitLoaded`, `onUnitUnloaded`, `onPlayerLeft`, `onPlayerResult`, `onGameSaved` | the events of the frame, one call per event |
| `onBeforeDamage`, `onBeforeOrder`, `onBeforeTargetAcquired` | decisions: inside the game routine, the game read-only; change only the decision |
| `onLocalKeyDown`, `onLocalKeyUp`, `onLocalMouseDown`, `onLocalMouseUp`, `onLocalChat`, `onLocalButtonPressed`, `onLocalButtonTargeted` | input of the local player, before the game handles it; not in replays or for observers; `onLocalMouseDown` only for a button pressed over the map; keys while `game.pause()` holds only with `local.setKeyInputWhilePaused(true)` (section 5.18) |
| `onLocalFrame(frame)` | after each frame this machine plays |
| `onRender(screen)` | after `onLocalFrame`, to draw |

A frame runs, at the frame start before the triggers: `onStart` (first frame only), the due timers, the channel handlers, the event hooks, `onFrame`.

`game.every(frames, callback)` and `game.after(frames, callback)` add timers; `Time.fromSeconds`, `Time.fromMinutes` and `Time.fromMilliseconds` give the frames. Both return a `Timer` with `cancel()`.

A local input hook can call `event.consume()` to keep a key, mouse button, chat line or button press from the game.

A chat line that starts with `/` goes to the client's commands, also when no command has that name, and never reaches `onLocalChat`.

A decision hook changes the decision object: `setAmount` or `cancel` for damage, `setOrder`, `setTarget` or `reject` for an order, `setTarget` for a target.

A command moves its target off ground the unit cannot stand on before `onBeforeOrder` sees it: `getTargetPosition()` is where the unit goes, `getRequestedPosition()` where the player clicked.

`onBeforeOrder` also gets the orders a game routine puts into a unit's queue itself (`isInserted()`), such as a computer unit's `ComputerReturn` to its guard post. A rejected inserted order stays out of the queue, and `onOrderIssued` does not report it. Rejecting `ComputerReturn` keeps computer units that a script leads from walking back.

A damage amount the hook lowers, to 0 too, still takes at least half a hit point per hit, as every weapon hit does in StarCraft: Remastered; only `cancel` leaves the unit untouched.

### 4.2 Shared code and local code

| | Shared code | Local code |
|---|---|---|
| Where | the module top level, `onStart`, `onFrame`, timers, event hooks, decision hooks, channel handlers, `onPressed` of a script button | `onLocalFrame`, `onRender`, the `onLocal*` input hooks, `onLocalPressed` of a script button |
| Runs | on every player's game and in every replay, the same way | on this player's machine only |
| May | change the game, add timers, create channels and buttons, draw random numbers, load modules | read the game, use `local`, draw, move the local screen, lock the local camera input, send over channels |
| May not | use `local` (throws a `TypeError`) | change the game, add or cancel timers, create channels, draw random numbers, load modules (each throws a `TypeError`) |

A member marked `Shared code only.` or `Local code only.` in the declarations throws a `TypeError` on the other side; `Only in onRender.` throws outside `onRender`. A member that changes the game also throws a `TypeError` inside a decision hook, where the game is read-only. [Enhanced Script API](script-api.md) lists the markers of each interface.

### 4.3 From local input to shared code

Local code cannot change the game. It sends a value over a channel, and the channel's handler runs as shared code on every player's game at the frame the game runs the command, in every replay too.

```js
const votes = sync.createChannel((player, value, units) => {
    game.print(player.getName() + ' votes ' + value);
});

defineHooks({
    onLocalChat(event) {
        if (event.getText() === '-easy' || event.getText() === '-hard') {
            votes.send(event.getText().substring(1));
            event.consume();
        }
    }
});
```

A player who types `-easy` sends `easy`, and every player's game shows the vote.

- Create channels in shared code, in the same order on every game: at the module top level or in `onStart`.
- The handler gets the sending player, the value, and the live units the player had selected.
- A value is `null`, a boolean, a number, a string, or an array or plain object of these. It comes from another player's game, so check its kind before using it; the declarations give it the type `unknown`.
- `send` in shared code sends once from every human player's game.
- `sync.createPlayerValue(initial)` keeps one value per player on its own channel: `get(player)`, `set(value)` for the sending player, `set(player, value)`.

A script button (section 5.4) uses a channel of its own: `onPressed` is its handler.

### 4.4 Determinism

Shared code must give the same result on every game, or the games split.

- Use `random` (`next()`, `nextInt(bound)`, `chance(probability)`) for random numbers. It is seeded from the game seed and is the same on every game; `Math.random()` draws from it as well. Both are shared code only.
- There is no `Date` and no clock. Count frames: `game.getFrame()`, `game.getElapsedTime()`, timers.
- Local code must not change a variable that shared code reads. Pass local input to shared code through a channel.
- When the game goes back to an earlier frame, the local hooks after it run again in the same order, so the local variables come back. Their logs, channel sends, camera moves and pause requests are not repeated. `onRender` runs for shown frames only.
- Sprite and image slots can differ between players: the pools also hold the buildings each player remembers in the fog of war. Shared code may show sprites and images but must not let their ids decide the game.
- `local.*` and the local selection differ between players; they are local code only.
- `Math` gives the same results on every machine, and the step limit (chapter 8) counts the same steps on every machine: a shared call reaches it at the same point on every game.
- The fuel limit and the memory limit (chapter 8) can differ between machines near their edge. Keep shared code well below both: a shared call that reaches either stops the script.

### 4.5 Errors

- An error that a hook, timer or handler does not catch ends that call only, and is logged with the call, the error and its line, such as `onFrame failed: TypeError: cannot read property 'x' of null (main.js:12)`. The error texts are those of QuickJS.
- A shared call that reaches the step limit or the fuel limit, or runs out of memory (chapter 8), stops the script for the rest of the game: `onFrame reached the step limit; the script stopped.`
- A local call that reaches one of them ends that call only; an `onRender` call that reaches one draws nothing.
- Recursion deeper than the stack allows throws a `RangeError` (`Maximum call stack size exceeded`), which the script can catch.

## 5. How-to

### 5.1 Give minerals on a timer

Goal: every human player gets 50 minerals every 30 seconds, for 10 minutes.

```js
const bonus = game.every(Time.fromSeconds(30), () => {
    game.players.getHumans().forEach((player) => {
        player.addMinerals(50);
        player.print('+50 minerals');
    });
});

game.after(Time.fromMinutes(10), () => bonus.cancel());
```

Result: every 30 seconds each human player gets 50 minerals and the text `+50 minerals`; after 10 minutes the timer stops.

### 5.2 Create and place units

Goal: create a unit at a position and send it where a ground unit can walk.

```js
const start = Position.of(640, 640);
const target = Position.of(2048, 1024);

function onStart() {
    const player = game.players.get(0);
    const marine = game.units.create(UnitType.TerranMarine, player, start);

    if (marine === null) {
        log.warn('No room for the Marine.');
    } else if (marine.canReach(target)) {
        marine.issueOrder(Order.Move, game.map.findWalkablePosition(target, marine));
    }
}
```

Result: player 1 gets a Marine at 640, 640, which walks toward 2048, 1024 when it can reach it.

- `game.units.create` creates a unit as the Create Unit action does, but a failed creation shows no message and returns `null`. `game.units.findPlacement(type, player, position)` gives the position `create` would place the unit at, or `null`.
- `game.map.findWalkablePosition(position, unit)` gives the position a move command to `position` sends the unit to: the position itself, or walkable ground near it on the unit's side.
- `game.map.isReachable(from, to)` and `unit.canReach(position)` tell whether a ground unit can walk there.
- Traps (Floor Gun Trap, Floor Missile Trap and the wall traps) are doodads. As in StarCraft: Remastered, Create Unit does not create them, since their type lacks the units.dat flag Unit Listing; a map that wants them sets it first: `UnitType.SpecialFloorGunTrap.setAvailabilityUnitListing(true)`.
- A trap is cloaked until a target comes in range: only its owner and players with a detector see it, and it shows itself to attack. For a turret that is always visible, use a unit type that is not a trap, such as a combat unit type with `setCanMove(false)`.

### 5.3 Give a unit its own stats

Goal: the Marines of player 1 get more hit points, range and speed than other Marines.

```js
defineHooks({
    onUnitCreated(event) {
        const unit = event.getUnit();

        if (unit.exists() && unit.getType() === UnitType.TerranMarine && unit.getOwner() === game.players.get(0)) {
            unit.setMaxHp(60);
            unit.setHp(60);
            unit.setWeaponRangeBonus(32);
            unit.setSpeedPercent(150);
        }
    }
});
```

Result: each new Marine of player 1 has 60 hit points, one tile more range and half again its speed; other Marines keep the values of units.dat.

- `unit.setMaxHp(hp)` sets the unit's own maximum hit points; `null` gives back the type's maximum.
- `unit.setWeaponRangeBonus(pixels)` adds range to the unit's weapons; a negative value shortens it.
- `unit.setSpeedPercent(percent)` scales the unit's movement speeds and acceleration; 100 is the native speed.
- The values last while the unit lives. The game uses them wherever it reads the value: repair, healing, regeneration, percentages and the display for the hit points; attacks and target searches for the range; walking and acceleration for the speed.

### 5.4 Add a command card button

Goal: a Command Center gets a button that buys a Marine for 100 minerals.

```js
const COST = 100;

display.commandCard.createButton({
    unitType: UnitType.TerranCommandCenter,
    position: 5,
    icon: 0,
    text: 'Call a Marine (100)',
    hotkey: 'B',
    isEnabled: (unit) => unit.getOwner().getMinerals() >= COST,
    onPressed: (player, units) => {
        units.forEach((unit) => {
            if (player.getMinerals() >= COST) {
                player.subtractMinerals(COST);
                game.units.create(UnitType.TerranMarine, player, unit.getPosition());
            }
        });
    }
});
```

Result: a selected Command Center shows the button at position 5, the middle of the card. It is gray while its owner has less than 100 minerals; a press takes 100 minerals and creates a Marine next to each selected Command Center.

- `createButton` is shared code; call it at the module top level or in `onStart`.
- `position` is the card position 1 to 9; `icon` is a cmdicons frame.
- `isEnabled(unit)` returns `true` (enabled), `false` (gray) or `null` (hidden). It must read only the game, never `local`: every game calls it again when the press runs.
- The card fills each position with the first button that is not hidden; a gray button takes a position too, and a second shown button of the same position moves to the next one. Of several script buttons at one position, all but one must return `null`, not `false`.
- A hotkey presses the first enabled button with that hotkey, in card order. A script button with the hotkey M, S or A loses to Move, Stop and Attack (positions 1 to 3) while they are enabled; give it another letter.
- `onPressed(player, units, target)` is shared code; `units` are the selected units for which `isEnabled` returned `true`.
- `target: true` makes a target button: the player picks a unit or a point, and `target` holds `position` and `unit`.
- `onLocalPressed(event)` runs first, on the pressing machine, for the press and, for a target button, for the target too; `event.getRecord().kind` tells them apart (`InputKind.ButtonPressed`, `InputKind.ButtonTargeted`). `event.consume()` sends nothing; a consumed press of a target button starts no targeting.

### 5.5 Show messages and draw on the screen

Goal: show texts to the players and draw a clock and markers.

Shared code shows messages:

```js
function onStart() {
    game.print('Defend the base for 10 minutes.');
    game.players.get(0).print('You are the defender.');
}
```

Local code draws in `onRender`; the drawing stays until the next call:

```js
function onRender(screen) {
    const seconds = game.getElapsedTime();
    const clock = Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0');

    screen.drawText(clock, screen.getWidth() / 2, 8, {font: Font.Large, color: Color.Yellow, align: Align.Center});

    const player = local.getPlayer();

    if (player !== null) {
        player.units.getAll().forEach((unit) => {
            if (unit.getType() === UnitType.TerranGhost) {
                screen.world.drawCircle(unit.getX(), unit.getY(), 24, {color: Color.Cyan});
            }
        });
    }
}
```

Result: every player reads the first message, player 1 also the second; each player sees the elapsed time at the top of the screen and a circle around each of their own Ghosts.

- `screen` draws in interface units (480 high, `screen.getWidth()` wide), `screen.world` in map pixels above the units, `screen.ground` in map pixels above the terrain and below the units, `screen.minimap` in map pixels on the minimap.
- `drawImage` draws a picture of `resources/`: `game.map.resources.getImage('logo.png')`; with `source: {x, y, width, height}` it draws a part of the picture, as a frame of a sprite sheet.

### 5.6 React to a unit death

Goal: the killer of a Zergling gets 5 minerals.

```js
defineHooks({
    onUnitDied(event) {
        const killer = event.getKillerPlayer();

        if (event.getUnitType() === UnitType.ZergZergling && killer !== null) {
            killer.addMinerals(5);
        }
    }
});
```

Result: each Zergling death gives the killing player 5 minerals.

The event holds the values of the moment the unit died: `getUnit()`, `getUnitType()`, `getOwner()`, `getKiller()`, `getKillerPlayer()`, `getWeapon()`, `getPosition()`. The unit may be gone already.

### 5.7 Damage and kill units

Goal: hurt units from a script, with a source that the death and the kill count name.

```js
game.every(Time.fromSeconds(1), () => {
    game.units.find({type: UnitType.ZergZergling}).forEach((zergling) => {
        zergling.applyDamage(10, game.players.get(0), {damageType: DamageType.Explosive});
    });
});
```

Result: every second each Zergling takes a hit of 10 explosive damage from player 1; a Zergling that dies counts as a kill of player 1.

- `unit.applyDamage(amount, source, options)` hits as a weapon does, through the game's weapon damage routine: `onBeforeDamage` decides the amount, then the hallucination factor, acid spores, the defensive matrix, shields, armor and the damage type against the unit's size apply, and the death and the kill count for the source.
- `source` is a unit or a player and is needed: a weapon hit always has an attacking player.
- `weapon: WeaponType.GaussRifle` names the weapon in `onBeforeDamage`, `onUnitDamaged` and `onUnitDied` and gives its damage type; the amount stays the given one, without the weapon's upgrade.
- `damageType` is `DamageType.Normal`, `Explosive`, `Concussive`, `IgnoreArmor` or `Independent`; by default the weapon's, without a weapon `Normal`.
- A hit takes at least half a hit point, and an invincible unit takes nothing.
- `unit.damage(hp, source)` takes exactly `hp` hit points off, as the last step of a hit does: shields, armor, the damage type and `onBeforeDamage` do not apply. A unit whose hit points run out dies.
- `unit.kill(source)` kills through the same routine. The source is a unit (its owner is the killing player) or a player; the death event names it, and the kill counts for it. `unit.kill()` without a source kills as Kill Unit does, credited to nobody.
- All three are shared code only.

### 5.8 Build your own console

Goal: place, hide and resize the parts of the console, and read where they are on the screen.

Local code reads where things are on the screen, in the units `screen` draws in, at any interface size and zoom:

```js
const card = display.console.getControl(ConsoleControl.CommandCard);

defineHooks({
    onRender(screen) {
        const pointer = local.getPointerPosition();
        const area = card.getRectangle();

        if (pointer !== null && area !== null && pointer.x >= area.x && pointer.x < area.x + area.width &&
            pointer.y >= area.y && pointer.y < area.y + area.height) {
            screen.drawRectangle(area.x, area.y, area.width, area.height, {color: Color.Yellow});
        }
    }
});
```

Result: while the pointer is over the command card, a yellow frame is drawn around it.

- `local.getPointerPosition()` gives the pointer in interface units; `local.getInterfaceWidth()` and `local.getInterfaceHeight()` give the interface size outside `onRender` too.
- `getRectangle()` of a console control and `getChildRectangle(id)` of one of its controls (a command card button, the minimap area) give what the client last drew, or `null` while hidden. `display.console.getMinimapRectangle()` gives the minimap area.
- `ConsoleChild` names the controls of the console dialogs for `setChildVisible`, `setChildPosition`, `restoreChild` and `getChildRectangle`: `ConsoleChild.MinimapArea`, `MinimapTerrain`, `CommandCardButton1` to `CommandCardButton9`, `SelectionWireframe`, `ResourcesCountdown`, `MenuButton` and more. The declarations list them all.
- `setAnchor(ConsoleAnchor.Right)` makes the positions of a control stand at the interface's right edge: a layout made for 640 units stays at the same distance from the right edge at any width. `Left` and `Center` (the default) work the same way.
- `ConsoleControl.GameTimer`, `ConsoleControl.Apm` and `ConsoleControl.Messages` are the game timer, the APM and the message lines. `getControl(control).setVisible(false)` hides one even while the user's option shows it; `setVisible(true)` shows it again as the user's option does. The user's settings do not change. A hidden APM gives no low APM alert. These three are only shown or hidden: their other functions throw a `RangeError`.
- `ConsoleControl.Art` is the console art: the frame, the time and APM plates and the portrait overlay. It is only shown or hidden. While it is hidden, the map shows through the console and the map view takes the whole screen height: selection boxes, the pointer, scrolling, camera jumps and Center View reach the bottom edge. While the art is shown, the map view ends at the console, whichever other parts are hidden.
- `display.console.setVisible(false)` hides every console part, the art included, and `setVisible(true)` shows every part again. With every part hidden the console draws nothing, the message lines and the chat box included, and takes no clicks. `display.console.isVisible()` is `true` while any part is shown. To hide only some parts, hide them one by one.
- While `ConsoleControl.TextBox` is hidden, Enter opens no chat box.
- `display.console.setMinimapSize(size)` draws the minimap area `size` units wide and high instead of 128; clicks follow it. The minimap dialog grows with it to `10 + size` by `37 + size` units, the area still at 6, 33 from its top left. At its installed place the dialog keeps its bottom left, so the area stays on the screen; a dialog placed with `setPosition` keeps its top left.

```js
const SIZE = 160;
const minimap = display.console.getControl(ConsoleControl.Minimap);

display.console.setMinimapSize(SIZE);
minimap.setAnchor(ConsoleAnchor.Right);
minimap.setPosition(640 - (10 + SIZE), 480 - (37 + SIZE));
```

Result: the minimap stands in the bottom right corner at any interface width.

```js
display.console.getControl(ConsoleControl.GameTimer).setVisible(false);
display.console.getControl(ConsoleControl.Apm).setVisible(false);
```

Result: the game timer and the APM are hidden; the messages and the chat stay.

```js
display.console.setVisible(false);
display.console.getControl(ConsoleControl.Minimap).setVisible(true);
```

Result: only the minimap shows, and the map view takes the whole screen height.

### 5.9 Read data files

Goal: keep data of the map in a file of `resources/`.

```js
const heroes = game.map.resources.readJson('data/heroes.json');

function onStart() {
    log.info('Heroes:', heroes.length);
}
```

Result: `heroes` holds the parsed content of `resources/data/heroes.json`, and the log shows the number of its entries.

- `game.map.resources.readText(name)` reads any file of `resources/` as UTF-8 text, and `readJson(name)` parses a JSON file.
- Each `readJson` call returns a new value. Reading works in shared and local code.

### 5.10 Play effects and animations

Goal: make units play an iscript animation, and show effects.

```js
game.every(Time.fromSeconds(5), () => {
    game.units.find({type: UnitType.TerranGhost}).forEach((ghost) => ghost.playAnimation(Animation.CastSpell));
});
```

Result: every 5 seconds each Ghost plays its spell animation.

- `unit.playAnimation(Animation.CastSpell)` plays an iscript animation as an order does, with the opcodes it has: an attack animation attacks the unit's target. A sprite in a section that must not be broken keeps its animation, and the unit's orders play their own animations again when their state changes. `Init` and `Death` are refused. Shared code only.
- `game.createEffect(spriteType, position)` creates a sprite that lives as long as its image scripts run; a looping effect never ends by itself. `sprite.remove()` removes the sprite of an effect, its images first, and returns `false` for the sprite of a unit or a bullet. Shared code only.
- `image.setFrame(frame)` draws a frame until the image's own frame changes; `image.holdFrame(frame)` keeps it while the image's iscript runs on, until `holdFrame(null)`. Both change only what is drawn. The frame includes the direction (`image.getDirection()`), and the image's graphics must have it.
- The selection circle, its vertical offset and the health bar width of a sprite type can be set: `spriteType.setSelectionCircle(size)` (0 to 9), `setSelectionCircleOffset(pixels)`, `setHealthBarWidth(pixels)`. A circle takes them when it is shown, a bar when it is drawn. Shared code only.

### 5.11 Draw units with pictures

Goal: draw a unit with frames of a PNG or DDS picture of `resources/`.

`game.map.resources.getSheet(name, layout)` reads a picture as frames of one size, row by row from the top left:

```js
const soldier = game.map.resources.getSheet('units/soldier.png', {frameWidth: 64, frameHeight: 64, directions: 17});

defineHooks({
    onUnitCreated(event) {
        const unit = event.getUnit();

        if (unit.exists() && unit.getType() === UnitType.TerranMarine) {
            display.images.replaceUnit(unit, {sheet: soldier, frameSets: [0, 0, 1, 2, 3, 3, 3, 3, 3, 3, 3, 3, 3]});
        }
    }
});
```

Result: each new Marine is drawn with the frames of `resources/units/soldier.png`, a sheet of four frame sets of 17 directions.

The layout:

- `frameWidth`, `frameHeight`: the frame size in picture pixels. `frameCount`: every whole frame by default.
- `directions: 17` for an image that turns: north, then clockwise to south; the west half is drawn mirrored.
- `scale`: picture pixels per map pixel, 1 (SD size), 2 (HD2) or 4 (HD).
- `anchorX`, `anchorY`: the pixel placed on the image position, the frame center by default. Sprites sort by their position, so an anchor at the foot of a tree draws units behind it when they stand north of the foot.
- `teamColor`: a picture of the same size whose alpha says how strongly a pixel takes the owner's color. `shadow`: a picture of the same size whose alpha is the shadow.
- `sd`: a GRP of the same frames, drawn in SD instead of the picture in the tileset palette.

A sheet works where a GRP and anims do: `display.images.replace(type, {sheet})`, `replaceUnit`, `image.replaceGraphics`. SD draws the frames in the map's tileset palette; HD and HD2 draw an anim built when the sheet is first drawn.

`frameSets` lets a sheet follow a script with more frame sets than it has: for each frame set the image's iscript plays, the frame set of the sheet that draws it. In the example a sheet of a walking unit with four frame sets replaces the Marine, whose iscript plays thirteen.

`replace` and `replaceUnit` take options for the shadow and the remains, `null` to draw nothing:

```js
display.images.replace(UnitType.TerranMarine.getFlingyType().getSprite().getImage(), null, {remains: null});

defineHooks({
    onUnitCreated(event) {
        const unit = event.getUnit();

        if (unit.exists() && unit.getType() === UnitType.TerranMarine) {
            display.images.replaceUnit(unit, {sheet: soldier}, {shadow: null, remains: null});
        }
    }
});
```

Result: no Marine leaves remains when it dies, and each new Marine is drawn with the sheet and without a shadow.

- `shadow`: the images of the sprite drawn with the shadow draw function, as the shadow the iscript creates below the unit. A sheet with a shadow picture draws its own shadow there already.
- `remains`: what the unit leaves when it dies: the images its sprite gets after the death, as the death animation, and the sprites those images create, as the remnant on the ground. They last until those sprites are gone.
- `images` `null` keeps the unit's own graphics. A unit's options win over those of its image type; `restore` and `restoreUnit` take back all three.

`image.play({frameSets, frameTime, graphics, loop})` shows frame sets one after another, each for `frameTime` game frames, then the image's own frame again. The direction of a turning image is added. `image.stopPlaying()` ends it; `setFrame` and `holdFrame` end it too. It changes only what is drawn and works in shared and local code:

```js
const castSheet = game.map.resources.getSheet('units/cast.png', {frameWidth: 64, frameHeight: 64});

defineHooks({
    onSpellCast(event) {
        const caster = event.getUnit();
        const sprite = caster.exists() ? caster.getSprite() : null;
        const image = sprite === null ? null : sprite.getMainImage();

        if (image !== null) {
            image.play({graphics: {sheet: castSheet}, frameSets: [0, 1, 2], frameTime: 4});
        }
    }
});
```

Result: a unit that casts a spell shows the first three frames of `resources/units/cast.png`, four game frames each, then its own frame again.

### 5.12 Register image, sprite and flingy types

Goal: place sprites that draw a sheet, and give a unit type a look of its own.

Register the types at the module top level or in `onStart`, in shared code; the same calls give the same types in every game and replay.

```js
const palm = game.map.resources.getSheet('trees/palm.png', {frameWidth: 96, frameHeight: 128, anchorY: 120, shadow: 'trees/palm-shadow.png'});
const palmImage = ImageType.create({sheet: palm, name: 'Palm'});
const palmSprite = SpriteType.create({image: palmImage, name: 'Palm'});

function onStart() {
    game.map.resources.readJson('data/palms.json').forEach((point) => game.createEffect(palmSprite, Position.of(point.x, point.y)));
}
```

Result: a palm stands at each point of `resources/data/palms.json` (an array of objects with `x` and `y`), with its shadow, sorted with the units at its foot.

- `ImageType.create({sheet, name, script, frameSets, animation, drawFunction})`: `script` is `ImageScript.Still` (frame 0 until Death), `ImageScript.Projectile` (a bullet), `ImageScript.Unit` (a unit without sounds, below) or an image type whose iscript, draw function, overlays and flags the new type copies; a copied unit script plays that unit's sounds too. `frameSets` gives, for each frame set the script plays, the frame set of the sheet that draws it. `animation: {frameSets, frameTime}` loops frame sets for every image of the type, as presentation.
- `SpriteType.create({image, name, selectionCircle, selectionCircleOffset, healthBarWidth, visible})`.
- `FlingyType.create({sprite, name, base, topSpeed, acceleration, haltDistance, turnRate, movementControl})`: the motion values of `base`, then those given.
- The game reads the frames of a registered image type: a sprite of the type gets the canvas of the sheet, which decides where it is seen and clicked.
- An effect of a registered sprite type is a sprite like a spell's: it sorts with units, takes the fog of the tiles it covers, and shows a shadow when the sheet has one. `sprite.playAnimation(Animation.Death)` ends a `Still` sprite a frame later.
- `UnitType.TerranMarine.setFlingyType(FlingyType.create({sprite, base: UnitType.TerranMarine.getFlingyType()}))` gives the units created afterwards the new look; with `script: ImageType.get(...)` they walk, attack and die as that image does. The portrait, wireframe and command icon stay those of the unit type.
- `ImageScript.Unit` is the script of a unit without sounds. It needs a sheet of 17 directions and plays 15 frame sets: 0 stand, 1 to 8 walk (one per frame), 9 aim and 10 fire (an attack fires the weapon the target needs, a spell casts the same way), 11 to 14 death (two frames each, then the unit is gone). A sheet with fewer frame sets maps them with `frameSets`. It does not move the unit: give the unit a flingy type that moves by flingy.dat, as the SCV's.

```js
const drillerSheet = game.map.resources.getSheet('units/driller.png', {frameWidth: 64, frameHeight: 64, directions: 17});
const driller = ImageType.create({sheet: drillerSheet, script: ImageScript.Unit, frameSets: [0, 1, 2, 3, 4, 1, 2, 3, 4, 5, 6, 7, 7, 7, 7]});
const drillerSprite = SpriteType.create({image: driller, selectionCircle: 1, healthBarWidth: 24});

UnitType.TerranSCV.setFlingyType(FlingyType.create({sprite: drillerSprite, base: UnitType.TerranSCV.getFlingyType()}));
```

Result: every SCV created afterwards is drawn with the eight frame sets of `resources/units/driller.png` and moves as an SCV.

### 5.13 Fire and hold bullets

Goal: fire bullets from a script, and stop bullets in the air.

```js
game.every(Time.fromSeconds(2), () => {
    game.units.find({type: UnitType.TerranMarine, owner: game.players.get(0)}).forEach((marine) => {
        game.createBullet(WeaponType.GaussRifle, marine, marine.getPosition(), {target: Position.of(1024, 1024)});
    });
});

defineHooks({
    onBulletCreated(event) {
        const storm = event.getBullet();

        if (storm.exists() && storm.getWeapon() === WeaponType.PsionicStorm) {
            storm.setHeld(true);
            game.after(Time.fromSeconds(3), () => {
                if (storm.exists()) {
                    storm.setHeld(false);
                }
            });
        }
    }
});
```

Result: every 2 seconds each Marine of player 1 fires its Gauss Rifle at 1024, 1024; each Psionic Storm stays still and harmless for 3 seconds, then deals its damage.

- `game.createBullet(weapon, source, position, {target, flingy, direction})` fires a bullet at a unit or a position, also with a flingy type of your own (section 5.12); it returns `null` when the game creates none. `bullet.detonate()` ends it as it ends at its target, and its Death applies the weapon.
- `bullet.setHeld(true)` holds a bullet from the next frame: no animation, no movement, no countdown, no hit and no damage over time; a held Psionic Storm deals no damage and does not end. `bullet.setHeld(false)` lets it go on, and `bullet.isHeld()` tells which.
- `setHeld` works in shared code only. A new bullet starts released; to hold every bullet, call it on `game.getBullets()` and in `onBulletCreated`.
- A target that dies while the bullet is held is gone when the bullet goes on, as for every bullet.

### 5.14 Play sounds

Goal: play a sound file of `resources/` where a unit dies.

```js
const alarm = game.map.resources.getSound('sounds/alarm.wav');

defineHooks({
    onUnitDied(event) {
        display.sound.playAt(alarm, event.getPosition());
    }
});
```

Result: each unit death plays `resources/sounds/alarm.wav` at the place of the death, on every player's game.

- `display.sound.playAt(sound, position)` plays a sound of `sfxdata.dat` by its id, or a sound file of `resources/`.
- `getSound` reads a RIFF WAVE of 8-bit, 16-bit or 24-bit PCM, mono or stereo, or an Ogg Vorbis file; another file throws an `Error`.
- A sound file plays on the channels of Play WAV, at full volume on the screen and fading to silence 512 pixels outside it, whether the players see the position or not.
- Shared code plays it on every player's game. Local code plays it on this machine only, with the sounds of the next frame start.

### 5.15 Change the terrain

Goal: change the tiles of the map while the game runs.

```js
const wall = game.map.tileset.getTile(12, 0);

function onStart() {
    const tiles = [];

    for (let index = 0; index < 96 * 96; index++) {
        tiles.push(wall);
    }

    game.map.terrain.setTiles(0, 0, 96, 96, tiles);
    game.map.terrain.fillTiles(10, 4, 3, 2, wall);
    game.map.terrain.copyTiles(0, 0, 8, 8, 40, 40);
}
```

Result: at the next trigger step the top left 96 by 96 tiles show the tile of group 12, index 0, as on a map that had them from the start.

- `game.map.terrain` changes the tiles of the map in shared code. The changes apply together at the next trigger step.
- `setTile(tileX, tileY, tile)` sets one tile. `setTiles(left, top, width, height, tiles)` sets a rectangle in one call, from Tiles or tile ids row by row; a 96 by 96 rectangle costs one call.
- `fillTiles` and `copyTiles` take a location, or a rectangle of tiles (`left, top, width, height`). A rectangle that leaves the map throws a `RangeError` and changes nothing.
- Ground units on tiles that became unwalkable move to the nearest free walkable ground and start their current order again, so a moving unit keeps moving to its target. Buildings stay.
- `terrain.creep.fillTiles(left, top, width, height)` or `fillTiles(location)` adds creep to every tile of the area that can take it, as a finished building does under its footprint, and returns the number of tiles that took creep.

`replaceTileImage(tile, image)` gives a tile's megatile a picture of `resources/`, at the module top level or in `onStart`:

```js
game.map.terrain.replaceTileImage(game.map.tileset.getTile(12, 0), game.map.resources.getImage('tiles/wall.png'));
```

Result: every tile that shows the megatile of that tile draws `resources/tiles/wall.png`.

- Every tile that shows the same megatile shows the picture; pick a tile the map does not use elsewhere, then place it with `setTile`.
- The picture is 32, 64 or 128 pixels square (any multiple of 32). HD and HD2 draw it stretched over the tile with its alpha, over the installed tile; SD draws its opaque pixels in the tileset palette.
- The picture changes only what is drawn: walkability, buildability and sight stay those of the tile.

### 5.16 Make the map dark

Goal: only light gives sight: explored tiles are black, and units see nothing.

```js
const campfire = game.map.locations.findByName('Campfire');

game.vision.setExploredBrightness(0);
UnitType.TerranMarine.setSightless(true);

function onFrame() {
    if (campfire !== null) {
        game.vision.reveal(game.players.getHumans(), campfire.getCenter(), 4);
    }
}
```

Result: Marines reveal nothing, explored tiles outside sight are black, and the human players see the tiles around the location `Campfire`.

- `game.vision.setExploredBrightness(level)` sets how bright explored tiles that are not seen now are drawn, from 0 (black, as tiles not explored yet) to 255. `null` gives the normal brightness again, half of `getFogBrightness()`. Other values throw a `RangeError`.
- Shared code sets it for every player, local code only on this machine, like `setFogBrightness`. It changes only the world view: the minimap, the tiles and the game stay the same.
- `unitType.setSightless(true)` makes units of the type reveal nothing, as the Nuclear Missile, in shared code. Its owner then does not see such a unit outside light or other sight either.
- A sight range of 0 still reveals the tiles around a unit; use `setSightless` for no sight at all.

### 5.17 Lock the camera and zoom

Goal: a map with a fixed camera locks the player's camera input and places the screen itself.

```js
const view = Position.of(1024, 768);

function onLocalFrame() {
    for (let id = 0; id < CameraInput.getCount(); id++) {
        local.setCameraInputEnabled(CameraInput.get(id), false);
    }

    local.setScreenPosition(view);
}
```

Result: the player cannot move the camera, and the screen stays at 1024, 768.

- `local.setCameraInputEnabled(input, enabled)` lets a kind of camera input move the camera or locks it: `CameraInput.EdgeScroll` (with the drag panning of `/pan`), `KeyScroll`, `Minimap`, `Hotkeys` (stored screen positions, the last alert, the active unit, control groups, the portrait) and `Zoom`. `local.isCameraInputEnabled(input)` tells which.
- It works in local code only and locks only this machine's camera; a call in every player's local code locks every player.
- The lock stays as last set when the script stops. It holds in replays too; check `local.isReplay()` to leave the replay camera free.
- Center View of the triggers, `local.setScreenPosition` and `local.setZoom` still move the camera.
- Orders, targets and pings on the minimap still work. Shift+F2 to F4 still store screen positions, and control groups are still selected.
- The user's own scroll settings stay as they are.

A cinematic scene can zoom the camera too:

```js
let started = false;

function onLocalFrame() {
    if (!started && local.setZoom(1.5, 2000)) {
        started = true;
        local.setCameraInputEnabled(CameraInput.Zoom, false);
    }
}
```

Result: the view zooms to 1.5 over 2 seconds and stays there.

- `local.setZoom(zoom, duration)` zooms this machine's game view about the middle of the game screen. The zoom is relative to the native scale: 1 is the normal view, 2 twice as near, 0.5 twice as far. It returns `false` while the client shows no game view.
- Without a duration, or with 0, the zoom changes at once. With a duration in milliseconds it eases over that time; a new call replaces it.
- `local.getZoom()` gives the current zoom, `local.getMinimumZoom()` and `local.getMaximumZoom()` the limits, which change with the window size. A zoom outside them is clamped. All three are `null` while the zoom is unknown.
- The script's zoom needs no `/zoom on`. The player's own zoom (the wheel after `/zoom on`, `/zoom 150`, `/zoom reset`) stops an eased zoom and changes the zoom again; lock `CameraInput.Zoom` to keep the script's zoom.
- The zoom is local: it changes no game state, no replay holds it, and it stays when the script stops.

### 5.18 Pause the game

Goal: the player pauses and resumes the game with the Pause key.

```js
const toggle = sync.createChannel(() => {
    if (game.isPaused()) {
        game.resume();
    } else {
        game.pause();
    }
});

function onLocalFrame() {
    local.setKeyInputWhilePaused(true);
    local.setPointerRecentredAtResume(false);
}

function onLocalKeyDown(event) {
    if (event.getKey() === Key.Pause) {
        toggle.send(1);
        event.consume();
    }
}
```

Result: in a single-player game the Pause key pauses the game and resumes it, and the pointer stays where it is at the resume.

- `game.pause()` pauses the game as the Pause Game action does, and `game.resume()` resumes it. Both do nothing in a multiplayer game.
- While `game.pause()` holds, the game runs no frame: the frame number, units and bullets stop. The triggers, `onFrame` and the channel handlers keep running at every trigger step with the frame number unchanged, so a channel value sent in the pause is handled in the pause.
- No key reaches `onLocalKeyDown` and `onLocalKeyUp` in the pause, as in StarCraft: Remastered. `local.setKeyInputWhilePaused(true)` lets the keys reach them, also in the pause of a map's Pause Game action. The keys that work in the pause (Ctrl+M, Ctrl+S, F5, Alt+Enter, Alt+F1, Ctrl+Alt+F and the edit keys), Enter and F10 stay with the game. Mouse buttons reach `onLocalMouseDown` in the pause anyway.
- At the resume the pointer moves to the middle of the game screen, as in StarCraft: Remastered. `local.setPointerRecentredAtResume(false)` leaves it where it is.
- Both switches are local code only, work only on this machine and stay as last set when the script stops. `local.isKeyInputWhilePaused()` and `local.isPointerRecentredAtResume()` tell which.
- `local.requestPause()` is the pause of the game menu instead: the game turns grey and shows who paused it, keys reach the local input hooks, and the triggers, `onFrame` and the channel handlers wait until the resume. It works in multiplayer games and takes one of the player's pauses.

## 6. API reference

The upper API is a set of globals over objects: units, players, types. The lower API `core` works on ids and raw values; the upper API is built on it, and scripts may call both.

[Enhanced Script API](script-api.md) lists every global and interface with a one-line description and its markers. The members, their parameters and their errors are declared in [`scr-enhanced.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/scr-enhanced.d.ts) and [`core.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/core.d.ts); `init` copies both into every new script folder.

## 7. Map protection

```powershell
SC4J.bat tool scr-enhanced script pack Map.scx --script my-map -o Protected.scx --protect
```

What `--protect` does:

- Each script loses its comments and spare whitespace, and the names declared inside functions and blocks get short names. The script runs as the original does.
- Every line of the protected script comes from one original line, so error lines can be traced back.
- The map is marked protected, and the replays of its games keep the mark. `unpack` refuses a protected map.
- The source map `Protected.scx.sourcemap.json` is written next to the output. The map does not hold it; keep it to yourself.
- For TypeScript the scripts lose their tsc source maps too. The source map next to the output holds their TypeScript lines instead.

What it does not do:

- It does not encrypt. Names that are looked up by name stay: top-level functions and variables of a module, hooks, `module.exports`, `exports`, `require` ids, property names, the API, and the text of strings.
- The files of `resources/` are stored as they are.

To read an error of a protected map, trace its location with the source map:

```powershell
SC4J.bat tool scr-enhanced script trace Protected.scx.sourcemap.json --at main.js:3
SC4J.bat tool scr-enhanced script trace Protected.scx.sourcemap.json --log sc4j.log
```

`trace` prints the original location, such as `main.js:5`. For TypeScript it prints the TypeScript file and line, such as `src/main.ts:12`, or the compiled line for a line that tsc added on its own.

## 8. Limits

- Language: ECMAScript 2023, with classes, `async`/`await`, generators, destructuring, spread, optional chaining and `let` and `const` in every loop. Each script is a plain script, not a module: there is no `import`/`export` and no top-level `await`; use `require` and `module.exports` (section 3.5).
- Undeclared names: an assignment to a name that neither the module nor a global declares (`count = 0` without `let`, `const` or `var`) makes it a top-level variable of the module, as a property set on the module's top-level `this` does; other modules do not see it. In strict code it throws a `ReferenceError` instead.
- Reserved names: names that start with `__sc4j` belong to the runtime. A module that declares one at its top level or assigns one without declaring it does not load, and `check` reports it.
- Promises: `Promise` works. Its jobs (`then`, `catch`, `finally`) run when the call into the script that queued them returns (the loading, a hook, a timer or a channel handler), within the same step limit. Promises do not wait for time: use `game.after`.
- Globals: no `eval`, no `Function` from strings, no `Date`, no `WeakRef` or `FinalizationRegistry`, no `setTimeout` or other timers.
- Step limit: each call into the script (loading, a frame, a decision, a local input, a local frame, a render) may take 500,000 steps. A step is a function call or a jump of the code (a loop test, the end of a loop body, a branch), or an element that some built-in functions visit; a short loop iteration takes two steps. That is about 250,000 iterations of a short loop, or about 160,000 iterations of a loop that calls a small function: a pass over every tile of a large map with a call per tile can take a whole frame. Use lookup tables instead of calls in such passes, and spread long work over frames with timers. A single built-in call that runs very long, such as sorting a huge array, reaches the fuel limit and ends the same way; the fuel limit can differ between machines near its edge.
- Heavy calls: a hook, a timer, a handler or the loading that uses more than half of the step limit or of the fuel limit writes a warning to the log and the DevTools console, at most once every 240 frames (10 seconds at Fastest) for each call of a module and each limit: `main.js: onFrame used 62% of the step limit.` Timers and channel handlers are named by their function, such as `timer spawnWave`, an anonymous one by its line, such as `Timer (main.js:6)`. The warning only logs; spread such work over frames before it reaches the limit.
- Recursion: calls nest at least 10,000 deep for ordinary functions, plain calls and calls through built-in functions such as `map` or `Reflect.apply` alike. Deeper recursion throws a `RangeError`.
- Memory: the scripts of a game share 64 MiB; near the limit the memory in use can differ between machines. A shared call that allocates past it stops the script: `onFrame ran out of memory; the script stopped.` A local call that allocates past it ends with `InternalError: out of memory`, and the script keeps running. The script cannot catch this error.
- Terrain: buildings stay when the tiles under them change; nothing moves or removes a building that stands on tiles that became unbuildable. Computer players keep planning with the regions of the terrain the game started with, also in a game loaded from a save.
- Script buttons: at most 256 per game.
- Types of your own: 256 image types, 256 sprite types and 128 flingy types per game. A sheet's canvas is at most 255 by 255 map pixels, a picture at most 4096 by 4096 pixels, and the graphics made of a map's sheets at most 256 MiB, one byte per texel and layer of each distinct frame they show (frames no graphics shows take nothing).
- Effects take sprite, image and effect slots that spells and dust use too; `createEffect` returns `null` when they are full.
- Saved games: a game can be saved once the script has started. The save holds the scripts and their state, not the resources: loading reads them from the map file the game was played on, or from a map in `<install>/userdata/mods/scr-enhanced/maps/`. A save loads only in the same SC:R Enhanced and SC4J version; StarCraft: Remastered and the SC:R mod do not load it. The replay of a loaded game holds the save it started from, so it plays only where that save loads.
- Start units: as in StarCraft: Remastered, a Use Map Settings game gives every player whose race in the map is User Selectable a town hall and four workers, with or without triggers, and keeps only the neutral preplaced units of those players. Set fixed races in the map, or remove the units in `onStart`.

## 9. Map compatibility

A map is `enhanced-only` or `compatible`:

- `enhanced-only`: the scripts change the game, so the map plays correctly only in SC:R Enhanced. `pack` writes it with the extension `.sce`, the same MPQ format as `.scm` and `.scx`; the scenario keeps its original or expansion version. StarCraft: Remastered and the SC:R mod do not list `.sce` files.
- `compatible`: the scripts only add graphics and conveniences, which StarCraft: Remastered and the SC:R mod do not run; the map plays the same there. It keeps `.scm` or `.scx`.

The mark comes from `--compatibility`, else from `"compatibility"` in `manifest.json`, else it is `auto`: `pack` scans the scripts and picks one. `pack` prints the file it wrote, the mark and its reasons:

```text
Packed 1 scripts and 0 resources into Out.sce.
The map is enhanced-only: the scripts change the game.
  main.js:12: Player.setMinerals
```

The scan:

- A gameplay member is a member of the declarations marked `Shared code only.` that changes the game. A member marked `works while the game is read-only` does not: `print`, sounds, the view, timers, channels, script buttons and the unit finder searches. Neither does a member marked `Changes graphics only.`, such as `replaceTileImage`.
- A decision hook (`onBeforeDamage`, `onBeforeOrder`, `onBeforeTargetAcquired`) counts as a gameplay use.
- The scan follows the type of a value from the globals, the hook parameters, `new Map()` and other declared objects, literals, members and method results, and from variables and properties that the scripts always assign the same type. `player.deaths.set(...)` counts, `new Map().set(...)` does not.
- A name that only gameplay members have counts on any value, such as `unit.kill()` in a helper function. A name that your own objects also have (an object literal property or `value.name = ...`) counts only on a value of a followed type.
- The scan cannot judge, warns, and picks `enhanced-only` for: a name that a declaration also has without changing the game (such as `set`) on a value of an unknown type, a computed member `value[key]` of an object with gameplay members, a computed member called on a value of an unknown type, `with`, and a script that does not parse.
- If the scan is wrong, set the mark by hand. A map marked `compatible` whose scripts seem to change the game gets a warning.

The output file takes the extension of the mark: an `enhanced-only` map replaces `.scm`, `.scx` or `.sce` at the end of `-o` with `.sce`, or adds `.sce` to a name without one; a `compatible` map keeps the `.scm` or `.scx` of `-o`, else takes the one of the input map, else the one its scenario version gives.

Not covered: a client of StarCraft: Remastered or the SC:R mod that joins a LAN game of a `.sce` map, a renamed file, and replays, which keep no mark.
