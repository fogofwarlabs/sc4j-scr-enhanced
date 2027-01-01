package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests {@link ScriptGameInspector} with a DevTools client against a script on a game without game data whose console runs local code.
 */
final class ScriptGameInspectorTest {
    private static final @NotNull String MAIN_SCRIPT = """
                                                       var counter = 3;
                                                       var state = {name: 'base', items: [1, 2, 3]};
                                                       var util = require('./util');
                                                       function helper() {
                                                           return counter * 2;
                                                       }
                                                       function onFrame(frame) {
                                                           if (frame === 2) {
                                                               log.warn('frame', frame);
                                                           }
                                                           if (frame === 3) {
                                                               state.missing.call();
                                                           }
                                                       }
                                                       """;

    private static final @NotNull String UTIL_NAME = "util.js";
    private static final @NotNull String UTIL_SCRIPT = """
                                                       var secret = 42;
                                                       exports.twice = function (value) {
                                                           return value * 2;
                                                       };
                                                       """;

    private static final long SMALL_STEP_LIMIT = 200_000L;

    /**
     * The longest wait for the game thread of a held frame to end, in milliseconds.
     */
    private static final long FRAME_END_MILLISECONDS = 10_000;

    /**
     * A function that lists the property names of an object and its prototypes in groups, as the completion function of DevTools does.
     */
    private static final @NotNull String GET_COMPLETIONS = """
                                                           function getCompletions(type) {
                                                               const result = [];
                                                               for (let object = this; object !== null && object !== undefined; object = Object.getPrototypeOf(object)) {
                                                                   result.push({items: Object.getOwnPropertyNames(object)});
                                                               }
                                                               return result;
                                                           }
                                                           """;

    private static @NotNull InspectedMapScriptScenario start() throws IOException {
        return InspectedMapScriptScenario.start(MAIN_SCRIPT, UTIL_NAME, UTIL_SCRIPT);
    }

    /**
     * Creates a game without game data, with a trigger context of a single-player or a multiplayer game, or without one.
     */
    private static @NotNull Game createGame(@NotNull String type) {
        Game game = TestGameUtils.createGame();

        if (type.equals("unknown")) {
            return game;
        }

        ScrTriggerContext triggers = new ScrTriggerContext();
        int[] controls = new int[ScrTriggerContext.CONTROL_COUNT];

        controls[ScrTriggerContext.CONTROL_MULTIPLAYER_SESSION] = type.equals("single") ? 0 : 1;

        triggers.initializeEvaluation(PlayerProgressTestUtils.createUnitAccounting(),
                                      new PlayerRelations(new int[PlayerTable.PLAYER_SLOTS], false, false, false), controls);
        game.setTriggerContext(triggers);
        game.setReplayPlayback(type.equals("replay"));

        return game;
    }

    private static @NotNull List<String> readPropertyNames(@NotNull Map<String, Object> properties, @NotNull String key) {
        List<String> names = new ArrayList<>();

        for (Object property : DevToolsClientScenario.asList(properties.get(key))) {
            names.add((String) DevToolsClientScenario.asObject(property).get("name"));
        }

        return names;
    }

    private static @NotNull String readExceptionDescription(@NotNull Map<String, Object> result) {
        Map<String, Object> details = DevToolsClientScenario.asObject(result.get("exceptionDetails"));

        return (String) DevToolsClientScenario.asObject(details.get("exception")).get("description");
    }


    @Test
    void runtime_enable_announces_the_local_context_of_a_game_without_single_player() throws Exception {
        try (InspectedMapScriptScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.call("Runtime.enable", Map.of());

            Map<String, Object> context = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.executionContextCreated").get("context"));

            Assertions.assertEquals("Local code", context.get("name"));
            Assertions.assertEquals(Boolean.TRUE, DevToolsClientScenario.asObject(context.get("auxData")).get("isDefault"));
            Assertions.assertFalse(ScriptGameInspector.isSharedGame(scenario.getGame()), "a game without triggers is no single-player game");
        }
    }

    @Test
    void completion_lists_the_names_of_the_console_the_main_script_and_the_globals() throws Exception {
        try (InspectedMapScriptScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> scope = client.call("Runtime.evaluate", Map.of("expression", "this", "objectGroup", "completion",
                                                                               "throwOnSideEffect", true));
            String scopeId = (String) DevToolsClientScenario.asObject(scope.get("result")).get("objectId");
            Map<String, Object> result = client.call("Runtime.callFunctionOn", Map.of(
                    "functionDeclaration", GET_COMPLETIONS,
                    "objectId", scopeId,
                    "arguments", List.of(Map.of("value", "object")),
                    "returnByValue", true
            ));
            List<String> names = new ArrayList<>();

            for (Object group : DevToolsClientScenario.asList(DevToolsClientScenario.asObject(result.get("result")).get("value"))) {
                for (Object item : DevToolsClientScenario.asList(DevToolsClientScenario.asObject(group).get("items"))) {
                    names.add((String) item);
                }
            }

            Assertions.assertTrue(names.containsAll(List.of("$_", "modules", "counter", "helper", "require", "log", "game", "UnitType", "Math")),
                                  names::toString);
        }
    }

    @Test
    void global_completion_lists_the_names_of_the_console_the_main_script_and_the_globals() throws Exception {
        try (InspectedMapScriptScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> global = client.call("Runtime.evaluate", Map.of("expression", "globalThis", "objectGroup", "completion",
                                                                                "includeCommandLineAPI", true, "silent", true,
                                                                                "throwOnSideEffect", true, "timeout", 500, "replMode", true));
            String globalId = (String) DevToolsClientScenario.asObject(global.get("result")).get("objectId");

            Assertions.assertNotNull(globalId, global::toString);

            Map<String, Object> properties = client.call("Runtime.getProperties", Map.of("objectId", globalId, "ownProperties", false,
                                                                                         "accessorPropertiesOnly", false, "generatePreview", false,
                                                                                         "nonIndexedPropertiesOnly", true));

            Assertions.assertTrue(readPropertyNames(properties, "result").containsAll(List.of("$_", "modules", "counter", "helper", "require", "log",
                                                                                              "game", "UnitType", "Math")),
                                  properties::toString);
        }
    }

    @Test
    void script_log_messages_and_errors_become_console_and_exception_events() throws Exception {
        try (InspectedMapScriptScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.call("Runtime.enable", Map.of());
            scenario.getScript().runFrame(2);
            scenario.getScript().runFrame(3);

            Map<String, Object> message = client.awaitEvent("Runtime.consoleAPICalled");
            Map<String, Object> argument = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(message.get("args")).getFirst());

            Assertions.assertEquals("warning", message.get("type"));
            Assertions.assertEquals("main.js: frame 2", argument.get("value"));

            Map<String, Object> details = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.exceptionThrown").get("exceptionDetails"));
            String description = (String) DevToolsClientScenario.asObject(details.get("exception")).get("description");

            Assertions.assertEquals(InspectedMapScriptScenario.MAIN_NAME, details.get("url"));
            Assertions.assertEquals(11L, details.get("lineNumber"));
            Assertions.assertTrue(description.startsWith("TypeError: "), description);
        }
    }

    @Test
    void the_last_result_and_the_modules_reach_the_script_state() throws Exception {
        try (InspectedMapScriptScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.evaluateValue("counter + 4");

            Assertions.assertEquals(70L, client.evaluateValue("$_ * 10").get("value"));
            Assertions.assertEquals(42L, client.evaluateValue("modules['util.js'].secret").get("value"));
            Assertions.assertEquals(3L, client.evaluateValue("modules['main.js'].counter").get("value"));

            Map<String, Object> keys = client.call("Runtime.evaluate", Map.of("expression", "Object.keys(modules).sort()", "returnByValue", true));

            Assertions.assertEquals(List.of("main.js", "util.js"), DevToolsClientScenario.asObject(keys.get("result")).get("value"));
        }
    }

    @Test
    void local_code_keeps_the_script_and_the_game_unchanged() throws Exception {
        try (InspectedMapScriptScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Assertions.assertEquals("TypeError: Local code cannot change the variable counter of the script.",
                                    readExceptionDescription(client.evaluate("counter = 5")).lines().findFirst().orElseThrow());
            Assertions.assertEquals(3L, client.evaluateValue("counter").get("value"));
            Assertions.assertTrue(readExceptionDescription(client.evaluate("random.next()")).startsWith("TypeError: "));
            Assertions.assertTrue(readExceptionDescription(client.evaluate("game.every(10, function () {})")).startsWith("TypeError: "));
            Assertions.assertTrue(readExceptionDescription(client.evaluate("require('./other')")).startsWith("TypeError: "));
            Assertions.assertEquals(8L, client.evaluateValue("var mine = 4; mine * 2").get("value"));
            Assertions.assertEquals(8L, client.evaluateValue("util.twice(mine)").get("value"));
        }
    }

    @Test
    void console_code_over_the_step_limit_ends_without_stopping_the_script() throws Exception {
        try (InspectedMapScriptScenario scenario = InspectedMapScriptScenario.start(SMALL_STEP_LIMIT, MAIN_SCRIPT, UTIL_NAME, UTIL_SCRIPT);
             DevToolsClientScenario client = scenario.connect()) {
            Assertions.assertTrue(readExceptionDescription(client.evaluate("while (true) {}")).contains("step limit"));
            Assertions.assertFalse(scenario.getScript().isStopped());
            Assertions.assertEquals(3L, client.evaluateValue("counter").get("value"));
        }
    }

    @Test
    void debugger_enable_lists_the_scripts_and_their_sources() throws Exception {
        try (InspectedMapScriptScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.call("Debugger.enable", Map.of());

            Map<String, Object> main = client.awaitEvent("Debugger.scriptParsed");
            Map<String, Object> util = client.awaitEvent("Debugger.scriptParsed");

            Assertions.assertEquals(InspectedMapScriptScenario.MAIN_NAME, main.get("url"));
            Assertions.assertEquals(UTIL_NAME, util.get("url"));
            Assertions.assertEquals(4, ((Number) util.get("endLine")).intValue());
            Assertions.assertEquals(UTIL_SCRIPT,
                                    client.call("Debugger.getScriptSource", Map.of("scriptId", util.get("scriptId"))).get("scriptSource"));
            Assertions.assertNotNull(client.send("Debugger.getScriptSource", Map.of("scriptId", "missing")).get("error"));
            Assertions.assertNotNull(client.send("Debugger.setBreakpoint", Map.of("location", Map.of("scriptId", "1", "lineNumber", 1)))
                                           .get("error"));
            Assertions.assertEquals(Map.of("locations", List.of()), client.call("Debugger.getPossibleBreakpoints", Map.of()));
        }
    }

    @Test
    void a_breakpoint_holds_the_frame_which_evaluates_in_its_scope_and_steps() throws Exception {
        String main = """
                      var total = 0;
                      function add(value) {
                          var doubled = value * 2;
                          total += doubled;
                          return total;
                      }
                      function onFrame(frame) {
                          add(frame);
                      }
                      """;

        try (InspectedMapScriptScenario scenario = InspectedMapScriptScenario.start(main);
             DevToolsClientScenario client = DevToolsClientScenario.connect(scenario.getPort(), () -> {
             })) {
            client.call("Debugger.enable", Map.of());

            Map<String, Object> breakpoint = client.call("Debugger.setBreakpointByUrl", Map.of("url", InspectedMapScriptScenario.MAIN_NAME,
                                                                                               "lineNumber", 3));
            Thread gameThread = Thread.ofPlatform().start(() -> scenario.getScript().runFrame(1));

            Map<String, Object> paused = client.awaitEvent("Debugger.paused");
            Map<String, Object> top = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(paused.get("callFrames")).getFirst());
            Map<String, Object> scope = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(top.get("scopeChain")).getFirst());

            Assertions.assertEquals(List.of(breakpoint.get("breakpointId")), paused.get("hitBreakpoints"));
            Assertions.assertEquals("add", top.get("functionName"));
            Assertions.assertEquals(3, ((Number) DevToolsClientScenario.asObject(top.get("location")).get("lineNumber")).intValue());
            Assertions.assertEquals("local", scope.get("type"));

            Map<String, Object> evaluated = client.call("Debugger.evaluateOnCallFrame",
                                                        Map.of("callFrameId", top.get("callFrameId"), "expression", "doubled"));

            Assertions.assertEquals(2, ((Number) DevToolsClientScenario.asObject(evaluated.get("result")).get("value")).intValue());

            client.call("Debugger.stepOver", Map.of());
            client.awaitEvent("Debugger.resumed");

            Map<String, Object> stepped = client.awaitEvent("Debugger.paused");
            Map<String, Object> next = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(stepped.get("callFrames")).getFirst());

            Assertions.assertEquals(4, ((Number) DevToolsClientScenario.asObject(next.get("location")).get("lineNumber")).intValue());

            client.call("Debugger.removeBreakpoint", Map.of("breakpointId", breakpoint.get("breakpointId")));
            client.call("Debugger.resume", Map.of());
            client.awaitEvent("Debugger.resumed");
            gameThread.join(FRAME_END_MILLISECONDS);

            Assertions.assertFalse(gameThread.isAlive(), "the frame ends after the resume");
        }
    }

    @Test
    void a_breakpoint_in_a_prelude_folder_of_the_map_holds_the_frame() throws Exception {
        String name = "prelude/game.js";
        String helper = """
                        exports.add = function (value) {
                            return value + 1;
                        };
                        """;

        try (InspectedMapScriptScenario scenario = InspectedMapScriptScenario.start("""
                                                                                    var helper = require('./prelude/game');
                                                                                    function onFrame(frame) {
                                                                                        helper.add(frame);
                                                                                    }
                                                                                    """, name, helper);
             DevToolsClientScenario client = DevToolsClientScenario.connect(scenario.getPort(), () -> {
             })) {
            Assertions.assertFalse(scenario.getScript().isHostFile(name));

            client.call("Debugger.enable", Map.of());

            Map<String, Object> breakpoint = client.call("Debugger.setBreakpointByUrl", Map.of("url", name, "lineNumber", 1));
            Thread gameThread = Thread.ofPlatform().start(() -> scenario.getScript().runFrame(1));

            Assertions.assertEquals(List.of(breakpoint.get("breakpointId")), client.awaitEvent("Debugger.paused").get("hitBreakpoints"));

            client.call("Debugger.resume", Map.of());
            client.awaitEvent("Debugger.resumed");
            gameThread.join(FRAME_END_MILLISECONDS);

            Assertions.assertFalse(gameThread.isAlive(), "the frame ends after the resume");
        }
    }

    @Test
    void only_replays_and_single_player_games_are_inspectable_and_run_the_debug_build() throws IOException {
        List<Game> games = List.of(createGame("unknown"), createGame("single"), createGame("multiplayer"), createGame("replay"));
        ScriptInspector server = new ScriptInspector("scr-enhanced", TestWorkUtils.getScope());
        ScriptGameInspector inspector = new ScriptGameInspector();

        Assertions.assertEquals(List.of(false, true, false, true), games.stream().map(ScriptGameInspector::isInspectable).toList());
        Assertions.assertEquals(List.of(false, false, false, false), games.stream().map(inspector::isDebuggable).toList());

        inspector.setInspector(server);

        Assertions.assertEquals(List.of(false, false, false, false), games.stream().map(inspector::isDebuggable).toList());

        server.start(0);

        try {
            Assertions.assertEquals(List.of(false, true, false, true), games.stream().map(inspector::isDebuggable).toList());
        } finally {
            server.stop();
        }
    }
}
