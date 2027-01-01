package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachineSettings;
import org.fogofwarlabs.sc4j.engine.script.ScriptRuntime;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptDatTables;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptHook;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptLogOutput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Tests the script and TypeScript projects of {@link ScriptProjectUtils} and that its declarations name exactly the globals, members, hooks and
 * type constants a script sees.
 */
final class ScriptProjectUtilsTest {
    private static final @NotNull String PRELUDE_FOLDER = "/org/fogofwarlabs/sc4j/screnhanced/script/prelude/";
    /**
     * The area files of the prelude, in load order.
     */
    private static final @NotNull List<String> PRELUDE_FILES = List.of("values.js", "types.js", "buttons.js", "game.js", "sync.js", "local.js",
                                                                       "command-card.js", "presentation.js", "render.js", "hooks.js");

    private static final long SEED = 1;

    /**
     * The deepest property path the declarations are followed to.
     */
    private static final int MAXIMUM_PATH_DEPTH = 3;
    /**
     * A plain type name, without type arguments, unions or array brackets.
     */
    private static final @NotNull Pattern TYPE_NAME = Pattern.compile("[A-Za-z_$][\\w$]*");

    /**
     * The globals of a map script that the declarations leave out: the entry points, which throw unless the map script calls them, and the
     * receiver of the module wrapper.
     */
    private static final @NotNull Set<String> UNDECLARED_GLOBALS = Set.of("__sc4jLoad", "__sc4jFrame", "__sc4jLocalFrame", "__sc4jRender",
                                                                          "__sc4jDecide", "__sc4jLocalInput", "__sc4jResetCalls",
                                                                          "__sc4jEnterConsole", "__sc4jExitConsole", "__sc4jDefineModule");
    /**
     * The standard globals that the map script changes: {@code Math}, whose {@code random} draws from the script RNG.
     */
    private static final @NotNull Set<String> REPLACED_GLOBALS = Set.of("Math");
    /**
     * The declared members of standard prototypes that each instance holds as its own property instead of the prototype.
     */
    private static final @NotNull Map<String, Set<String>> INSTANCE_MEMBERS = Map.ofEntries(
            Map.entry("RegExp.prototype", Set.of("lastIndex")),
            Map.entry("Error.prototype", Set.of("cause")),
            Map.entry("EvalError.prototype", Set.of("cause")),
            Map.entry("RangeError.prototype", Set.of("cause")),
            Map.entry("ReferenceError.prototype", Set.of("cause")),
            Map.entry("SyntaxError.prototype", Set.of("cause")),
            Map.entry("TypeError.prototype", Set.of("cause")),
            Map.entry("URIError.prototype", Set.of("cause")),
            Map.entry("AggregateError.prototype", Set.of("cause"))
    );

    /**
     * The constant tables whose members come from the game's type data: a mismatch prints the members to declare.
     */
    private static final @NotNull List<String> GENERATED_TABLES = List.of("UnitType", "WeaponType", "UpgradeType", "TechType", "Order", "Key");
    private static final @NotNull String GENERATED_COMMENT = "    // GENERATED ";

    private static final @NotNull String DECISION_HOOK_PREFIX = "onBefore";
    /**
     * The key of the prelude's hook names among the instance names.
     */
    private static final @NotNull String HOOK_NAMES = "hookNames";

    /**
     * The event kinds the stub {@code core} names, those of the map script's {@code core.events}.
     */
    private static final @NotNull List<String> EVENT_KINDS = List.of("UnitCreated", "UnitCompleted", "UnitDied", "UnitDamaged", "OrderIssued",
                                                                     "TargetAcquired", "UnitTrained", "ResearchCompleted", "UpgradeCompleted",
                                                                     "SpellCast", "OwnerChanged", "UnitLoaded", "UnitUnloaded", "BulletCreated",
                                                                     "BulletHit", "PlayerLeft", "PlayerResult", "GameSaved");
    /**
     * The instances of the upper API that the prelude makes over a stub {@code core}, by their interface.
     */
    private static final @NotNull Map<String, String> INSTANCES = Map.ofEntries(
            Map.entry("Player", "game.players.get(0)"),
            Map.entry("PlayerUpgrades", "game.players.get(0).upgrades"),
            Map.entry("PlayerTechs", "game.players.get(0).techs"),
            Map.entry("PlayerUnits", "game.players.get(0).units"),
            Map.entry("PlayerDeaths", "game.players.get(0).deaths"),
            Map.entry("PlayerKills", "game.players.get(0).kills"),
            Map.entry("PlayerScore", "game.players.get(0).score"),
            Map.entry("PlayerVision", "game.players.get(0).vision"),
            Map.entry("Location", "game.map.locations.get(0)"),
            Map.entry("Tile", "game.map.tileset.getTile(0, 0)"),
            Map.entry("Timer", "game.every(1, function () {})"),
            Map.entry("Grp", "game.map.resources.getGrp('a.grp')"),
            Map.entry("Anim", "game.map.resources.getAnim('a.anim')"),
            Map.entry("Position", "Position.of(1, 2)"),
            Map.entry("Unit", "prelude.createEvent(record(EventKind.UnitCreated.id)).getUnit()"),
            Map.entry("UnitTimers", "prelude.createEvent(record(EventKind.UnitCreated.id)).getUnit().timers"),
            Map.entry("UnitType", "UnitType.get(0)"),
            Map.entry("WeaponType", "WeaponType.get(0)"),
            Map.entry("FlingyType", "FlingyType.get(0)"),
            Map.entry("SpriteType", "SpriteType.get(0)"),
            Map.entry("UpgradeType", "UpgradeType.get(0)"),
            Map.entry("TechType", "TechType.get(0)"),
            Map.entry("Order", "Order.get(0)"),
            Map.entry("ImageType", "ImageType.get(0)"),
            Map.entry("Key", "Key.get(65)"),
            Map.entry("MouseButton", "MouseButton.get(0)"),
            Map.entry("UnitGroup", "UnitGroup.Men"),
            Map.entry("ScoreType", "ScoreType.get(0)"),
            Map.entry("ResourceType", "ResourceType.get(0)"),
            Map.entry("Alliance", "Alliance.get(0)"),
            Map.entry("GameSpeed", "GameSpeed.get(0)"),
            Map.entry("Cheat", "Cheat.BlackSheepWall"),
            Map.entry("GameMode", "GameMode.get(2)"),
            Map.entry("UnitSize", "UnitSize.get(0)"),
            Map.entry("DamageType", "DamageType.get(0)"),
            Map.entry("LocationFlag", "LocationFlag.LowGround"),
            Map.entry("DrawFunction", "DrawFunction.get(0)"),
            Map.entry("BulletState", "BulletState.get(0)"),
            Map.entry("Animation", "Animation.get(0)"),
            Map.entry("Sprite", "game.createEffect(SpriteType.get(0), Position.of(1, 2))"),
            Map.entry("SpriteImage", "game.createEffect(SpriteType.get(0), Position.of(1, 2)).getMainImage()"),
            Map.entry("Bullet", "prelude.createEvent(record(EventKind.BulletCreated.id)).getBullet()"),
            Map.entry("EventKind", "EventKind.get(0)"),
            Map.entry("InputKind", "InputKind.get(0)"),
            Map.entry("CameraInput", "CameraInput.get(0)"),
            Map.entry("DecisionKind", "DecisionKind.get(0)"),
            Map.entry("Channel", "sync.createChannel(function () {})"),
            Map.entry("PlayerValue", "sync.createPlayerValue(0)"),
            Map.entry("Image", "game.map.resources.getImage('a.png')"),
            Map.entry("Sound", "game.map.resources.getSound('a.wav')"),
            Map.entry("Sheet", "game.map.resources.getSheet('a.png', {frameWidth: 1, frameHeight: 1})"),
            Map.entry("ImageScript", "ImageScript.get(0)"),
            Map.entry("Font", "Font.get(0)"),
            Map.entry("Align", "Align.get(0)"),
            Map.entry("GraphicsKind", "Graphics.get(0)"),
            Map.entry("ConsoleControl", "ConsoleControl.get(0)"),
            Map.entry("ConsoleImage", "ConsoleImage.get(0)"),
            Map.entry("ConsoleAnchor", "ConsoleAnchor.get(0)"),
            Map.entry("ConsoleControlHandle", "display.console.getControl(ConsoleControl.Minimap)"),
            Map.entry("ButtonCondition", "ButtonCondition.get(0)"),
            Map.entry("ButtonAction", "ButtonAction.get(0)"),
            Map.entry("ButtonState", "ButtonState.Enabled"),
            Map.entry("ButtonKind", "ButtonKind.get(0)"),
            Map.entry("ButtonSet", "display.commandCard.getButtonSet(0)"),
            Map.entry("Button", "prelude.createButtonObject(0, 0)")
    );
    /**
     * A stub {@code core} with what the prelude reads while it runs and makes the objects above: one type of each kind, one player, one location
     * and every tile, no live unit or bullet, one sprite with its main image.
     */
    private static final @NotNull String STUB_CORE = """
                                                     (function () {
                                                         function types() {
                                                             return {getCount: function () { return 1; }, getName: function () { return 'Stub Type'; }};
                                                         }
                                                         return {
                                                             unitType: types(), weaponType: types(), flingyType: types(), spriteType: types(), imageType: types(), upgradeType: types(),
                                                             techType: types(), orderType: types(),
                                                             dat: {units: {}, weapons: {}, flingy: {}, sprites: {}, images: {}, upgrades: {}, techdata: {}, orders: {}},
                                                             events: {getKindCount: function () { return KINDS.length; }, getKindName: function (kind) { return KINDS[kind]; }},
                                                             command: {submit: function () {}},
                                                             player: {getCount: function () { return 1; }},
                                                             unit: {exists: function () { return false; }},
                                                             location: {getCount: function () { return 1; }},
                                                             terrain: {isValidTile: function () { return true; }},
                                                             sprite: {exists: function () { return true; }, getGeneration: function () { return 1; },
                                                                      createEffect: function () { return 0; }, getMainImage: function () { return 0; }},
                                                             image: {exists: function () { return true; }, getGeneration: function () { return 1; }},
                                                             bullet: {exists: function () { return false; }},
                                                             game: {getFrame: function () { return 0; }, getFrameDuration: function () { return 42; }},
                                                             resources: {getGrp: function () { return 0; }, getAnim: function () { return 1; }, getImage: function () { return 2; },
                                                                         getSound: function () { return 3; }, getSheet: function () { return 4; }},
                                                             buttons: {getSetCount: function () { return 250; }, getConditionCount: function () { return 1; },
                                                                       getConditionName: function () { return 'Stub Condition'; }, getActionCount: function () { return 1; },
                                                                       getActionName: function () { return 'Stub Action'; }},
                                                             screen: {}, world: {}, minimap: {}
                                                         };
                                                     })()
                                                     """;
    /**
     * The values of every event, decision and input record: one unit that no longer exists, no other unit; {@code record(kind)} copies them with a
     * kind.
     */
    private static final @NotNull String EVENT_VALUES = """
                                                        var values = {frame: 0, unit: 1, unitGeneration: 0, unitType: 0, owner: 0, player: 0, weapon: 0, amount: 0, order: 0, target: -1,
                                                                      targetGeneration: -1, targetX: 0, targetY: 0, buildType: 0, queued: false, tech: 0, upgrade: 0, level: 1, source: -1,
                                                                      sourceGeneration: -1, killer: -1, killerGeneration: -1, killerPlayer: 0, sourcePlayer: 0, producer: -1,
                                                                      producerGeneration: -1, transport: -1, transportGeneration: -1, previousOwner: 0, reason: 0, result: 3, missed: false,
                                                                      key: 65, button: 0, modifiers: 0, positioned: false, x: 0, y: 0, text: '', consumed: false, cancelled: false,
                                                                      rejected: false, set: 0, position: 1, condition: 0, conditionValue: 0, action: 0, actionValue: 0, hotkey: false,
                                                                      bullet: 0, bulletGeneration: 1};
                                                        function record(kind) {
                                                            var copy = {kind: kind};
                                                            for (var key in values) {
                                                                copy[key] = values[key];
                                                            }
                                                            return copy;
                                                        }
                                                        """;
    /**
     * Gives the area files of the prelude the stub {@code core} and the global {@code prelude} of their names, and makes their exports globals.
     */
    private static final @NotNull String PRELUDE_AREAS = """
                                                         function definePreludeArea(area) {
                                                             var result = area(core, prelude);
                                                             ['exports', 'shared'].forEach(function (part) {
                                                                 Object.keys(result[part]).forEach(function (name) {
                                                                     prelude[name] = result[part][name];
                                                                     if (part === 'exports') {
                                                                         globalThis[name] = result[part][name];
                                                                     }
                                                                 });
                                                             });
                                                         }
                                                         """;
    /**
     * Reads the names of the module scope and the global scope, which of the declared globals a script reaches, the own and the prototype
     * chain property names of property paths from the module scope, and the identifiers of the generated tables by id, as one JSON log line.
     * The module scope is an object of the names a module receives over the global object.
     */
    private static final @NotNull String RUNTIME_PROBE = """
                                                         (function (scope, declared, paths, tables) {
                                                             function chainNames(value) {
                                                                 var names = [];
                                                                 for (var object = value; object !== null; object = Object.getPrototypeOf(object)) {
                                                                     names = names.concat(Object.getOwnPropertyNames(object));
                                                                 }
                                                                 return names;
                                                             }
                                                             var result = {globals: Object.getOwnPropertyNames(scope).concat(Object.getOwnPropertyNames(Object.getPrototypeOf(scope))),
                                                                           defined: declared.filter(function (name) { return name in scope; }), own: {}, chain: {}, tables: {}};
                                                             paths.forEach(function (path) {
                                                                 var value = scope;
                                                                 path.forEach(function (name) {
                                                                     value = value === null || value === undefined ? undefined : value[name];
                                                                 });
                                                                 if (value !== null && (typeof value === 'object' || typeof value === 'function')) {
                                                                     result.own[path.join('.')] = Object.getOwnPropertyNames(value);
                                                                     result.chain[path.join('.')] = chainNames(value);
                                                                 }
                                                             });
                                                             tables.forEach(function (name) {
                                                                 var table = scope[name];
                                                                 var entries = [];
                                                                 for (var id = 0; id < table.getCount(); id++) {
                                                                     entries.push([table.get(id).getName()]);
                                                                 }
                                                                 Object.getOwnPropertyNames(table).forEach(function (key) {
                                                                     var constant = table[key];
                                                                     if (constant !== null && typeof constant === 'object') {
                                                                         entries[constant.getId()].push(key);
                                                                     }
                                                                 });
                                                                 result.tables[name] = entries;
                                                             });
                                                             log.info(JSON.stringify(result));
                                                         })(Object.assign(Object.create(globalThis), {module: module, exports: exports, require: require, log: log,
                                                                                                      defineHooks: defineHooks}), DECLARED, PATHS, TABLES);
                                                         """;

    private static @Nullable ScriptRuntime scriptRuntime;

    /**
     * Creates a script machine with the standard objects alone, on a script runtime that the test class opens once.
     */
    private static synchronized @NotNull ScriptMachine createMachine() throws IOException {
        ScriptRuntime runtime = scriptRuntime;

        if (runtime == null) {
            runtime       = ScriptRuntime.open(TestWorkUtils.getScope());
            scriptRuntime = runtime;
        }

        return runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }

    /**
     * Closes the script runtime of the test class.
     */
    @AfterAll
    static synchronized void closeScriptRuntime() {
        if (scriptRuntime != null) {
            scriptRuntime.close();
            scriptRuntime = null;
        }
    }

    /**
     * Finds the plain type name of a property, or of the first parameter of a method.
     *
     * @return the type name, or an empty text when the type is not a plain name
     */
    private static @NotNull String findTypeName(@NotNull ScriptDeclarations.Member member) {
        String type = member.isMethod() ? member.getParameterTypes().stream().findFirst().orElse("") : member.getType();

        return TYPE_NAME.matcher(type).matches() ? type : "";
    }

    /**
     * Finds the interfaces of a global's type: the type names joined by {@code &}, without type arguments.
     *
     * @return the interface names, empty if the global is a function or its type is not made of declared interfaces
     */
    private static @NotNull List<String> findInterfaces(@NotNull ScriptDeclarations declarations, @NotNull ScriptDeclarations.Member global) {
        List<String> names = new ArrayList<>();

        if (global.isMethod()) {
            return names;
        }

        for (String part : global.getType().split("&")) {
            String name = part.contains("<") ? part.substring(0, part.indexOf('<')).trim() : part.trim();

            if (!declarations.isInterface(name)) {
                return List.of();
            }

            names.add(name);
        }

        return names;
    }

    private static @NotNull String readPreludeFile(@NotNull String fileName) throws IOException {
        try (InputStream input = ScriptProjectUtilsTest.class.getResourceAsStream(PRELUDE_FOLDER + fileName)) {
            Assertions.assertNotNull(input, fileName);

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Lists the property paths to read: each declared global with an interface type, and each property of an interface type below it other
     * than the instance interfaces, which {@link #readInstanceNames} reads.
     */
    private static void collectPaths(@NotNull ScriptDeclarations declarations, @NotNull List<String> path, @NotNull List<String> interfaces,
                                     @NotNull Map<List<String>, List<String>> paths) {
        paths.put(path, interfaces);

        if (path.size() >= MAXIMUM_PATH_DEPTH) {
            return;
        }

        for (Map.Entry<String, ScriptDeclarations.Member> member : declarations.collectMembers(interfaces).entrySet()) {
            String type = findTypeName(member.getValue());

            if (!member.getValue().isMethod() && declarations.isInterface(type) && !INSTANCES.containsKey(type)) {
                List<String> childPath = new ArrayList<>(path);

                childPath.add(member.getKey());
                collectPaths(declarations, childPath, List.of(type), paths);
            }
        }
    }

    /**
     * Runs the probe in a map script with the game API of a game without game data and returns its JSON result.
     */
    private static @NotNull Map<?, ?> runRuntimeProbe(@NotNull Set<String> declared, @NotNull Set<List<String>> paths) throws IOException {
        List<String> messages = new ArrayList<>();
        String source = RUNTIME_PROBE.replace("PATHS", toJsonArray(paths.stream().map(ScriptProjectUtilsTest::toJsonPath).toList(), false))
                                     .replace("DECLARED", toJsonArray(List.copyOf(declared), true))
                                     .replace("TABLES", toJsonArray(GENERATED_TABLES, true));
        ScriptPackage scriptPackage = ScriptPackage.create(
                ScriptManifest.parse("{\"name\": \"Probe\", \"main\": \"main.js\", \"api\": \"1\"}".getBytes(StandardCharsets.UTF_8)),
                Map.of("main.js", source.getBytes(StandardCharsets.UTF_8)), Map.of()
        );
        Game game = TestGameUtils.createGame();
        ScriptLogOutput logOutput = (level, moduleName, message) -> messages.add(level == LogLevel.INFO ? message : level + " " + message);

        try (MapScript script = MapScript.create(TestScriptHostUtils.getHost(),
                                                 scriptPackage, game, ScriptResources.EMPTY, SEED, MapScript.STEP_LIMIT, logOutput)) {
            script.start();
        }

        Assertions.assertEquals(1, messages.size(), messages::toString);

        return (Map<?, ?>) JsonReader.parse(messages.getFirst().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Creates the expression of the object a hook receives: a decision object ({@code onBefore*}), a local input object ({@code onLocal*}) or
     * an event object over a record of the hook's kind.
     */
    private static @NotNull String createHookObjectExpression(@NotNull String hookName) {
        if (hookName.startsWith(DECISION_HOOK_PREFIX)) {
            String kind = "DecisionKind." + hookName.substring(DECISION_HOOK_PREFIX.length()) + ".id";

            return "prelude.createDecision(" + kind + ", record(" + kind + "))";
        }

        if (hookName.startsWith(ScriptHook.LOCAL_NAME_PREFIX)) {
            return "prelude.createInputEvent(record(InputKind." + hookName.substring(ScriptHook.LOCAL_NAME_PREFIX.length()) + ".id))";
        }

        return "prelude.createEvent(record(EventKind." + hookName.substring(ScriptHook.NAME_PREFIX.length()) + ".id))";
    }

    private static @NotNull String toJsonArray(@NotNull List<String> values, boolean quoted) {
        List<String> items = new ArrayList<>();

        for (String value : values) {
            items.add(quoted ? '"' + value + '"' : value);
        }

        return '[' + String.join(", ", items) + ']';
    }

    private static @NotNull String toJsonPath(@NotNull List<String> path) {
        return toJsonArray(path, true);
    }

    /**
     * Runs the prelude's area files over the stub {@code core} as the map script does, with their names in the global {@code prelude}, and returns
     * the enumerable inherited names of each expression's object, without {@code toString}.
     */
    private static @NotNull Map<String, Set<String>> readInstanceNames(@NotNull Map<String, String> expressions) throws IOException, ScriptException {
        Map<String, Set<String>> names = new LinkedHashMap<>();

        try (ScriptMachine machine = createMachine()) {
            List<Map<String, Object>> datTables = ScriptDatTables.createPreludeTables();

            machine.defineFunction("readDatTables", 0, call -> datTables);
            machine.run("core.js", "var KINDS = " + toJsonArray(EVENT_KINDS, true) + ";\nvar core = " + STUB_CORE +
                                   ";\nvar prelude = {datTables: readDatTables(), nameCallback: function (callName) { return callName; }};\n" +
                                   PRELUDE_AREAS);

            for (String fileName : PRELUDE_FILES) {
                machine.run(fileName, readPreludeFile(fileName));
            }

            machine.run("values.js", EVENT_VALUES);

            names.put(HOOK_NAMES, new TreeSet<>(List.of(((String) machine.evaluate("hooks", "prelude.hookNames.join(',')")).split(","))));

            for (Map.Entry<String, String> expression : expressions.entrySet()) {
                String code = "(function (object) { var names = []; for (var name in object) { if (name !== 'toString' && " +
                              "!Object.prototype.hasOwnProperty.call(object, name)) { names.push(name); } } return names.join(','); })(" +
                              expression.getValue() + ")";
                String joined = (String) machine.evaluate(expression.getKey(), code);

                names.put(expression.getKey(), new TreeSet<>(joined.isEmpty() ? List.of() : List.of(joined.split(","))));
            }
        }

        return names;
    }

    /**
     * @return the global names of the standard objects of a script machine
     */
    private static @NotNull Set<String> readStandardGlobals() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            return new HashSet<>(List.of(((String) machine.evaluate("globals.js", "Object.getOwnPropertyNames(globalThis).join(',')")).split(",")));
        }
    }

    private static @NotNull Set<String> toNames(@NotNull Object value) {
        Set<String> names = new TreeSet<>();

        for (Object name : (List<?>) value) {
            names.add(name.toString());
        }

        return names;
    }

    /**
     * Writes the declared members of a generated table, one line per identifier in id order.
     */
    private static @NotNull String writeGeneratedMembers(@NotNull String table, @NotNull List<?> entries) {
        StringBuilder text = new StringBuilder(GENERATED_COMMENT).append(table).append('\n');

        for (int id = 0; id < entries.size(); id++) {
            List<?> entry = (List<?>) entries.get(id);

            for (Object identifier : entry.subList(1, entry.size())) {
                String name = TYPE_NAME.matcher(identifier.toString()).matches() ? identifier.toString() : '"' + identifier.toString() + '"';

                text.append("    /** ").append(id).append(' ').append(entry.getFirst()).append(" */ readonly ").append(name).append(": ")
                    .append(table).append(";\n");
            }
        }

        return text.toString();
    }

    private static void compareNames(@NotNull String subject, @NotNull Set<String> declared, @NotNull Set<String> runtime, boolean exact,
                                     boolean indexed, @NotNull List<String> problems) {
        Set<String> missingInRuntime = new TreeSet<>(declared);
        Set<String> undeclared = new TreeSet<>(runtime);

        missingInRuntime.removeAll(runtime);
        undeclared.removeAll(declared);

        if (!missingInRuntime.isEmpty()) {
            problems.add(subject + " declares what the runtime lacks: " + missingInRuntime);
        }

        if (exact && !indexed && !undeclared.isEmpty()) {
            problems.add(subject + " does not declare: " + undeclared);
        }
    }


    @Test
    void write_project_should_write_a_folder_that_checks_and_packs(@TempDir @NotNull Path folder) throws IOException {
        Path project = folder.resolve("Star Map");

        ScriptProjectUtils.writeProject(LocalFolder.of(project));

        ScriptPackage scriptPackage = ScriptPackage.readFolder(LocalFolder.of(project));
        Map<?, ?> jsconfig = (Map<?, ?>) JsonReader.parse(Files.readAllBytes(project.resolve(ScriptProjectUtils.JSCONFIG_FILE_NAME)));
        Map<?, ?> options = (Map<?, ?>) jsconfig.get("compilerOptions");

        Assertions.assertEquals("Star Map", scriptPackage.getManifest().getName());
        Assertions.assertEquals(ScriptProjectUtils.MAIN_FILE_NAME, scriptPackage.getManifest().getMain());
        Assertions.assertEquals(ScriptProjectUtils.API_VERSION, scriptPackage.getManifest().getApi());
        Assertions.assertEquals(Set.of(ScriptProjectUtils.MAIN_FILE_NAME), scriptPackage.getScripts().keySet());
        Assertions.assertTrue(scriptPackage.getResources().isEmpty());
        Assertions.assertTrue(Files.isDirectory(project.resolve(ScriptPackage.RESOURCE_FOLDER)));

        for (String fileName : ScriptProjectUtils.DECLARATION_FILE_NAMES) {
            Assertions.assertArrayEquals(ScriptProjectUtils.readDeclarations(fileName), Files.readAllBytes(project.resolve(fileName)));
        }

        Assertions.assertEquals(true, options.get("noLib"));
        Assertions.assertEquals(true, options.get("checkJs"));
        Assertions.assertEquals(List.of(ScriptProjectUtils.CORE_DECLARATIONS_FILE_NAME, ScriptProjectUtils.DECLARATIONS_FILE_NAME, "**/*.js"),
                                jsconfig.get("include"));
        Assertions.assertEquals(List.of(),
                                ScriptCheckUtils.check(TestScriptHostUtils.getHost(), LocalFolder.of(project)).stream()
                                                .map(ScriptFinding::toString).toList());

        try (Stream<Path> files = Files.list(project)) {
            Assertions.assertEquals(Set.of(ScriptManifest.FILE_NAME, ScriptProjectUtils.MAIN_FILE_NAME, ScriptProjectUtils.JSCONFIG_FILE_NAME,
                                           ScriptProjectUtils.CORE_DECLARATIONS_FILE_NAME, ScriptProjectUtils.DECLARATIONS_FILE_NAME,
                                           ScriptPackage.RESOURCE_FOLDER),
                                    new HashSet<>(files.map(file -> file.getFileName().toString()).toList()));
        }
    }

    @Test
    void write_project_should_write_into_a_folder_that_holds_only_hidden_entries(@TempDir @NotNull Path folder) throws IOException {
        Path project = folder.resolve("project");

        Files.createDirectories(project.resolve(".git"));
        Files.writeString(project.resolve(".DS_Store"), "-");

        ScriptProjectUtils.writeProject(LocalFolder.of(project));

        Assertions.assertEquals(ScriptProjectUtils.MAIN_FILE_NAME, ScriptPackage.readFolder(LocalFolder.of(project)).getManifest().getMain());
    }

    @Test
    void write_type_script_project_should_write_a_project_whose_output_packs_with_source_lines(@TempDir @NotNull Path folder) throws IOException {
        Path project = folder.resolve("Star Map");
        Path scriptFolder = project.resolve(ScriptProjectUtils.SCRIPT_FOLDER);

        ScriptProjectUtils.writeTypeScriptProject(LocalFolder.of(project));

        Map<?, ?> tsconfig = (Map<?, ?>) JsonReader.parse(Files.readAllBytes(project.resolve(ScriptProjectUtils.TSCONFIG_FILE_NAME)));
        Map<?, ?> options = (Map<?, ?>) tsconfig.get("compilerOptions");
        String mainSource = Files.readString(project.resolve(ScriptProjectUtils.SOURCE_FOLDER).resolve(ScriptProjectUtils.MAIN_SOURCE_FILE_NAME));

        Assertions.assertEquals("ES5", options.get("target"));
        Assertions.assertEquals("commonjs", options.get("module"));
        Assertions.assertEquals("force", options.get("moduleDetection"));
        Assertions.assertEquals(true, options.get("noLib"));
        Assertions.assertEquals(true, options.get("sourceMap"));
        Assertions.assertEquals(ScriptProjectUtils.SOURCE_FOLDER, options.get("rootDir"));
        Assertions.assertEquals(ScriptProjectUtils.SCRIPT_FOLDER, options.get("outDir"));
        Assertions.assertEquals(List.of(ScriptProjectUtils.SOURCE_FOLDER + "/**/*.ts"), tsconfig.get("include"));
        Assertions.assertEquals(Set.copyOf(ScriptProjectUtils.DECLARATION_FILE_NAMES), Set.copyOf((List<?>) tsconfig.get("files")));
        Assertions.assertTrue(mainSource.contains("defineHooks({"), mainSource);

        for (String fileName : ScriptProjectUtils.DECLARATION_FILE_NAMES) {
            Assertions.assertArrayEquals(ScriptProjectUtils.readDeclarations(fileName), Files.readAllBytes(project.resolve(fileName)));
        }

        try (Stream<Path> files = Files.list(scriptFolder)) {
            Assertions.assertEquals(Set.of(ScriptManifest.FILE_NAME, ScriptPackage.RESOURCE_FOLDER),
                                    new HashSet<>(files.map(file -> file.getFileName().toString()).toList()));
        }

        // The output of tsc for the main source: the script and its source map, whose source is relative to the map file.
        Files.writeString(scriptFolder.resolve(ScriptProjectUtils.MAIN_FILE_NAME), "defineHooks({});\n//# sourceMappingURL=main.js.map");
        Files.writeString(scriptFolder.resolve("main.js.map"), "{\"version\":3,\"file\":\"main.js\",\"sourceRoot\":\"\"," +
                                                               "\"sources\":[\"../src/main.ts\"],\"names\":[],\"mappings\":\"AAAA\"}");

        ScriptPackage scriptPackage = ScriptPackage.readFolder(LocalFolder.of(scriptFolder));
        ScriptSourceMap sourceMap = ScriptSourceMap.readCompiled(scriptPackage.getScripts());

        Assertions.assertEquals("Star Map", scriptPackage.getManifest().getName());
        Assertions.assertEquals(ScriptProjectUtils.MAIN_FILE_NAME, scriptPackage.getManifest().getMain());
        Assertions.assertEquals(Set.of(ScriptProjectUtils.MAIN_FILE_NAME), scriptPackage.getScripts().keySet());
        Assertions.assertEquals(ScriptProjectUtils.SOURCE_FOLDER + "/" + ScriptProjectUtils.MAIN_SOURCE_FILE_NAME + ":1",
                                sourceMap.findOriginalLocation(ScriptProjectUtils.MAIN_FILE_NAME, 1));
    }

    @Test
    void check_note_names_the_type_script_module_setting_of_a_new_project(@TempDir @NotNull Path folder) throws IOException {
        Path project = folder.resolve("project");
        Path scriptFolder = folder.resolve("script");

        ScriptProjectUtils.writeTypeScriptProject(LocalFolder.of(project));
        ScriptMapScenario.writeFolder(scriptFolder, Map.of(ScriptManifest.FILE_NAME, "{\"name\": \"A\", \"main\": \"main.js\", \"api\": \"1\"}",
                                                           "main.js", "class Unit {}\n", "lib.js", "export const value = 1;\n"));

        Map<?, ?> options = (Map<?, ?>) ((Map<?, ?>) JsonReader.parse(Files.readAllBytes(project.resolve(ScriptProjectUtils.TSCONFIG_FILE_NAME))))
                .get("compilerOptions");
        List<String> messages = ScriptCheckUtils.check(TestScriptHostUtils.getHost(), LocalFolder.of(scriptFolder)).stream()
                                                .map(ScriptFinding::getMessage).toList();

        Assertions.assertEquals(1, messages.size(), messages::toString);
        Assertions.assertTrue(messages.getFirst().contains("compile TypeScript with module " + options.get("module")), messages::toString);
    }

    @Test
    void declarations_name_every_global_and_member_of_the_runtime() throws IOException, ScriptException {
        ScriptDeclarations declarations = ScriptDeclarations.read();
        Map<List<String>, List<String>> paths = new LinkedHashMap<>();

        for (Map.Entry<String, ScriptDeclarations.Member> global : declarations.getGlobals().entrySet()) {
            List<String> interfaces = findInterfaces(declarations, global.getValue());

            if (!interfaces.isEmpty()) {
                collectPaths(declarations, List.of(global.getKey()), interfaces, paths);
            }
        }

        Map<?, ?> probe = runRuntimeProbe(declarations.getGlobals().keySet(), paths.keySet());
        Set<String> apiGlobals = toNames(probe.get("globals"));
        List<String> problems = new ArrayList<>();

        apiGlobals.removeAll(readStandardGlobals());
        apiGlobals.addAll(REPLACED_GLOBALS);
        apiGlobals.removeAll(UNDECLARED_GLOBALS);
        compareNames("The globals", declarations.getGlobals().keySet(), toNames(probe.get("defined")), false, false, problems);

        if (!declarations.getGlobals().keySet().containsAll(apiGlobals)) {
            Set<String> undeclared = new TreeSet<>(apiGlobals);

            undeclared.removeAll(declarations.getGlobals().keySet());
            problems.add("The globals do not declare: " + undeclared);
        }

        for (Map.Entry<List<String>, List<String>> path : paths.entrySet()) {
            String key = String.join(".", path.getKey());
            boolean exact = apiGlobals.contains(path.getKey().getFirst());
            Object names = ((Map<?, ?>) probe.get(exact ? "own" : "chain")).get(key);

            if (names == null) {
                problems.add(key + " is no object in the runtime");
                continue;
            }

            List<String> problemsBefore = new ArrayList<>(problems);
            Set<String> declared = new TreeSet<>(declarations.collectMembers(path.getValue()).keySet());

            declared.removeAll(INSTANCE_MEMBERS.getOrDefault(key, Set.of()));
            compareNames(key + " (" + path.getValue() + ")", declared, toNames(names), exact, declarations.isIndexed(path.getValue()), problems);

            if (!problems.equals(problemsBefore) && GENERATED_TABLES.contains(key)) {
                problems.add(writeGeneratedMembers(key, (List<?>) ((Map<?, ?>) probe.get("tables")).get(key)));
            }
        }

        Assertions.assertEquals(List.of(), problems, () -> String.join("\n", problems));
    }

    @Test
    void declarations_name_every_hook_and_the_members_of_its_object() throws IOException, ScriptException {
        ScriptDeclarations declarations = ScriptDeclarations.read();
        Map<String, ScriptDeclarations.Member> hooks = declarations.collectMembers(List.of("Hooks"));
        Set<String> hookNames = new TreeSet<>();
        Map<String, String> expressions = new LinkedHashMap<>();
        Map<String, String> interfaces = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();

        for (ScriptHook hook : ScriptHook.values()) {
            String name = hook.getFunctionName();

            hookNames.add(name);

            ScriptDeclarations.Member member = hooks.get(name);
            String type = member == null ? "" : findTypeName(member);

            if (declarations.isInterface(type) && hook != ScriptHook.RENDER) {
                expressions.put(name, createHookObjectExpression(name));
                interfaces.put(name, type);
            }
        }

        for (Map.Entry<String, String> instance : INSTANCES.entrySet()) {
            expressions.put(instance.getKey(), instance.getValue());
            interfaces.put(instance.getKey(), instance.getKey());
        }

        compareNames("Hooks", hooks.keySet(), hookNames, true, false, problems);

        Map<String, Set<String>> instanceNames = readInstanceNames(expressions);

        compareNames("The prelude's hooks", instanceNames.remove(HOOK_NAMES), hookNames, true, false, problems);

        for (Map.Entry<String, Set<String>> names : instanceNames.entrySet()) {
            String declared = interfaces.get(names.getKey());

            compareNames(names.getKey() + " (" + declared + ")", declarations.collectMembers(List.of(declared)).keySet(), names.getValue(), true,
                         false, problems);
        }

        Assertions.assertEquals(List.of(), problems, () -> String.join("\n", problems));
    }

    @Test
    void write_project_should_fail_when_the_folder_has_no_name_holds_files_or_is_a_file(@TempDir @NotNull Path folder) throws IOException {
        Path file = Files.writeString(folder.resolve("file"), "content");
        Path filled = Files.createDirectory(folder.resolve("filled"));

        Files.createFile(filled.resolve("notes.txt"));

        for (Path refused : List.of(folder.toAbsolutePath().getRoot(), file, filled)) {
            Assertions.assertThrows(IOException.class, () -> ScriptProjectUtils.writeProject(LocalFolder.of(refused)), refused::toString);
            Assertions.assertThrows(IOException.class, () -> ScriptProjectUtils.writeTypeScriptProject(LocalFolder.of(refused)), refused::toString);
        }

        Assertions.assertEquals("content", Files.readString(file));

        try (Stream<Path> entries = Files.list(filled)) {
            Assertions.assertEquals(List.of(filled.resolve("notes.txt")), entries.toList());
        }
    }
}
