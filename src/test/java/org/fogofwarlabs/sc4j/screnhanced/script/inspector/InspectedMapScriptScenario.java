package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptManifest;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.TestScriptHostUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs a script in replay playback of a game without game data, players or triggers, with an attached inspector on a free port that
 * receives the log output.
 * <p>
 * The map script runs on the debug build and has started and run its first frame. The inspector sees only the context of local code. The pump
 * runs the waiting requests.
 */
final class InspectedMapScriptScenario implements AutoCloseable {
    static final @NotNull String MAIN_NAME = "main.js";

    private static final @NotNull String MANIFEST = "{\"name\": \"Test\", \"main\": \"" + MAIN_NAME + "\", \"api\": \"1\"}";

    private static final long SEED = 0x5C4E5L;
    private static final @NotNull String INSPECTOR_NAME = "scr-enhanced";

    /**
     * Starts a package of a main script and other scripts with the default step limit.
     *
     * @param namesAndSources the main script's text, then other script names and texts, alternating
     * @return the started scenario
     * @throws IOException if the package cannot be created or the inspector cannot start
     */
    static @NotNull InspectedMapScriptScenario start(@NotNull String @NotNull ... namesAndSources) throws IOException {
        return start(MapScript.STEP_LIMIT, namesAndSources);
    }

    /**
     * Starts a package of a main script and other scripts.
     *
     * @param stepLimit       the step limit of one call
     * @param namesAndSources the main script's text, then other script names and texts, alternating
     * @return the started scenario
     * @throws IOException if the package cannot be created or the inspector cannot start
     */
    static @NotNull InspectedMapScriptScenario start(long stepLimit, @NotNull String @NotNull ... namesAndSources) throws IOException {
        Map<String, byte[]> scripts = new LinkedHashMap<>();

        scripts.put(MAIN_NAME, namesAndSources[0].getBytes(StandardCharsets.UTF_8));

        for (int index = 1; index < namesAndSources.length; index += 2) {
            scripts.put(namesAndSources[index], namesAndSources[index + 1].getBytes(StandardCharsets.UTF_8));
        }

        ScriptPackage scriptPackage = ScriptPackage.create(ScriptManifest.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)), scripts, Map.of());

        return new InspectedMapScriptScenario(scriptPackage, stepLimit);
    }


    private final @NotNull Game game;
    private final @NotNull ScriptInspector server;
    private final @NotNull ScriptGameInspector inspector;
    private final @NotNull MapScript script;
    private final int port;

    private InspectedMapScriptScenario(@NotNull ScriptPackage scriptPackage, long stepLimit) throws IOException {
        this.game      = TestGameUtils.createGame();
        this.server    = new ScriptInspector(INSPECTOR_NAME, TestWorkUtils.getScope());
        this.inspector = new ScriptGameInspector();

        this.game.setTriggerContext(new ScrTriggerContext());
        this.game.setReplayPlayback(true);

        this.script = MapScript.create(TestScriptHostUtils.getHost(), scriptPackage, this.game, ScriptResources.EMPTY, SEED, stepLimit,
                                       this.inspector.createLogOutput(this.game), true);
        this.port   = this.server.start(0);

        this.inspector.setInspector(this.server);
        this.script.start();
        this.script.runFrame(0);
        this.pump();
    }

    @NotNull Game getGame() {
        return this.game;
    }

    @NotNull ScriptGameInspector getInspector() {
        return this.inspector;
    }

    @NotNull MapScript getScript() {
        return this.script;
    }

    int getPort() {
        return this.port;
    }


    /**
     * Runs the game thread's part of a frame start: attaches the inspector and runs the waiting requests.
     */
    void pump() {
        this.inspector.onFrameStarted(this.game, this.script);
    }

    /**
     * Connects a DevTools client whose waits run the pump.
     *
     * @return the connected client
     * @throws IOException          if the discovery request fails
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @NotNull DevToolsClientScenario connect() throws IOException, InterruptedException {
        return DevToolsClientScenario.connect(this.port, this::pump);
    }

    /**
     * Stops the inspector and closes the map script.
     */
    @Override
    public void close() {
        this.server.stop();
        this.script.close();
    }
}
