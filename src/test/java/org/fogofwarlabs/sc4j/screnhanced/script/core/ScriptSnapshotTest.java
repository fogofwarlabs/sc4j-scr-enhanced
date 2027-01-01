package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the state of a map script in a state snapshot and in the state hash, including local calls that run again after a restore.
 */
final class ScriptSnapshotTest {
    private static final int MAP_TILE_WIDTH = 4;
    private static final int MAP_TILE_HEIGHT = 3;
    private static final int MAP_TILESET = 2;

    /**
     * The script: shared code counts the frames and draws a number of the script RNG every frame, and logs both; local code counts its frames,
     * keeps a growing array, logs its count and submits it as a script command.
     */
    private static final @NotNull String SCRIPT = """
                                                  var frames = 0;
                                                  var localFrames = 0;
                                                  var localValues = [];
                                                  function onFrame(frame) {
                                                      frames++;
                                                      log.info('frame ' + frames + ' ' + random.nextInt(1000));
                                                  }
                                                  function onLocalFrame(frame) {
                                                      localFrames++;
                                                      localValues.push({frame: frame, text: 'local ' + localFrames});
                                                      log.info('local ' + localFrames);
                                                      core.command.submit(localFrames);
                                                  }
                                                  """;

    /**
     * Writes and reads the state of a map script as a part of a snapshot.
     */
    private static final class MapScriptPart implements SnapshotContributor {
        private final @NotNull MapScript script;

        private MapScriptPart(@NotNull MapScript script) {
            this.script = script;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.script.writeSnapshot(writer);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.script.readSnapshot(reader);
        }
    }

    private static @NotNull Game createGame() {
        return Game.create(null, new GameMap(MAP_TILE_WIDTH, MAP_TILE_HEIGHT, MAP_TILESET, new int[MAP_TILE_WIDTH * MAP_TILE_HEIGHT]), 0);
    }

    private static byte @NotNull [] capture(@NotNull MapScript script) throws IOException {
        return SystemSnapshotScenario.captureSnapshot(new MapScriptPart(script));
    }

    private static void restore(byte @NotNull [] snapshot, @NotNull MapScript script) throws IOException {
        SystemSnapshotScenario.restoreSnapshot(snapshot, new MapScriptPart(script));
    }

    private static long computeHash(@NotNull MapScript script) {
        StateHash hash = new StateHash();

        script.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }


    @Test
    void a_restored_map_script_runs_on_as_the_captured_one() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), SCRIPT)) {
            MapScript script = scenario.getScript();

            script.start();
            scenario.runFrames(0, 5);

            byte[] snapshot = capture(script);
            long hash = computeHash(script);
            int captured = scenario.getInfoMessages().size();

            scenario.runFrames(5, 5);

            List<String> straight = scenario.getInfoMessages(captured);
            byte[] straightEnd = capture(script);

            Assertions.assertNotEquals(hash, computeHash(script), "the frames draw from the script RNG");

            restore(snapshot, script);

            Assertions.assertEquals(hash, computeHash(script));
            Assertions.assertArrayEquals(snapshot, capture(script), "a restore reads back what was written");

            int restored = scenario.getInfoMessages().size();

            scenario.runFrames(5, 5);

            Assertions.assertEquals(straight, scenario.getInfoMessages(restored));
            Assertions.assertTrue(straight.getLast().startsWith("frame 10 "));
            Assertions.assertArrayEquals(straightEnd, capture(script), "the run again ends in the same state");
            Assertions.assertFalse(script.isStopped());
        }
    }

    @Test
    void a_snapshot_before_the_start_returns_the_map_script_to_its_set_up_machine() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), SCRIPT)) {
            MapScript script = scenario.getScript();
            byte[] snapshot = capture(script);

            script.start();
            scenario.runFrames(0, 3);

            List<String> first = scenario.getInfoMessages();

            restore(snapshot, script);

            Assertions.assertThrows(IllegalStateException.class, () -> script.runFrame(3), "the restored script has not started");

            script.start();
            scenario.runFrames(0, 3);

            Assertions.assertEquals(first, scenario.getInfoMessages(first.size()), "the script starts again from the set-up machine");
        }
    }

    @Test
    void a_map_script_moved_to_the_debug_build_runs_on_as_one_that_started_on_it() throws IOException {
        try (ScriptGameScenario moved = new ScriptGameScenario(createGame(), SCRIPT);
             ScriptGameScenario direct = ScriptGameScenario.createDebuggable(createGame(), SCRIPT)) {
            moved.getScript().useDebugBuild();

            for (ScriptGameScenario scenario : List.of(moved, direct)) {
                scenario.getScript().start();
                scenario.runFrames(0, 5);
            }

            byte[] snapshot = capture(direct.getScript());
            long hash = computeHash(direct.getScript());
            int played = direct.getInfoMessages().size();

            Assertions.assertEquals(direct.getLines(), moved.getLines());
            Assertions.assertEquals(hash, computeHash(moved.getScript()));

            direct.runFrames(5, 5);
            moved.runFrames(5, 2);
            restore(snapshot, moved.getScript());

            Assertions.assertEquals(hash, computeHash(moved.getScript()));

            int restored = moved.getInfoMessages().size();

            moved.runFrames(5, 5);

            Assertions.assertEquals(direct.getInfoMessages(played), moved.getInfoMessages(restored));
            Assertions.assertEquals(computeHash(direct.getScript()), computeHash(moved.getScript()));
        }
    }

    @Test
    void local_code_changes_the_memory_but_not_the_state_hash() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), SCRIPT)) {
            MapScript script = scenario.getScript();

            script.start();
            scenario.runFrames(0, 2);

            long hash = computeHash(script);
            byte[] snapshot = capture(script);

            for (int frame = 1; frame <= 20; frame++) {
                script.callLocalFrame(frame);
            }

            Assertions.assertEquals("local 20", scenario.getInfoMessages().getLast());
            Assertions.assertEquals(hash, computeHash(script), "local code changes no hashed state");
            Assertions.assertFalse(Arrays.equals(snapshot, capture(script)), "local code changes the machine's memory");

            script.runFrame(2);

            Assertions.assertNotEquals(hash, computeHash(script), "shared code draws from the script RNG");
        }
    }

    @Test
    void a_local_frame_runs_again_after_a_restore_with_its_effects_held_back() throws IOException {
        Game game = createGame();
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();

        try (ScriptGameScenario scenario = new ScriptGameScenario(game, SCRIPT)) {
            MapScript script = scenario.getScript();
            List<byte[]> commands = new ArrayList<>();

            script.start();
            script.runFrame(0);

            StateSnapshotBuffer gameSnapshot = new StateSnapshotBuffer();

            gameSnapshot.capture(engineGame, false);

            byte[] snapshot = capture(script);
            int captured = scenario.getInfoMessages().size();

            script.callLocalFrame(1);
            script.submitCommands(data -> commands.add(data.clone()));

            Assertions.assertEquals(List.of("local 1"), scenario.getInfoMessages(captured));
            Assertions.assertEquals(1, commands.size());
            Assertions.assertEquals(1, engineGame.getLocalActions().getActionCount(), "the journal keeps the local frame");

            gameSnapshot.restore(engineGame, false);
            restore(snapshot, script);

            Assertions.assertEquals(1, engineGame.getLocalActions().getPendingCount(), "the restore leaves the local frame pending");

            script.callLocalFrame(2);
            script.submitCommands(data -> commands.add(data.clone()));

            Assertions.assertEquals(List.of("local 1", "local 2"), scenario.getInfoMessages(captured),
                                    "the local frame runs again without its log; the next local frame counts on");
            Assertions.assertEquals(2, commands.size(), "the local frame that runs again submits no command");
            Assertions.assertEquals(0, engineGame.getLocalActions().getPendingCount());

            byte[] secondRun = capture(script);

            gameSnapshot.restore(engineGame, false);
            restore(snapshot, script);
            engineGame.getLocalActions().run(() -> {
            });

            Assertions.assertArrayEquals(secondRun, capture(script), "the local frames that run again rebuild the local state");
            Assertions.assertEquals(2, commands.size());
        }
    }
}
