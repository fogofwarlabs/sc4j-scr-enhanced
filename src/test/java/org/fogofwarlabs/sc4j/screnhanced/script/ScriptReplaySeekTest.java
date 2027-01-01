package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePluginSystem;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPluginSystem;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ClassicImageGraphics;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Tests that replays of SC:R Enhanced games with and without a map script seek back by a snapshot restore to the state of a straight playback.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScriptReplaySeekTest {
    /**
     * The script: every {@code 400} frames it creates a Marine of the human player toward the map center from the human's Command Center and
     * prints the number of created Marines.
     */
    private static final @NotNull String SCRIPT = """
                                                  var frames = 0;
                                                  function onFrame(frame) {
                                                      frames++;
                                                      if (frames % 400 === 0) {
                                                          var human = game.players.getHumans()[0];
                                                          var commandCenter = game.units.findOne({type: UnitType.TerranCommandCenter, owner: human});
                                                          var directionX = commandCenter.getX() < game.map.getWidth() / 2 ? 1 : -1;
                                                          var directionY = commandCenter.getY() < game.map.getHeight() / 2 ? 1 : -1;
                                                          game.units.create(UnitType.TerranMarine, human,
                                                                            Position.of(commandCenter.getX() + (160 + frames / 10) * directionX,
                                                                                        commandCenter.getY() + 160 * directionY));
                                                          game.print('ES marines ' + frames / 400);
                                                      }
                                                  }
                                                  """;

    /**
     * The frames of the live game, and the ticks a seek back goes from and to, with a snapshot between them
     * ({@link ReplayPlayer#DEFAULT_SNAPSHOT_INTERVAL}).
     */
    private static final int LIVE_FRAMES = 1900;
    private static final int SEEK_FROM_TICK = 1800;
    private static final int SEEK_TO_TICK = 1300;

    /**
     * Plays a live game and reads its replay as an engine playback of the native replay format.
     */
    private static @NotNull GamePlayback playLive(@NotNull InstallationTestResources resources, @NotNull ScriptMapGameScenario scenario) throws IOException {
        scenario.stepFrames(LIVE_FRAMES);

        GamePlayback playback = new ScrReplayFormat(resources.getGameData()).readPlayback(scenario.writeReplay());

        Assertions.assertNotNull(playback);

        return playback;
    }

    private static @NotNull Game findGame(@NotNull ReplayPlayer player) {
        return player.getSimulation().getGame().getSystem(Game.SYSTEM_KEY);
    }

    private static long computeStateHash(@NotNull ReplayPlayer player) {
        return player.getSimulation().getGame().computeStateHash();
    }

    private static byte @NotNull [] @NotNull [] capturePluginState(@NotNull ReplayPlayer player) throws IOException {
        org.fogofwarlabs.sc4j.engine.game.Game game = player.getSimulation().getGame();

        return new byte[][]{
                SystemSnapshotScenario.captureSnapshot(game.getSystem(ScrSimulationPluginSystem.KEY)),
                SystemSnapshotScenario.captureSnapshot(game.getSystem(ScrGamePluginSystem.KEY))
        };
    }


    @Test
    void a_replay_without_a_script_seeks_back_by_a_restore_of_the_game_plugin_state(@NotNull InstallationTestResources resources,
                                                                                    @TempDir @NotNull Path folder) throws IOException {
        GamePlayback playback = playLive(resources, ScriptMapGameScenario.startMelee(resources.getGameData(), folder, null));
        ReplayPlayer straight = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
        ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
        Timeline timeline = player.findTimeline();
        Game game = findGame(player);

        Assertions.assertNotNull(timeline, "the mod's game plugins leave a game without a script able to snapshot");
        Assertions.assertNull(ScriptMapGameScenario.findPlugin(game));
        Assertions.assertTrue(Arrays.stream(game.getGamePlugins().getPlugins()).anyMatch(ClassicImageGraphics.class::isInstance));

        player.seek(SEEK_FROM_TICK);
        player.seek(SEEK_TO_TICK);
        straight.seek(SEEK_TO_TICK);

        Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
        Assertions.assertSame(game, findGame(player), "the seek back restores the same game");
        Assertions.assertEquals(computeStateHash(straight), computeStateHash(player));
        Assertions.assertArrayEquals(capturePluginState(straight), capturePluginState(player));
    }

    @Test
    void a_replay_with_a_script_seeks_back_by_a_restore_of_the_script_state(@NotNull InstallationTestResources resources,
                                                                            @TempDir @NotNull Path folder) throws IOException {
        ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SCRIPT);
        GamePlayback playback = playLive(resources, scenario);

        Assertions.assertTrue(scenario.getPrints().contains("marines 4"), "the script runs: " + scenario.getPrints());

        ReplayPlayer straight = playback.createPlayer(Game.FACTORY, ReplayPlayer.FORWARD_ONLY);
        ReplayPlayer player = playback.createPlayer(Game.FACTORY, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
        Timeline timeline = player.findTimeline();
        Game game = findGame(player);

        Assertions.assertNotNull(ScriptMapGameScenario.findPlugin(game), "the replay holds the script");
        Assertions.assertTrue(player.getSimulation().getGame().canSnapshot());
        Assertions.assertNotNull(timeline, "a game with a script can snapshot");

        player.seek(SEEK_FROM_TICK);
        player.seek(SEEK_TO_TICK);
        straight.seek(SEEK_TO_TICK);

        ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(findGame(player));

        Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
        Assertions.assertSame(game, findGame(player), "the seek back restores the same game");
        Assertions.assertNotNull(plugin);
        Assertions.assertFalse(plugin.getScript().isStopped());
        Assertions.assertEquals(computeStateHash(straight), computeStateHash(player));
        Assertions.assertArrayEquals(capturePluginState(straight), capturePluginState(player));

        player.seek(SEEK_FROM_TICK);
        straight.seek(SEEK_FROM_TICK);

        Assertions.assertEquals(computeStateHash(straight), computeStateHash(player), "the restored script runs on as in the straight playback");
        Assertions.assertArrayEquals(capturePluginState(straight), capturePluginState(player));
    }
}
