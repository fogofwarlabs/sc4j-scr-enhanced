package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.LiveMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Starts a live game on an installed map and runs a script with the game API inside a command dispatch after each game frame, applying the
 * queued map tile changes after each script frame.
 * <p>
 * A melee game has a human Terran and a computer Zerg with their start units; a Use Map Settings game has the human alone and the map's
 * locations. Closing the scenario closes the map script.
 */
final class LiveScriptGameScenario implements AutoCloseable {
    /**
     * The installed two-player map, relative to the installation.
     */
    private static final @NotNull String MAP_PATH = "Maps/(2)Bottleneck.scm";

    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String HUMAN_RACE = "terran";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final int HUMAN_SLOT = 0;

    private static final int GAME_SEED = 0x2F6A11;
    /**
     * The frames the game runs before the script starts.
     */
    private static final int START_FRAMES = 8;

    /**
     * Starts a melee game and the script on it.
     *
     * @param gameData   the installed game data
     * @param mainSource the text of the main script
     * @return the started scenario
     */
    static @NotNull LiveScriptGameScenario startMelee(@NotNull GameData gameData, @NotNull String mainSource) throws IOException {
        return startMelee(gameData, mainSource, ScriptResources.EMPTY);
    }

    /**
     * Starts a melee game and the script with resources on it.
     *
     * @param gameData   the installed game data
     * @param mainSource the text of the main script
     * @param resources  the resources of the script
     * @return the started scenario
     */
    static @NotNull LiveScriptGameScenario startMelee(@NotNull GameData gameData, @NotNull String mainSource,
                                                      @NotNull ScriptResources resources) throws IOException {
        Path map = getMap();
        MeleeGameSetup setup = MeleeGameSetup.load(LocalFile.of(map), PLAYER_NAME, HUMAN_RACE, COMPUTER_RACE, HUMAN_SLOT, GameSpeed.FASTEST);

        return new LiveScriptGameScenario(gameData, map, setup, mainSource, resources);
    }

    /**
     * Starts a Use Map Settings game and the script on it.
     *
     * @param gameData   the installed game data
     * @param mainSource the text of the main script
     * @return the started scenario
     */
    static @NotNull LiveScriptGameScenario startUseMapSettings(@NotNull GameData gameData, @NotNull String mainSource) throws IOException {
        Path map = getMap();
        MeleeGameSetup setup = MeleeGameSetup.loadUseMapSettings(LocalFile.of(map), PLAYER_NAME, HUMAN_RACE, HUMAN_SLOT, GameSpeed.FASTEST);

        return new LiveScriptGameScenario(gameData, map, setup, mainSource, ScriptResources.EMPTY);
    }

    /**
     * Runs a script in a melee game for a number of frames after its start.
     *
     * @param gameData   the installed game data
     * @param mainSource the text of the main script
     * @param frameCount the number of frames
     * @return the state hash of the game at the end
     */
    static long computeStateHash(@NotNull GameData gameData, @NotNull String mainSource, int frameCount) throws IOException {
        try (LiveScriptGameScenario scenario = startMelee(gameData, mainSource)) {
            scenario.stepFrames(frameCount);

            return scenario.getGame().getEngineGame().computeStateHash();
        }
    }

    private static @NotNull Path getMap() {
        return ExternalInput.INSTALLATION.getPath().resolve(MAP_PATH);
    }


    private final @NotNull LiveGame live;
    private final @NotNull ReplayRuntime gameRuntime;

    private final @NotNull ScriptGameScenario script;

    /**
     * Creates a {@link LiveScriptGameScenario} instance that starts the game, runs its first frames, starts the script and runs its first frame.
     */
    private LiveScriptGameScenario(@NotNull GameData gameData, @NotNull Path map, @NotNull MeleeGameSetup setup, @NotNull String mainSource,
                                   @NotNull ScriptResources resources) throws IOException {
        this.live        = new LiveGame(setup, GAME_SEED);
        this.gameRuntime = LiveMapGameScenario.startLive(gameData, this.live, map);

        for (int frame = 0; frame < START_FRAMES; frame++) {
            LiveMapGameScenario.stepFrame(this.gameRuntime, this.live);
        }

        this.script = new ScriptGameScenario(this.gameRuntime.getGame(), mainSource, resources);

        int frame = this.getGame().getCurrentFrame();

        RunningGameScenario.runInCommandDispatch(this.gameRuntime, () -> {
            this.script.getScript().start();
            this.script.getScript().runFrame(frame);
            this.script.getScript().applyTerrainChanges();
        });
    }

    /**
     * @return the game of the scenario
     */
    @NotNull Game getGame() {
        return this.gameRuntime.getGame();
    }

    /**
     * @return the map script
     */
    @NotNull MapScript getScript() {
        return this.script.getScript();
    }

    /**
     * @return the log lines of the script so far
     */
    @NotNull List<@NotNull String> getLines() {
        return this.script.getLines();
    }

    /**
     * @return the messages of the script's info lines so far
     */
    @NotNull List<@NotNull String> getInfoMessages() {
        return this.script.getInfoMessages();
    }


    /**
     * Runs one game frame, then the script's frame and the map tile changes it queued.
     */
    void stepFrame() {
        LiveMapGameScenario.stepFrame(this.gameRuntime, this.live);

        int frame = this.getGame().getCurrentFrame();

        RunningGameScenario.runInCommandDispatch(this.gameRuntime, () -> {
            this.script.getScript().runFrame(frame);
            this.script.getScript().applyTerrainChanges();
        });
    }

    /**
     * Runs a number of game frames, each with the script's frame.
     *
     * @param count the number of frames
     */
    void stepFrames(int count) {
        for (int frame = 0; frame < count; frame++) {
            this.stepFrame();
        }
    }

    /**
     * Runs a mod command of a player inside a command dispatch of the game.
     *
     * @param slot the slot of the issuing player
     * @param data the command data
     */
    void runModCommand(int slot, byte @NotNull [] data) {
        RunningGameScenario.runInCommandDispatch(this.gameRuntime, () -> this.script.getScript().queueModCommand(slot, data));
    }

    /**
     * Runs the script's local frame of the current game frame.
     */
    void runLocalFrame() {
        this.script.getScript().callLocalFrame(this.getGame().getCurrentFrame());
    }


    @Override
    public void close() {
        this.script.close();
    }
}
