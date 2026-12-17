package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.screnhanced.script.*;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptLocalInput;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tests the sandbox, globals, hooks, limits, error handling and save identity of {@link ScriptRuntime} and that protected scripts run as their
 * sources.
 */
final class ScriptRuntimeTest {
    private static final @NotNull String BLOCKED = "blocked";
    private static final int KEY_Q = 0x51;
    /**
     * The frames of the protected package test; the first package fails at frame 2.
     */
    private static final int PROTECTED_RUN_FRAMES = 4;

    /**
     * The step limit of the heavy call tests: a loop of {@link #HEAVY_LOOP_SIZE} iterations takes more than half of it, one of
     * {@link #LIGHT_LOOP_SIZE} less than half.
     */
    private static final long HEAVY_TEST_STEP_LIMIT = 100_000L;
    private static final int HEAVY_LOOP_SIZE = 30_000;
    private static final int LIGHT_LOOP_SIZE = 15_000;
    private static final @NotNull Pattern HEAVY_CALL_WARNING = Pattern.compile("WARN .+ used (\\d+)% of the (?:step|fuel) limit\\.");
    private static final @NotNull String SHARE_MASK = "N";
    private static final int PERCENT = 100;

    /**
     * The step limit of the fuel limit tests, low enough that a loop of long built-in calls uses up the hard fuel limit in few steps.
     */
    private static final long FUEL_TEST_STEP_LIMIT = 20_000L;
    /**
     * The share of the hard fuel limit that the last frame of the fuel test passes.
     */
    private static final double HEAVY_FUEL_SHARE = 0.6;
    /**
     * Each frame of the fuel test searches {@code 1 / HEAVY_FUEL_GROWTH} more often than the frame before.
     */
    private static final int HEAVY_FUEL_GROWTH = 4;

    /**
     * How many times the fuel of a reference workload that runs to the step limit must fit in the hard fuel limit.
     */
    private static final long FUEL_MARGIN = 4;
    /**
     * The step limit exceeds the largest step count of the reference workloads by at most that count divided by this.
     */
    private static final long STEP_HEADROOM = 4;
    /**
     * The reference workloads of the step limit, each the body of {@code onFrame(size)} with the size that one call must run within the step
     * limit: a loop, function calls, objects, JSON strings, and calls of the game API and of the prelude.
     */
    private static final @NotNull List<ReferenceWorkload> REFERENCE_WORKLOADS = List.of(
            new ReferenceWorkload("loop", "var total = 0; for (var index = 0; index < size; index++) { total += index % 7; }", 208_384),
            new ReferenceWorkload("calls", "var total = 0; for (var index = 0; index < size; index++) { total = add(total, index); }", 40_640),
            new ReferenceWorkload("objects", "var items = []; for (var index = 0; index < size; index++) { items.push({x: index, y: index * 2, " +
                                             "name: 'item' + index}); } var count = items.map(function (item) { return item.x + item.y; })" +
                                             ".filter(function (value) { return value % 3 === 0; }).length;", 35_776),
            new ReferenceWorkload("strings", "var total = 0; for (var index = 0; index < size; index++) { total += JSON.stringify({a: index, " +
                                             "b: [index, index + 1]}).length; }", 34_432),
            new ReferenceWorkload("core", "var total = 0; for (var index = 0; index < size; index++) { total += core.player.getCount(); }", 39_680),
            new ReferenceWorkload("prelude", "var total = 0; for (var index = 0; index < size; index++) { total += UnitType.get(index % 100).id; }",
                                  31_864)
    );

    /**
     * Holds a reference workload of the step limit: its name, its {@code onFrame} body and its size.
     */
    private static final class ReferenceWorkload {
        private final @NotNull String name;
        private final @NotNull String body;
        private final int size;

        private ReferenceWorkload(@NotNull String name, @NotNull String body, int size) {
            this.name = name;
            this.body = body;
            this.size = size;
        }

        /**
         * Creates the main script, whose {@code onFrame(size)} runs the workload at the frame number as its size.
         */
        private @NotNull String createScript() {
            return "function add(first, second) { return first + second; }\nfunction onFrame(size) { " + this.body + " }\n";
        }
    }


    /**
     * Replaces the share of each heavy call warning with {@value #SHARE_MASK} after checking that the share is above half of the limit and
     * below the limit.
     */
    private static @NotNull List<@NotNull String> maskHeavyCallShares(@NotNull List<@NotNull String> lines) {
        List<String> masked = new ArrayList<>();

        for (String line : lines) {
            Matcher matcher = HEAVY_CALL_WARNING.matcher(line);

            if (!matcher.matches()) {
                masked.add(line);

                continue;
            }

            int share = Integer.parseInt(matcher.group(1));

            Assertions.assertTrue(share >= PERCENT / 2 && share < PERCENT, line);

            masked.add(line.substring(0, matcher.start(1)) + SHARE_MASK + line.substring(matcher.end(1)));
        }

        return masked;
    }

    /**
     * Creates a script that logs, for each expression, {@value #BLOCKED} and the error name when evaluating it throws, or the value.
     */
    private static @NotNull String createAttemptScript(@NotNull List<@NotNull String> expressions) {
        StringBuilder script = new StringBuilder();

        for (String expression : expressions) {
            script.append("try { log.info('reached ' + String(").append(expression).append(")); } catch (e) { log.info('").append(BLOCKED)
                  .append(" ' + e.name); }\n");
        }

        return script.toString();
    }

    @Test
    void globals_expose_no_java_access_clock_or_code_loading() throws IOException {
        List<String> names = List.of("java", "javax", "Packages", "getClass", "importPackage", "importClass", "JavaAdapter", "JavaImporter",
                                     "JavaException", "load", "loadClass", "print", "readFile", "runCommand", "spawn", "quit",
                                     "Date", "setTimeout", "setInterval", "eval", "Script", "Continuation", "With", "Call", "XML", "XMLList",
                                     "Namespace", "QName", "isXMLName", "__GeneratorFunction");
        StringBuilder script = new StringBuilder("var own = Object.getOwnPropertyNames(globalThis);\n");

        for (String name : names) {
            script.append("log.info('").append(name).append(" ' + typeof ").append(name).append(" + ' ' + own.includes('").append(name)
                  .append("'));\n");
        }

        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start(script.toString())) {
            List<String> expected = new ArrayList<>();

            for (String name : names) {
                expected.add(name + " undefined false");
            }

            Assertions.assertEquals(expected, scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void script_errors_carry_no_java_objects() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          try { null.x; } catch (e) { log.info(e.name, typeof e.javaException); }
                                                                          try { missing(); } catch (e) { log.info(e.name, typeof e.javaException); }
                                                                          try { require(); } catch (e) { log.info(e.name, typeof e.javaException); }
                                                                          log.info(typeof ''.getClass, typeof log.getClass, typeof Math.getClass, typeof random.getClass);
                                                                          """)) {
            Assertions.assertEquals(List.of("TypeError undefined", "ReferenceError undefined", "TypeError undefined",
                                            "undefined undefined undefined undefined"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void code_from_strings_cannot_run() throws IOException {
        List<String> attempts = List.of("Function('return 1')()", "new Function('return 1')()", "(function () {}).constructor('return 1')()",
                                        "(() => 1).constructor('return 1')()", "(function* () {}).constructor('yield 1')().next().value",
                                        "Object.getPrototypeOf(function* () {}).constructor('yield 1')", "[].constructor.constructor('return 1')()",
                                        "log.info.constructor('return 1')()", "require.constructor('return 1')()", "Math.sin.constructor('return 1')()",
                                        "Reflect.construct(Function, ['return 1'])()", "Function.prototype.constructor('return 1')()",
                                        "eval('1')", "globalThis.eval('1')", "new Script('1')", "this.constructor.constructor('return 1')()");

        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start(createAttemptScript(attempts))) {
            for (String message : scenario.getInfoMessages()) {
                Assertions.assertTrue(message.startsWith(BLOCKED), message);
            }

            Assertions.assertEquals(attempts.size(), scenario.getInfoMessages().size());
        }
    }

    @Test
    void functions_keep_their_prototype_without_the_string_constructor() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function add(first, second) { return first + second; }
                                                                          function* count() { yield 1; yield 2; }
                                                                          log.info((function () {}) instanceof Function, (() => 1) instanceof Function, add.call(null, 1, 2), add.apply(null, [3, 4]),
                                                                                   add.bind(null, 5)(6), Array.from(count()).join('+'), typeof Function.prototype.toString);
                                                                          """)) {
            Assertions.assertEquals(List.of("true true 3 7 11 1+2 function"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void the_generator_constructor_stays_disabled_in_later_modules() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 log.info(typeof GeneratorFunction, delete Object.getPrototypeOf(function* () {}).constructor);
                                                 GeneratorFunction = null;
                                                 delete globalThis.Function;
                                                 require('./later.js');
                                                 """,
                "later.js", createAttemptScript(List.of("typeof __GeneratorFunction", "(function* () {}).constructor('yield 1')().next().value",
                                                        "GeneratorFunction('yield 1')"))
        );

        List<String> lines = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 0);

        Assertions.assertEquals(List.of("INFO main.js: undefined true", "INFO later.js: reached undefined", "INFO later.js: blocked TypeError",
                                        "INFO later.js: blocked ReferenceError"), lines);
    }

    @Test
    void promise_jobs_run_within_the_call() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function onStart() {
                                                                              Promise.resolve('job').then(value => log.info(value));
                                                                              log.info('start');
                                                                          }
                                                                          function onFrame(frame) {
                                                                              Promise.resolve(frame).then(value => log.info('job ' + value));
                                                                              log.info('frame ' + frame);
                                                                          }
                                                                          """)) {
            scenario.getRuntime().runFrame(1);

            Assertions.assertEquals(List.of("start", "job", "frame 1", "job 1"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void the_same_package_and_seed_give_the_same_results() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           const values = [];
                                                                                                           function onStart() {
                                                                                                               for (let index = 0; index < 4; index++) {
                                                                                                                   values.push(random.next(), random.nextInt(1000), random.chance(0.5), Math.random());
                                                                                                               }
                                                                                                               log.info(values.join(','));
                                                                                                               log.info(JSON.stringify({b: 1, a: [3, 1, 2].sort(), c: Math.sin(1) / 3, d: (0.1 + 0.2).toFixed(20)}));
                                                                                                               log.info(Object.keys({z: 1, 10: 2, y: 3, 2: 4}).join());
                                                                                                               log.info((1234.5678).toString(16), (1e21).toString(), (123.456).toPrecision(10), 'abc'.localeCompare('abd'),
                                                                                                                        'a1b22'.replace(/[0-9]+/g, 'x'), /^([a-z]+)-([0-9])$/.exec('unit-7')[2]);
                                                                                                           }
                                                                                                           function onFrame(frame) {
                                                                                                               log.info(frame, random.nextInt(6), Math.atan2(frame, 3), Math.pow(1.5, frame));
                                                                                                           }
                                                                                                           """);

        List<String> first = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 10);
        List<String> second = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 10);
        List<String> other = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED + 1, 10);

        Assertions.assertEquals(14, first.size(), first::toString);
        Assertions.assertTrue(first.get(3).endsWith(" -1 axbx 7"), first::toString);
        Assertions.assertEquals(first, second);
        Assertions.assertNotEquals(first.getFirst(), other.getFirst());
    }

    @Test
    void compute_save_identity_should_ignore_the_script_and_differ_with_the_step_limit() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, "var frames = 0;");
        ScriptPackage otherPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, "var other = 1;");

        try (ScriptRuntimeScenario first = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, ScriptRuntime.STEP_LIMIT);
             ScriptRuntimeScenario other = new ScriptRuntimeScenario(otherPackage, ScriptRuntimeScenario.SEED, ScriptRuntime.STEP_LIMIT);
             ScriptRuntimeScenario limited = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, ScriptRuntime.STEP_LIMIT / 2)) {
            byte[] identity = first.getRuntime().computeSaveIdentity();

            Assertions.assertArrayEquals(identity, other.getRuntime().computeSaveIdentity(), "the identity does not depend on the script");
            Assertions.assertFalse(Arrays.equals(identity, limited.getRuntime().computeSaveIdentity()));
        }
    }

    @Test
    void math_random_and_random_next_draw_from_the_same_stream() throws IOException {
        ScriptPackage mathFirst = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, "log.info(Math.random(), random.next());");
        ScriptPackage randomFirst = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, "log.info(random.next(), Math.random());");

        Assertions.assertEquals(ScriptRuntimeScenario.run(mathFirst, ScriptRuntimeScenario.SEED, 0),
                                ScriptRuntimeScenario.run(randomFirst, ScriptRuntimeScenario.SEED, 0));
    }

    @Test
    void random_gives_numbers_in_range_and_refuses_bad_bounds() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          let inRange = true;
                                                                          const seen = new Set();
                                                                          for (let index = 0; index < 1000; index++) {
                                                                              let next = random.next();
                                                                              let die = random.nextInt(6);
                                                                              inRange = inRange && next >= 0 && next < 1 && Number.isInteger(die) && die >= 0 && die < 6;
                                                                              seen.add(die);
                                                                          }
                                                                          log.info(inRange, seen.size, random.chance(0), random.chance(1), random.nextInt(1), random.nextInt(2 ** 53) < 2 ** 53);
                                                                          for (let bound of [0, -1, 1.5, NaN, Infinity, 2 ** 53 + 2, undefined]) {
                                                                              try { random.nextInt(bound); log.info('accepted', bound); } catch (e) { log.info(e.name); }
                                                                          }
                                                                          """)) {
            Assertions.assertEquals(List.of("true 6 false true 0 true", "RangeError", "RangeError", "RangeError", "RangeError", "RangeError",
                                            "RangeError", "RangeError"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void hooks_run_per_module_in_load_order() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 require('./first.js');
                                                 require('./second.js');
                                                 function onStart() { log.info('start'); }
                                                 function onFrame(frame) { log.info('frame', frame); }
                                                 """,
                "first.js", """
                            function onFrame(frame) { log.info('frame', frame); }
                            """,
                "second.js", """
                             function onStart() { log.info('start'); }
                             var onFrame = function (frame) { log.info('frame', frame); };
                             """
        );

        List<String> lines = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 2);

        Assertions.assertEquals(List.of("INFO main.js: start", "INFO second.js: start",
                                        "INFO main.js: frame 0", "INFO first.js: frame 0", "INFO second.js: frame 0",
                                        "INFO main.js: frame 1", "INFO first.js: frame 1", "INFO second.js: frame 1"), lines);
    }

    @Test
    void unknown_hook_names_log_one_warning_each() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function onUnitDance() { log.info('called'); }
                                                                          function onstart() { log.info('called'); }
                                                                          function on() { log.info('called'); }
                                                                          var onCount = 3;
                                                                          function onStart() { log.info('start'); }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);
            scenario.getRuntime().runFrame(1);

            Assertions.assertEquals(List.of("WARN main.js: onUnitDance is not a known hook and is not called.", "INFO main.js: start"),
                                    scenario.getLines());
        }
    }

    @Test
    void event_and_decision_hooks_are_known_hooks() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function onUnitDied(event) {}
                                                                          function onPlayerResult(event) {}
                                                                          function onBeforeDamage(damage) {}
                                                                          function onBeforeTargetAcquired(target) {}
                                                                          """)) {
            Assertions.assertEquals(List.of(), scenario.getLines());
        }
    }

    @Test
    void define_hooks_run_as_top_level_function_hooks_per_module_in_load_order() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 require('./first.js');
                                                 require('./second.js');
                                                 defineHooks({
                                                     onStart() { log.info('start'); }
                                                 });
                                                 defineHooks({
                                                     onFrame: function (frame) { log.info('frame', frame); }
                                                 });
                                                 """,
                "first.js", """
                            function onFrame(frame) { log.info('frame', frame); }
                            """,
                "second.js", """
                             'use strict';
                             var count = 0;
                             var hooks = {
                                 onStart() { log.info('start', this === hooks, typeof onStart); },
                                 onFrame(frame) { count++; log.info('frame', frame, count, this === hooks); }
                             };
                             defineHooks(hooks);
                             hooks.onFrame = function () { log.info('replaced'); };
                             """
        );

        List<String> lines = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 2);

        Assertions.assertEquals(List.of("INFO main.js: start", "INFO second.js: start true undefined",
                                        "INFO main.js: frame 0", "INFO first.js: frame 0", "INFO second.js: frame 0 1 true",
                                        "INFO main.js: frame 1", "INFO first.js: frame 1", "INFO second.js: frame 1 2 true"), lines);
    }

    @Test
    void define_hooks_errors_name_the_line_of_the_script_and_the_budget_stops_the_script() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           defineHooks({
                                                                                                               onStart() {
                                                                                                                   null.x;
                                                                                                               },
                                                                                                               onFrame(frame) {
                                                                                                                   log.info('frame', frame);
                                                                                                                   if (frame === 1) {
                                                                                                                       for (;;) {}
                                                                                                                   }
                                                                                                               }
                                                                                                           });
                                                                                                           """);

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, 100_000)) {
            scenario.getRuntime().start();

            for (int frame = 0; frame < 3; frame++) {
                scenario.getRuntime().runFrame(frame);
            }

            Assertions.assertEquals(List.of("ERROR main.js: onStart failed: TypeError: cannot read property 'x' of null (main.js:3)",
                                            "INFO main.js: frame 0", "INFO main.js: frame 1",
                                            "ERROR main.js: onFrame reached the step limit; the script stopped."),
                                    scenario.getLines());
            Assertions.assertTrue(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void define_hooks_should_throw_for_wrong_hooks_and_outside_the_loading() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 function attempt(hooks) {
                                                     try { defineHooks(hooks); log.info('defined'); } catch (e) { log.info(e.name, e.message); }
                                                 }
                                                 attempt(null);
                                                 attempt(function () {});
                                                 attempt({onFrame() {}, onUnitDie(event) {}});
                                                 attempt({onFrame: 1});
                                                 attempt({onStart() {}});
                                                 attempt({onStart() { log.info('start'); }});
                                                 attempt({onFrame() { attempt({onLocalFrame() {}}); }});
                                                 function onRender(screen) {}
                                                 attempt({onRender(screen) {}});
                                                 for (let name of ['./late.js', './hoisted.js']) {
                                                     try { require(name); } catch (e) { log.info(name, e.name, e.message); }
                                                 }
                                                 """,
                "late.js", """
                           defineHooks({onFrame(frame) {}});
                           var onFrame = function (frame) {};
                           """,
                "hoisted.js", """
                              defineHooks({onFrame(frame) {}});
                              function onFrame(frame) {}
                              """
        );

        List<String> lines = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 1);

        Assertions.assertEquals(List.of("INFO main.js: TypeError defineHooks needs an object of hooks.",
                                        "INFO main.js: TypeError defineHooks needs an object of hooks.",
                                        "INFO main.js: TypeError onUnitDie is not a known hook.",
                                        "INFO main.js: TypeError The hook onFrame is not a function.",
                                        "INFO main.js: defined",
                                        "INFO main.js: Error The hook onStart is defined twice with defineHooks.",
                                        "INFO main.js: defined",
                                        "INFO main.js: Error The hook onRender is both a top-level function and defined with defineHooks.",
                                        "INFO main.js: ./late.js Error The hook onFrame is both a top-level function and defined with defineHooks.",
                                        "INFO main.js: ./hoisted.js Error The hook onFrame is both a top-level function and defined with defineHooks.",
                                        "INFO main.js: Error defineHooks works only while the module loads."), lines);
    }

    @Test
    void an_exceeded_budget_stops_the_script_for_the_rest_of_the_game() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 require('./other.js');
                                                 function onFrame(frame) {
                                                     log.info('main', frame);
                                                     if (frame === 2) {
                                                         try { while (true) {} } catch (e) { log.info('caught'); } finally { log.info('finally'); }
                                                     }
                                                 }
                                                 """,
                "other.js", """
                            function onFrame(frame) { log.info('other', frame); }
                            """
        );

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, 100_000)) {
            scenario.getRuntime().start();

            for (int frame = 0; frame < 5; frame++) {
                scenario.getRuntime().runFrame(frame);
            }

            Assertions.assertEquals(List.of("INFO main.js: main 0", "INFO other.js: other 0", "INFO main.js: main 1", "INFO other.js: other 1",
                                            "INFO main.js: main 2",
                                            "ERROR main.js: onFrame reached the step limit; the script stopped."),
                                    scenario.getLines());
            Assertions.assertTrue(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void the_budget_counts_each_call_on_its_own() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           let total = 0;
                                                                                                           function onFrame(frame) {
                                                                                                               for (let index = 0; index < 1000; index++) { total += index; }
                                                                                                           }
                                                                                                           """);

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, 100_000)) {
            scenario.getRuntime().start();

            for (int frame = 0; frame < 200; frame++) {
                scenario.getRuntime().runFrame(frame);
            }

            Assertions.assertFalse(scenario.getRuntime().isStopped());
            Assertions.assertEquals(List.of(), scenario.getLines());
        }
    }

    @Test
    void the_step_limit_runs_each_reference_workload_at_its_size_in_one_call() throws IOException {
        long largestSteps = 0;

        for (ReferenceWorkload workload : REFERENCE_WORKLOADS) {
            ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, workload.createScript());

            try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, ScriptRuntime.STEP_LIMIT)) {
                ScriptRuntime runtime = scenario.getRuntime();

                runtime.start();
                runtime.runFrame(workload.size);

                long steps = runtime.getLastCallSteps();
                long fuelAtStepLimit = runtime.getLastCallFuel() * ScriptRuntime.STEP_LIMIT / steps;

                List<String> lines = maskHeavyCallShares(scenario.getLines());

                Assertions.assertFalse(runtime.isStopped(), workload.name);
                Assertions.assertTrue(lines.isEmpty() || lines.equals(List.of("WARN main.js: onFrame used N% of the step limit.")), workload.name);
                Assertions.assertTrue(fuelAtStepLimit * FUEL_MARGIN <= ScriptRuntime.STEP_LIMIT * ScriptRuntime.HARD_FUEL_PER_STEP, workload.name);

                largestSteps = Math.max(largestSteps, steps);
            }
        }

        Assertions.assertTrue(ScriptRuntime.STEP_LIMIT <= largestSteps + largestSteps / STEP_HEADROOM, Long.toString(largestSteps));
    }

    @Test
    void the_budget_covers_loading() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           for (;;) {}
                                                                                                           """);

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, 100_000)) {
            scenario.getRuntime().start();

            Assertions.assertTrue(scenario.getRuntime().isStopped());
            Assertions.assertEquals(List.of("ERROR main.js: Loading reached the step limit; the script stopped."),
                                    scenario.getLines());
        }
    }

    @Test
    void heavy_calls_are_warned_of_once_in_the_warning_interval_for_each_function() throws IOException {
        String size = Integer.toString(HEAVY_LOOP_SIZE);
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 require('./other.js');
                                                 var total = 0;
                                                 for (var index = 0; index < size; index++) { total += index; }
                                                 function onFrame(frame) {
                                                     if (frame % 2 === 0) {
                                                         for (var index = 0; index < size; index++) { total += index; }
                                                     }
                                                 }
                                                 """.replace("size", size),
                "other.js", """
                            var total = 0;
                            function onFrame(frame) {
                                if (frame % 2 === 1) {
                                    for (var index = 0; index < size; index++) { total += index; }
                                }
                            }
                            """.replace("size", size)
        );

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, HEAVY_TEST_STEP_LIMIT)) {
            scenario.getRuntime().start();

            for (int frame = 0; frame <= ScriptRuntime.HEAVY_CALL_WARNING_INTERVAL + 1; frame++) {
                scenario.getRuntime().runFrame(frame);
            }

            Assertions.assertEquals(List.of("WARN main.js: Loading used N% of the step limit.", "WARN main.js: onFrame used N% of the step limit.",
                                            "WARN other.js: onFrame used N% of the step limit.", "WARN main.js: onFrame used N% of the step limit.",
                                            "WARN other.js: onFrame used N% of the step limit."), maskHeavyCallShares(scenario.getLines()));
            Assertions.assertFalse(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void calls_below_half_of_the_limits_are_not_warned_of() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           function onFrame(frame) {
                                                                                                               var total = 0;
                                                                                                               for (var index = 0; index < size; index++) { total += index; }
                                                                                                           }
                                                                                                           """.replace("size", Integer.toString(LIGHT_LOOP_SIZE)));

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, HEAVY_TEST_STEP_LIMIT)) {
            scenario.getRuntime().start();

            for (int frame = 0; frame < 3; frame++) {
                scenario.getRuntime().runFrame(frame);
            }

            Assertions.assertEquals(List.of(), scenario.getLines());
        }
    }

    @Test
    void heavy_local_calls_are_warned_of_apart_from_the_shared_calls() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           function work() {
                                                                                                               var total = 0;
                                                                                                               for (var index = 0; index < size; index++) { total += index; }
                                                                                                               return total;
                                                                                                           }
                                                                                                           function onFrame(frame) { work(); }
                                                                                                           function onRender(screen) { work(); }
                                                                                                           """.replace("size", Integer.toString(HEAVY_LOOP_SIZE)));
        List<List<String>> runs = new ArrayList<>();

        for (int renders = 0; renders < 2; renders++) {
            try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, HEAVY_TEST_STEP_LIMIT)) {
                ScriptRuntime runtime = scenario.getRuntime();

                runtime.start();

                for (int frame = 0; frame <= ScriptRuntime.HEAVY_CALL_WARNING_INTERVAL; frame++) {
                    runtime.runFrame(frame);

                    for (int render = 0; render < renders * 2; render++) {
                        runtime.callRender();
                    }
                }

                runs.add(maskHeavyCallShares(scenario.getLines()));
            }
        }

        String frameWarning = "WARN main.js: onFrame used N% of the step limit.";
        String renderWarning = "WARN main.js: onRender used N% of the step limit.";

        Assertions.assertEquals(List.of(frameWarning, frameWarning), runs.get(0));
        Assertions.assertEquals(List.of(frameWarning, renderWarning, frameWarning, renderWarning), runs.get(1));
    }

    @Test
    void heavy_calls_are_warned_of_by_their_share_of_the_fuel_limit() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           const text = 'a'.repeat(1 << 22);
                                                                                                           function onFrame(frame) {
                                                                                                               for (let index = 0; index < frame; index++) text.indexOf('b');
                                                                                                           }
                                                                                                           """);

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, FUEL_TEST_STEP_LIMIT)) {
            ScriptRuntime runtime = scenario.getRuntime();

            long hardFuelLimit = FUEL_TEST_STEP_LIMIT * ScriptRuntime.HARD_FUEL_PER_STEP;
            int searches = 1;

            runtime.start();
            runtime.runFrame(searches);

            while (runtime.getLastCallFuel() <= HEAVY_FUEL_SHARE * hardFuelLimit) {
                searches += Math.max(1, searches / HEAVY_FUEL_GROWTH);

                runtime.runFrame(searches);
            }

            Assertions.assertEquals(List.of("WARN main.js: onFrame used N% of the fuel limit."), maskHeavyCallShares(scenario.getLines()));
            Assertions.assertFalse(runtime.isStopped());
        }
    }

    @Test
    void heavy_timers_are_named_by_their_function_and_warned_of_apart() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           function spawnWave() { var total = 0; for (var index = 0; index < size; index++) { total += index; } }
                                                                                                           function scoreRound() { var total = 0; for (var index = 0; index < size; index++) { total += index; } }
                                                                                                           function onStart() {
                                                                                                               game.after(1, spawnWave);
                                                                                                               game.after(2, scoreRound);
                                                                                                               game.after(3, function () {
                                                                                                                   var total = 0;
                                                                                                                   for (var index = 0; index < size; index++) { total += index; }
                                                                                                               });
                                                                                                           }
                                                                                                           """.replace("size", Integer.toString(HEAVY_LOOP_SIZE)));

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, HEAVY_TEST_STEP_LIMIT)) {
            scenario.getRuntime().start();

            for (int frame = 0; frame < 4; frame++) {
                scenario.getRuntime().runFrame(frame);
            }

            Assertions.assertEquals(List.of("WARN main.js: timer spawnWave used N% of the step limit.",
                                            "WARN main.js: timer scoreRound used N% of the step limit.",
                                            "WARN main.js: Timer (main.js:6) used N% of the step limit."), maskHeavyCallShares(scenario.getLines()));
        }
    }

    @Test
    void an_uncaught_error_ends_only_its_hook_call() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 require('./other.js');
                                                 function onStart() {
                                                     throw new Error('start failed');
                                                 }
                                                 function onFrame(frame) {
                                                     if (frame === 1) {
                                                         null.x;
                                                     }
                                                     log.info('main', frame);
                                                 }
                                                 """,
                "other.js", """
                            function onStart() { log.info('other start'); }
                            function onFrame(frame) { log.info('other', frame); }
                            """
        );

        List<String> lines = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 3);

        Assertions.assertEquals(List.of("ERROR main.js: onStart failed: Error: start failed (main.js:3)", "INFO other.js: other start",
                                        "INFO main.js: main 0", "INFO other.js: other 0",
                                        "ERROR main.js: onFrame failed: TypeError: cannot read property 'x' of null (main.js:7)",
                                        "INFO other.js: other 1", "INFO main.js: main 2", "INFO other.js: other 2"), lines);
    }

    @Test
    void an_error_of_the_api_is_logged_at_the_line_of_the_calling_script() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 const helper = require('./helper.js');
                                                 function onStart() {
                                                     helper.readPlayer();
                                                 }
                                                 function onFrame(frame) {
                                                     local.setScreenPosition(frame);
                                                 }
                                                 """,
                "helper.js", """
                             exports.readPlayer = function () {
                                 return local.getPlayer();
                             };
                             """
        );

        List<String> lines = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 1);

        Assertions.assertEquals(2, lines.size(), lines::toString);
        Assertions.assertTrue(lines.get(0).startsWith("ERROR main.js: onStart failed: TypeError: "), lines::toString);
        Assertions.assertTrue(lines.get(0).endsWith(" (helper.js:2)"), lines::toString);
        Assertions.assertTrue(lines.get(1).startsWith("ERROR main.js: onFrame failed: TypeError: "), lines::toString);
        Assertions.assertTrue(lines.get(1).endsWith(" (main.js:6)"), lines::toString);
        Assertions.assertTrue(lines.stream().noneMatch(line -> line.contains("prelude/")), lines::toString);
    }

    @Test
    void a_syntax_error_ends_the_loading_of_its_script() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function onFrame(frame) {
                                                                              log.info('frame', frame;
                                                                          }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);

            Assertions.assertEquals(1, scenario.getLines().size(), scenario.getLines()::toString);
            Assertions.assertTrue(scenario.getLines().getFirst().startsWith("ERROR main.js: Loading failed: "), scenario.getLines()::toString);
            Assertions.assertTrue(scenario.getLines().getFirst().endsWith("(main.js:2)"), scenario.getLines()::toString);
            Assertions.assertFalse(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void ten_thousand_nested_calls_run_and_deeper_recursion_is_a_script_error() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function down(depth, a, b) {
                                                                              var sum = a + b;
                                                                              let pair = [a, b];
                                                                              return depth === 0 ? 0 : 1 + down(depth - 1, sum, pair.length);
                                                                          }
                                                                          function viaMap(depth) { return depth === 0 ? 0 : [depth].map(value => 1 + viaMap(value - 1))[0]; }
                                                                          log.info(down(10000, 1, 2), viaMap(10000));
                                                                          try { down(10000000, 1, 2); } catch (e) { log.info(e.name, e.message); }
                                                                          function onFrame(frame) { log.info('frame', down(10000, 1, 2)); }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);

            Assertions.assertEquals(List.of("10000 10000", "RangeError Maximum call stack size exceeded", "frame 10000"), scenario.getInfoMessages(),
                                    scenario.getLines()::toString);
            Assertions.assertFalse(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void an_allocation_past_the_memory_limit_stops_the_script_in_shared_code() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function onFrame(frame) {
                                                                              const junk = [];
                                                                              try {
                                                                                  while (frame === 0) junk.push('x'.repeat(65536) + junk.length);
                                                                              } catch (e) {
                                                                                  log.info('caught', e);
                                                                              }
                                                                              log.info('frame', frame);
                                                                          }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);
            scenario.getRuntime().runFrame(1);

            Assertions.assertEquals(List.of("ERROR main.js: onFrame ran out of memory; the script stopped."), scenario.getLines());
            Assertions.assertTrue(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void an_allocation_past_the_memory_limit_in_local_code_ends_the_call_and_the_script_runs_on() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          let renders = 0;
                                                                          function onRender(screen) {
                                                                              const junk = [];
                                                                              renders++;
                                                                              try {
                                                                                  while (renders === 1) junk.push('x'.repeat(65536) + junk.length);
                                                                              } catch (e) {
                                                                                  log.info('caught', e);
                                                                              }
                                                                              log.info('render', renders);
                                                                          }
                                                                          function onFrame(frame) { log.info('frame', frame, renders); }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);
            scenario.getRuntime().callRender();
            scenario.getRuntime().callRender();
            scenario.getRuntime().runFrame(1);

            Assertions.assertEquals(List.of("INFO main.js: frame 0 0", "ERROR main.js: onRender failed: InternalError: out of memory (main.js:6)",
                                            "INFO main.js: render 2", "INFO main.js: frame 1 2"), scenario.getLines());
            Assertions.assertFalse(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void the_hard_fuel_limit_stops_the_script_in_shared_code() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           const text = 'a'.repeat(1 << 22);
                                                                                                           function onFrame(frame) {
                                                                                                               log.info('frame', frame);
                                                                                                               for (let index = 0; index < 1000; index++) text.indexOf('b');
                                                                                                           }
                                                                                                           """);

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, FUEL_TEST_STEP_LIMIT)) {
            scenario.getRuntime().start();
            scenario.getRuntime().runFrame(0);
            scenario.getRuntime().runFrame(1);

            Assertions.assertEquals(List.of("INFO main.js: frame 0", "ERROR main.js: onFrame reached the fuel limit; the script stopped."),
                                    scenario.getLines());
            Assertions.assertTrue(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void a_trap_in_local_code_returns_to_the_state_after_the_last_shared_call_and_the_script_runs_on() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           const text = 'a'.repeat(1 << 22);
                                                                                                           let renders = 0;
                                                                                                           function onRender(screen) {
                                                                                                               renders++;
                                                                                                               if (renders % 2 === 0) {
                                                                                                                   for (let index = 0; index < 1000; index++) text.indexOf('b');
                                                                                                               }
                                                                                                           }
                                                                                                           function onLocalKeyDown(event) {
                                                                                                               event.consume();
                                                                                                               log.info('key', renders);
                                                                                                           }
                                                                                                           let frames = 0;
                                                                                                           function onFrame(frame) { frames++; log.info('frame', frame, frames, renders); }
                                                                                                           """);

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, FUEL_TEST_STEP_LIMIT)) {
            ScriptRuntime runtime = scenario.getRuntime();

            runtime.start();
            runtime.runFrame(0);
            runtime.callRender();
            runtime.callRender();

            Assertions.assertTrue(runtime.callLocalInput(ScriptLocalInput.ofKey(KEY_Q, true, 0, false, 0, 0)));

            runtime.runFrame(1);
            runtime.callRender();
            runtime.callRender();
            runtime.runFrame(2);

            Assertions.assertEquals(List.of("INFO main.js: frame 0 1 0", "ERROR main.js: onRender reached the fuel limit.", "INFO main.js: key 0",
                                            "INFO main.js: frame 1 2 0", "ERROR main.js: onRender reached the fuel limit.",
                                            "INFO main.js: frame 2 3 0"), scenario.getLines());
            Assertions.assertFalse(runtime.isStopped());
        }
    }

    @Test
    void local_code_draws_no_random_numbers() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function onRender(screen) {
                                                                              for (const draw of [() => random.next(), () => random.nextInt(6), () => random.chance(0.5), () => Math.random()]) {
                                                                                  try { log.info('drawn', draw()); } catch (e) { log.info(e.name); }
                                                                              }
                                                                          }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);
            scenario.getRuntime().callRender();

            Assertions.assertEquals(Collections.nCopies(4, "TypeError"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void local_calls_leave_the_steps_of_the_shared_calls_as_they_are() throws IOException {
        String source = """
                        require('./other.js');
                        function onFrame(frame) { log.info('frame', frame, core.events.getFrameEvents().length); }
                        function onRender(screen) { core.events.getFrameEvents(); }
                        """;
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, source, "other.js",
                                                                          "function onFrame(frame) {}\nfunction onRender(screen) {}\n");
        List<Long> steps = new ArrayList<>();

        for (int renders = 0; renders < 2; renders++) {
            try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, ScriptRuntime.STEP_LIMIT)) {
                ScriptRuntime runtime = scenario.getRuntime();

                runtime.start();

                for (int frame = 0; frame < 3; frame++) {
                    for (int render = 0; render < renders * 3; render++) {
                        runtime.callRender();
                    }

                    runtime.runFrame(frame);
                    steps.add(runtime.getLastCallSteps());
                }
            }
        }

        Assertions.assertEquals(steps.subList(0, 3), steps.subList(3, 6));
    }

    @Test
    void deep_recursion_through_built_in_functions_ends_only_its_hook_call() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function down(depth) { return [depth].map(value => down(value + 1))[0]; }
                                                                          function onStart() { down(0); }
                                                                          function onFrame(frame) { log.info('frame', frame); }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);

            Assertions.assertFalse(scenario.getRuntime().isStopped());
            Assertions.assertEquals(List.of("ERROR main.js: onStart failed: RangeError: Maximum call stack size exceeded (main.js:1)", "INFO main.js: frame 0"),
                                    scenario.getLines());
        }
    }

    @Test
    void entry_points_of_the_runtime_throw_when_a_script_calls_them() throws IOException {
        List<String> calls = List.of("__sc4jLoad('main.js')", "__sc4jFrame(1)", "__sc4jLocalFrame(1, 1)", "__sc4jRender(1)", "__sc4jDecide(0, {})",
                                     "__sc4jLocalInput({}, 1)", "__sc4jResetCalls()");

        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start(createAttemptScript(calls))) {
            Assertions.assertEquals(Collections.nCopies(calls.size(), BLOCKED + " TypeError"), scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertFalse(scenario.getRuntime().isStopped());
        }
    }

    @Test
    void a_thrown_value_that_is_no_object_names_its_line() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          function onStart() {
                                                                              throw 'plain';
                                                                          }
                                                                          function onFrame(frame) {
                                                                              fail(frame);
                                                                          }
                                                                          function fail(value) { throw value; }
                                                                          """)) {
            scenario.getRuntime().runFrame(0);

            Assertions.assertEquals(List.of("ERROR main.js: onStart failed: plain (main.js:2)", "ERROR main.js: onFrame failed: 0 (main.js:7)"),
                                    scenario.getLines());
        }
    }

    @Test
    void assignments_to_undeclared_names_stay_in_their_module() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 const other = require('./other.js');
                                                 total = 1;
                                                 [first] = [3];
                                                 log.info(typeof globalThis.total, typeof globalThis.first, total, first, other.read(), this.total);
                                                 try { require('./strict.js'); } catch (e) { log.info(e.name); }
                                                 """,
                "other.js", """
                            total = 2;
                            exports.read = function () { return total; };
                            """,
                "strict.js", """
                             'use strict';
                             score = 1;
                             """
        );

        Assertions.assertEquals(List.of("INFO main.js: undefined undefined 1 3 2 1", "INFO main.js: ReferenceError"),
                                ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 0));
    }

    @Test
    void the_top_level_this_is_the_scope_of_the_module() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          var self = this;
                                                                          const limit = 3;
                                                                          this.onFrame = function (frame) { log.info('frame', frame, this === self, counter, this.limit); };
                                                                          this.counter = 5;
                                                                          this.limit = 4;
                                                                          this.onUnitDance = function () {};
                                                                          log.info(this.module === module, typeof this.require, this.counter, Object.keys(this).join());
                                                                          """)) {
            scenario.getRuntime().runFrame(0);

            Assertions.assertEquals(List.of("INFO main.js: true function 5 self,limit,onFrame,counter,onUnitDance",
                                            "WARN main.js: onUnitDance is not a known hook and is not called.", "INFO main.js: frame 0 true 5 3"),
                                    scenario.getLines());
        }
    }

    @Test
    void names_that_the_runtime_reserves_end_the_loading_of_their_script() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 for (const name of ['./declared.js', './assigned.js']) {
                                                     try { require(name); } catch (e) { log.info(e.name, e.message); }
                                                 }
                                                 """,
                "declared.js", "var __sc4jDefineScope = 1;\n",
                "assigned.js", "function onStart() {}\n__sc4jValue = 2;\n"
        );

        Assertions.assertEquals(List.of("INFO main.js: SyntaxError The name __sc4jDefineScope starts with __sc4j, which the runtime reserves.",
                                        "INFO main.js: SyntaxError The name __sc4jValue starts with __sc4j, which the runtime reserves."),
                                ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 0));
    }

    @Test
    void random_converts_its_arguments_to_numbers() throws IOException {
        try (ScriptRuntimeScenario scenario = ScriptRuntimeScenario.start("""
                                                                          log.info(random.nextInt('6') < 6, random.chance('1'), random.chance('0'), random.nextInt.name, random.chance.length);
                                                                          try { random.nextInt('x'); } catch (e) { log.info(e.name); }
                                                                          """)) {
            Assertions.assertEquals(List.of("true true false nextInt 1", "RangeError"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void failures_of_timers_name_the_module_of_the_timer() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 const other = require('./other.js');
                                                 function onStart() { other.start(); }
                                                 """,
                "other.js", """
                            const helper = require('./helper.js');
                            exports.start = function () {
                                game.after(1, function () { helper.deep(12); });
                                game.after(2, function () { for (;;) {} });
                            };
                            """,
                "helper.js", """
                             exports.deep = function deep(depth) {
                                 if (depth === 0) throw new Error('deep');
                                 deep(depth - 1);
                             };
                             """
        );

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, 100_000)) {
            scenario.getRuntime().start();

            for (int frame = 0; frame < 4; frame++) {
                scenario.getRuntime().runFrame(frame);
            }

            Assertions.assertEquals(List.of("ERROR other.js: Timer failed: Error: deep (helper.js:2)",
                                            "ERROR other.js: Timer reached the step limit; the script stopped."), scenario.getLines());
        }
    }

    @Test
    void start_and_run_frame_should_fail_out_of_order() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, "function onFrame() {}");

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, ScriptRuntime.STEP_LIMIT)) {
            ScriptRuntime runtime = scenario.getRuntime();

            Assertions.assertThrows(IllegalStateException.class, () -> runtime.runFrame(0));

            runtime.start();

            Assertions.assertThrows(IllegalStateException.class, runtime::start);

            runtime.runFrame(0);
            runtime.close();

            Assertions.assertThrows(IllegalStateException.class, () -> runtime.runFrame(1));
            Assertions.assertTrue(runtime.isStopped());
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> ScriptRuntime.create(TestScriptHostUtils.getHost(),
                                                               scriptPackage, ScriptRuntimeScenario.createGame(), ScriptResources.EMPTY,
                                                               ScriptRuntimeScenario.SEED, 0, scenario));
        }
    }

    @Test
    void runtimes_do_not_share_globals() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           log.info(typeof globalThis.shared, Array.prototype.marked);
                                                                                                           globalThis.shared = 1;
                                                                                                           Array.prototype.marked = true;
                                                                                                           Math.sin = null;
                                                                                                           """);
        List<String> lines = new ArrayList<>(ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 0));

        lines.addAll(ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 0));

        Assertions.assertEquals(Collections.nCopies(2, "INFO main.js: undefined undefined"), lines);
    }

    @Test
    void protected_packages_log_the_same_lines_as_their_sources(@TempDir @NotNull Path folder) throws IOException {
        ScriptPackage modules = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 // The main module: a counter of the library at the start, random values every frame, an error at frame 2.
                                                 const util = require('./lib/util.js');
                                                 var history = [];
                                                 
                                                 function onStart() {
                                                     var counter = util.makeCounter(3);
                                                     history.push(counter.next(), counter.next());
                                                     log.info('start', history.join(','));
                                                 }
                                                 
                                                 function onFrame(frame) {
                                                     var values = [];
                                                     for (let index = 0; index < 3; index++) {
                                                         values.push(util.scale(random.nextInt(100), index));
                                                     }
                                                     log.info('frame', frame, values.join(' '));
                                                     if (frame === 2) {
                                                         util.fail(frame);
                                                     }
                                                 }
                                                 """,
                "lib/util.js", """
                               /* The library: a counter with a closure, a scale and a failing function. */
                               function makeCounter(start) {
                                   var count = start;
                                   return {next: function () { count += 1; return count; }};
                               }
                               
                               exports.makeCounter = makeCounter;
                               exports.scale = function (value, factor) {
                                   var scaled = value * factor;
                                   return scaled;
                               };
                               exports.fail = function (frame) {
                                   var missing = null;
                               
                                   return missing.property + frame;
                               };
                               """
        );
        ScriptPackage classes = ScriptRuntimeScenario.createPackage(
                ScriptRuntimeScenario.MAIN_NAME, """
                                                 // Counts in a module and logs the shapes of another one.
                                                 var counter = require('./lib/counter.js');
                                                 var shapes = require('./lib/shapes.js');
                                                 
                                                 defineHooks({
                                                     onStart() {
                                                         var total = shapes.describe([new shapes.Square(2), new shapes.Circle(3)]);
                                                         log.info('start', total, counter.next(5));
                                                     },
                                                 
                                                     onFrame(frame) {
                                                         var values = [];
                                                         for (let index = 0; index <= frame; index++) {
                                                             values.push(() => index * counter.next(1));
                                                         }
                                                         log.info('frame', frame, values.map(value => value()).join(','));
                                                     }
                                                 });
                                                 """,
                "lib/counter.js", """
                                  var count = 0;
                                  exports.next = function (step) {
                                      count += step;
                                      return count;
                                  };
                                  """,
                "lib/shapes.js", """
                                 class Shape {
                                     constructor(name) { this.name = name; }
                                     describe() { return `${this.name}=${this.area().toFixed(2)}`; }
                                 }
                                 class Square extends Shape {
                                     constructor(side) { super('square'); this.side = side; }
                                     area() { return this.side * this.side; }
                                 }
                                 class Circle extends Shape {
                                     #radius;
                                     constructor(radius) { super('circle'); this.#radius = radius; }
                                     area() { return Math.PI * this.#radius ** 2; }
                                 }
                                 function describe(list) {
                                     const {length, ...rest} = list;
                                     return list.map(shape => shape.describe()).join(' ') + ' ' + length + ' ' + Object.keys(rest).length;
                                 }
                                 module.exports = {Shape, Square, Circle, describe};
                                 """
        );
        Path template = folder.resolve("template");

        ScriptProjectUtils.writeProject(template);

        for (ScriptPackage scriptPackage : List.of(modules, classes, ScriptPackage.readFolder(template))) {
            ScriptSourceMap sourceMap = new ScriptSourceMap();
            ScriptPackage protectedPackage = ScriptProtector.protectPackage(scriptPackage, sourceMap);
            List<String> lines = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, PROTECTED_RUN_FRAMES);
            List<String> protectedLines = ScriptRuntimeScenario.run(protectedPackage, ScriptRuntimeScenario.SEED, PROTECTED_RUN_FRAMES);

            Assertions.assertFalse(lines.isEmpty());
            Assertions.assertNotEquals(scriptPackage.getScripts().get(ScriptRuntimeScenario.MAIN_NAME).length,
                                       protectedPackage.getScripts().get(ScriptRuntimeScenario.MAIN_NAME).length);
            Assertions.assertEquals(lines, protectedLines.stream().map(sourceMap::translate).toList());
        }

        List<String> lines = ScriptRuntimeScenario.run(modules, ScriptRuntimeScenario.SEED, PROTECTED_RUN_FRAMES);

        Assertions.assertTrue(lines.stream().anyMatch(line -> line.contains("(lib/util.js:15)")), lines::toString);
    }

    @Test
    void the_debug_build_runs_a_runtime_that_has_not_started_as_the_release_build_does() throws IOException {
        ScriptPackage scriptPackage = ScriptRuntimeScenario.createPackage(ScriptRuntimeScenario.MAIN_NAME, """
                                                                                                           log.info(random.next(), Math.random());
                                                                                                           function onFrame(frame) {
                                                                                                               log.info(frame, random.nextInt(100));
                                                                                                           }
                                                                                                           """);
        List<String> release = ScriptRuntimeScenario.run(scriptPackage, ScriptRuntimeScenario.SEED, 3);

        try (ScriptRuntimeScenario scenario = new ScriptRuntimeScenario(scriptPackage, ScriptRuntimeScenario.SEED, ScriptRuntime.STEP_LIMIT)) {
            ScriptRuntime runtime = scenario.getRuntime();

            Assertions.assertNull(runtime.getConsole());

            runtime.useDebugBuild();

            ScriptConsole console = runtime.getConsole();

            Assertions.assertNotNull(console);

            runtime.useDebugBuild();

            Assertions.assertSame(console, runtime.getConsole());

            runtime.start();

            for (int frame = 0; frame < 3; frame++) {
                runtime.runFrame(frame);
            }

            Assertions.assertEquals(release, scenario.getLines());
            Assertions.assertThrows(IllegalStateException.class, runtime::useDebugBuild);
        }
    }
}
