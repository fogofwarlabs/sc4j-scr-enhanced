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
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptRuntime;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the state of a script runtime in a state snapshot and in the state hash, including local calls that run again after a restore.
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
     * Writes and reads the state of a runtime as a part of a snapshot.
     */
    private static final class RuntimePart implements SnapshotContributor {
        private final @NotNull ScriptRuntime runtime;

        private RuntimePart(@NotNull ScriptRuntime runtime) {
            this.runtime = runtime;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.runtime.writeSnapshot(writer);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.runtime.readSnapshot(reader);
        }
    }

    private static @NotNull Game createGame() {
        return Game.create(null, new GameMap(MAP_TILE_WIDTH, MAP_TILE_HEIGHT, MAP_TILESET, new int[MAP_TILE_WIDTH * MAP_TILE_HEIGHT]), 0);
    }

    private static byte @NotNull [] capture(@NotNull ScriptRuntime runtime) throws IOException {
        return SystemSnapshotScenario.captureSnapshot(new RuntimePart(runtime));
    }

    private static void restore(byte @NotNull [] snapshot, @NotNull ScriptRuntime runtime) throws IOException {
        SystemSnapshotScenario.restoreSnapshot(snapshot, new RuntimePart(runtime));
    }

    private static long computeHash(@NotNull ScriptRuntime runtime) {
        StateHash hash = new StateHash();

        runtime.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }

    private static void runFrames(@NotNull ScriptRuntime runtime, int first, int count) {
        for (int frame = first; frame < first + count; frame++) {
            runtime.runFrame(frame);
        }
    }

    private static @NotNull List<String> takeMessages(@NotNull ScriptGameScenario scenario, int from) {
        List<String> messages = scenario.getInfoMessages();

        return new ArrayList<>(messages.subList(from, messages.size()));
    }


    @Test
    void a_restored_runtime_runs_on_as_the_captured_one() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), SCRIPT)) {
            ScriptRuntime runtime = scenario.getRuntime();

            runtime.start();
            runFrames(runtime, 0, 5);

            byte[] snapshot = capture(runtime);
            long hash = computeHash(runtime);
            int captured = scenario.getInfoMessages().size();

            runFrames(runtime, 5, 5);

            List<String> straight = takeMessages(scenario, captured);
            byte[] straightEnd = capture(runtime);

            Assertions.assertNotEquals(hash, computeHash(runtime), "the frames draw from the script RNG");

            restore(snapshot, runtime);

            Assertions.assertEquals(hash, computeHash(runtime));
            Assertions.assertArrayEquals(snapshot, capture(runtime), "a restore reads back what was written");

            int restored = scenario.getInfoMessages().size();

            runFrames(runtime, 5, 5);

            Assertions.assertEquals(straight, takeMessages(scenario, restored));
            Assertions.assertTrue(straight.getLast().startsWith("frame 10 "));
            Assertions.assertArrayEquals(straightEnd, capture(runtime), "the run again ends in the same state");
            Assertions.assertFalse(runtime.isStopped());
        }
    }

    @Test
    void a_snapshot_before_the_start_returns_the_runtime_to_its_set_up_machine() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), SCRIPT)) {
            ScriptRuntime runtime = scenario.getRuntime();
            byte[] snapshot = capture(runtime);

            runtime.start();
            runFrames(runtime, 0, 3);

            List<String> first = scenario.getInfoMessages();

            restore(snapshot, runtime);

            Assertions.assertThrows(IllegalStateException.class, () -> runtime.runFrame(3), "the restored runtime has not started");

            runtime.start();
            runFrames(runtime, 0, 3);

            Assertions.assertEquals(first, takeMessages(scenario, first.size()), "the script starts again from the set-up machine");
        }
    }

    @Test
    void local_code_changes_the_memory_but_not_the_state_hash() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), SCRIPT)) {
            ScriptRuntime runtime = scenario.getRuntime();

            runtime.start();
            runFrames(runtime, 0, 2);

            long hash = computeHash(runtime);
            byte[] snapshot = capture(runtime);

            for (int frame = 1; frame <= 20; frame++) {
                runtime.callLocalFrame(frame);
            }

            Assertions.assertEquals("local 20", scenario.getInfoMessages().getLast());
            Assertions.assertEquals(hash, computeHash(runtime), "local code changes no hashed state");
            Assertions.assertFalse(Arrays.equals(snapshot, capture(runtime)), "local code changes the machine's memory");

            runtime.runFrame(2);

            Assertions.assertNotEquals(hash, computeHash(runtime), "shared code draws from the script RNG");
        }
    }

    @Test
    void a_local_frame_runs_again_after_a_restore_with_its_effects_held_back() throws IOException {
        Game game = createGame();
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();

        try (ScriptGameScenario scenario = new ScriptGameScenario(game, SCRIPT)) {
            ScriptRuntime runtime = scenario.getRuntime();
            List<byte[]> commands = new ArrayList<>();

            runtime.start();
            runtime.runFrame(0);

            StateSnapshotBuffer gameSnapshot = new StateSnapshotBuffer();

            gameSnapshot.capture(engineGame, false);

            byte[] snapshot = capture(runtime);
            int captured = scenario.getInfoMessages().size();

            runtime.callLocalFrame(1);
            runtime.submitCommands(data -> commands.add(data.clone()));

            Assertions.assertEquals(List.of("local 1"), takeMessages(scenario, captured));
            Assertions.assertEquals(1, commands.size());
            Assertions.assertEquals(1, engineGame.getLocalActions().getActionCount(), "the journal keeps the local frame");

            gameSnapshot.restore(engineGame, false);
            restore(snapshot, runtime);

            Assertions.assertEquals(1, engineGame.getLocalActions().getPendingCount(), "the restore leaves the local frame pending");

            runtime.callLocalFrame(2);
            runtime.submitCommands(data -> commands.add(data.clone()));

            Assertions.assertEquals(List.of("local 1", "local 2"), takeMessages(scenario, captured),
                                    "the local frame runs again without its log; the next local frame counts on");
            Assertions.assertEquals(2, commands.size(), "the local frame that runs again submits no command");
            Assertions.assertEquals(0, engineGame.getLocalActions().getPendingCount());

            byte[] secondRun = capture(runtime);

            gameSnapshot.restore(engineGame, false);
            restore(snapshot, runtime);
            engineGame.getLocalActions().run(() -> {
            });

            Assertions.assertArrayEquals(secondRun, capture(runtime), "the local frames that run again rebuild the local state");
            Assertions.assertEquals(2, commands.size());
        }
    }
}
