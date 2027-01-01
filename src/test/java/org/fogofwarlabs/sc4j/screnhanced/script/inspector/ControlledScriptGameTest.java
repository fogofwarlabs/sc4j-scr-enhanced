package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptMapGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Verifies the game of a map script in a controlled client with a DevTools console.
 */
@RequiresInstallation
final class ControlledScriptGameTest {
    private static final @NotNull String MAIN_SCRIPT = """
                                                       var frames = 0;
                                                       function onFrame(frame) {
                                                           frames++;
                                                       }
                                                       """;
    private static final int BREAKPOINT_LINE = 2;

    /**
     * The number of ticks that run without a tick time limit before the pause.
     */
    private static final int SETUP_TICKS = 10;
    /**
     * The tick time limit in milliseconds.
     */
    private static final long TICK_TIME_LIMIT = 1_000L;
    /**
     * The length of the pause in milliseconds, more than twice the limit.
     */
    private static final long PAUSE_MILLISECONDS = 2_500L;

    private static int findFreePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    /**
     * Holds the game at a breakpoint in {@code onFrame} for {@link #PAUSE_MILLISECONDS}, checks that no stop of the tick is requested, then
     * resumes the game.
     */
    private static void pauseGame(@NotNull SimulationControl control, @NotNull TickRunner tickRunner, int port) throws Exception {
        try (DevToolsClientScenario client = DevToolsClientScenario.connect(port, () -> {
        })) {
            client.call("Debugger.enable", Map.of());

            Object breakpoint = client.call("Debugger.setBreakpointByUrl", Map.of("url", "main.js", "lineNumber", BREAKPOINT_LINE))
                                      .get("breakpointId");
            Map<String, Object> paused = client.awaitEvent("Debugger.paused");
            long pauseEnd = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PAUSE_MILLISECONDS);

            Assertions.assertEquals(List.of(breakpoint), paused.get("hitBreakpoints"));

            Object frames = client.evaluateValue("frames").get("value");

            while (System.nanoTime() < pauseEnd) {
                Assertions.assertEquals(frames, client.evaluateValue("frames").get("value"));
            }

            Assertions.assertEquals(TICK_TIME_LIMIT, control.getTickTimeLimit());
            Assertions.assertFalse(tickRunner.isStopRequested());

            client.call("Debugger.removeBreakpoint", Map.of("breakpointId", breakpoint));
            client.call("Debugger.resume", Map.of());
            client.awaitEvent("Debugger.resumed");
        }
    }

    private static @NotNull SimulationAdvance advance(@NotNull ControlledClientScenario scenario) throws Exception {
        SimulationAdvance advance = new SimulationAdvance.Builder(1).setTickTimeLimit(TICK_TIME_LIMIT).build();

        scenario.advance(advance);

        return advance;
    }


    @Test
    void a_breakpoint_longer_than_the_tick_time_limit_does_not_end_the_game(@TempDir @NotNull Path directory) throws Exception {
        Path map = ScriptMapGameScenario.packMap(GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER), directory.resolve("maps/eud.scx"),
                                                 MAIN_SCRIPT, Map.of(), false);
        int port = findFreePort();

        try (ControlledClientScenario scenario = new ControlledClientScenario(directory.resolve("install"), "--ums", map.toString(),
                                                                              "--skip-briefing", "--renderer", "sd",
                                                                              "--inspect", Integer.toString(port));
             ExecutorService executor = Executors.newSingleThreadExecutor()) {
            // The triggers of an EUD map run after onFrame in the same tick, and each tests whether the end of the tick was requested.
            // The first tick loads the script, which the DevTools console then lists. The triggers set up the map in the first ticks, which can
            // take longer than the limit.
            scenario.runToHeldGame();
            scenario.advance(new SimulationAdvance.Builder(SETUP_TICKS).build());

            SimulationControl control = scenario.getControl();
            TickRunner tickRunner = Objects.requireNonNull(scenario.getStage().findSession()).getGame().getTickRunner();
            Future<?> pause = executor.submit(() -> {
                pauseGame(control, tickRunner, port);

                return null;
            });

            while (!pause.isDone() && scenario.getStage().findEnd() == null) {
                advance(scenario);
            }

            pause.get();

            Assertions.assertNull(scenario.getStage().findEnd());
            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance(scenario).findStop());
        }
    }
}
