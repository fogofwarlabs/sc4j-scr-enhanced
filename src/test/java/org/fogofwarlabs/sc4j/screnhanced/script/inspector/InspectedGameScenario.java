package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.LiveMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptManifest;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.TestScriptHostUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

/**
 * Runs a script with an attached inspector on a free port, on a live melee game of an installed map (human Terran against computer Zerg)
 * or on the replay of such a game.
 * <p>
 * The script starts after the first frames of the game. The pump runs the waiting requests inside a command dispatch of the game.
 */
final class InspectedGameScenario implements AutoCloseable {
    private static final @NotNull String MAP_PATH = "Maps/(2)Bottleneck.scm";
    private static final @NotNull String MANIFEST = "{\"name\": \"Test\", \"main\": \"main.js\", \"api\": \"1\"}";

    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String HUMAN_RACE = "terran";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final int HUMAN_SLOT = 0;
    private static final int GAME_SEED = 0x2F6A11;

    private static final long SCRIPT_SEED = 0x5C4E5L;
    private static final @NotNull String INSPECTOR_NAME = "scr-enhanced";

    private static final int START_FRAMES = 8;

    /**
     * Starts a live melee game and the script on it.
     *
     * @param gameData   the installed game data
     * @param mainSource the text of the main script
     * @return the started scenario
     * @throws IOException if the map cannot be read
     */
    static @NotNull InspectedGameScenario startLive(@NotNull GameData gameData, @NotNull String mainSource) throws IOException {
        Path map = ExternalInput.INSTALLATION.getPath().resolve(MAP_PATH);
        MeleeGameSetup setup = MeleeGameSetup.load(LocalFile.of(map), PLAYER_NAME, HUMAN_RACE, COMPUTER_RACE, HUMAN_SLOT, GameSpeed.FASTEST);
        LiveGame live = new LiveGame(setup, GAME_SEED);
        ReplayRuntime gameRuntime = LiveMapGameScenario.startLive(gameData, live, map);

        for (int frame = 0; frame < START_FRAMES; frame++) {
            LiveMapGameScenario.stepFrame(gameRuntime, live);
        }

        return new InspectedGameScenario(gameRuntime, live, mainSource);
    }


    private final @NotNull ReplayRuntime gameRuntime;
    private final @Nullable LiveGame live;

    private final @NotNull ScriptInspector server;
    private final @NotNull ScriptGameInspector inspector;
    private final @NotNull MapScript script;
    private final int port;

    private InspectedGameScenario(@NotNull ReplayRuntime gameRuntime, @Nullable LiveGame live, @NotNull String mainSource) throws IOException {
        ScriptPackage scriptPackage = ScriptPackage.create(ScriptManifest.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)),
                                                           Map.of("main.js", mainSource.getBytes(StandardCharsets.UTF_8)), Map.of());

        this.gameRuntime = gameRuntime;
        this.live        = live;

        this.server    = new ScriptInspector(INSPECTOR_NAME, TestWorkUtils.getScope());
        this.inspector = new ScriptGameInspector();
        this.script    = MapScript.create(TestScriptHostUtils.getHost(),
                                          scriptPackage, this.getGame(), ScriptResources.EMPTY, SCRIPT_SEED, MapScript.STEP_LIMIT,
                                          this.inspector.createLogOutput(this.getGame()), true);
        this.port      = this.server.start(0);

        this.inspector.setInspector(this.server);

        int frame = this.getGame().getCurrentFrame();

        RunningGameScenario.runInCommandDispatch(this.gameRuntime, () -> {
            this.script.start();
            this.script.runFrame(frame);
        });

        this.pump();
    }

    @NotNull Game getGame() {
        return this.gameRuntime.getGame();
    }


    /**
     * Plays the replay of the frames that the live game of this scenario played so far, and starts the script on it.
     *
     * @param gameData   the installed game data
     * @param mainSource the text of the main script
     * @return the started scenario of the replay
     * @throws IOException if the replay cannot be written or read
     */
    @NotNull InspectedGameScenario startReplay(@NotNull GameData gameData, @NotNull String mainSource) throws IOException {
        Assertions.assertNotNull(this.live);

        ReplayFile replay = ReplayFile.parse(this.live.writeReplay(this.getGame().getCurrentFrame(), 0));
        ReplayRuntime playback = RunningGameScenario.createRuntime(replay, gameData);
        Game game = playback.getGame();

        playback.start(0);

        while (game.getCurrentFrame() < START_FRAMES) {
            Assertions.assertTrue(playback.step(0));
        }

        return new InspectedGameScenario(playback, null, mainSource);
    }

    /**
     * Runs the game thread's part of a frame start inside a command dispatch: attaches the inspector and runs the waiting requests.
     */
    void pump() {
        RunningGameScenario.runInCommandDispatch(this.gameRuntime, () -> this.inspector.onFrameStarted(this.getGame(), this.script));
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
