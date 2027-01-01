package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.screnhanced.TestModContextUtils;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageFileScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests that {@link ScriptSimulationExtension} gives live and replayed games a script plugin with the resources of the map file.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScriptSimulationExtensionTest {
    /**
     * The script: at its start it replaces the image {@value #REPLACED_IMAGE_TYPE} with a GRP of the resources and prints whether it has the
     * GRP.
     */
    private static final @NotNull String SCRIPT = """
                                                  function onStart() {
                                                      display.images.replace(ImageType.get(239), {sd: game.map.resources.getGrp('units/marine.grp')});
                                                      game.print('ES started ' + game.map.resources.has('units/marine.grp'));
                                                  }
                                                  """;
    private static final @NotNull String GRP_NAME = "units/marine.grp";
    private static final int REPLACED_IMAGE_TYPE = 239;

    private static final int PLAYED_FRAMES = 8;

    /**
     * The map folder of the open run, where the extension looks for the map of a replay.
     */
    private static final @NotNull LocalFolder MAP_FOLDER = TestModContextUtils.getShared().getFiles().getMapsFolder();


    private final @NotNull List<Game> openGames;

    /**
     * Creates a {@link ScriptSimulationExtensionTest} instance without open games.
     */
    ScriptSimulationExtensionTest() {
        this.openGames = new ArrayList<>();
    }

    /**
     * Closes the simulation plugins of the replayed games of the test and deletes its maps.
     *
     * @throws IOException if a map cannot be deleted
     */
    @AfterEach
    void closeOpenGames() throws IOException {
        for (Game game : this.openGames) {
            ScriptMapGameScenario.closePlugins(game);
        }

        MAP_FOLDER.deleteTree();
    }


    @Test
    void a_replay_of_a_live_script_game_reads_the_resources_from_the_map_file(@NotNull InstallationTestResources resources) throws IOException {
        Map<String, byte[]> files = ScriptGraphicsTest.createResources();

        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), Path.of(MAP_FOLDER.getLocation()), SCRIPT,
                                                                               files)) {
            scenario.stepFrames(PLAYED_FRAMES);

            ScriptSimulationPlugin livePlugin = ScriptMapGameScenario.findPlugin(scenario.getGame());
            byte[] section = scenario.getGame().getReplaySections().get(ScriptStorageUtils.REPLAY_SECTION);

            Assertions.assertEquals(List.of("started true"), scenario.getPrints());
            Assertions.assertNotNull(livePlugin);
            Assertions.assertNotNull(livePlugin.getImageReplacements().findImageGraphics(REPLACED_IMAGE_TYPE));
            Assertions.assertNotNull(section, "the live game stores its script");

            ReplayFile replay = ReplayFile.parse(scenario.writeReplay());
            ScriptTrailer recorded = ScriptStorageUtils.readReplaySection(section);
            ScriptResources.Entry grp = recorded.getResources().findEntry(GRP_NAME);

            Assertions.assertArrayEquals(section, replay.readModSection(ScriptStorageUtils.REPLAY_SECTION));
            Assertions.assertTrue(recorded.getScripts().getScripts().containsKey("main.js"));
            Assertions.assertNotNull(grp);
            Assertions.assertEquals(0, grp.getStoredSize(), "the replay holds the resource as a reference");
            Assertions.assertEquals(ImageFileScenario.createGrp(0).length, grp.getOriginalSize());

            ReplayRuntime playback = RunningGameScenario.createRuntime(replay, resources.getGameData());
            Game game = playback.getGame();
            ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(game);

            this.openGames.add(game);

            Assertions.assertNotNull(plugin, "the replay holds the script");

            playback.start(0);

            while (game.getCurrentFrame() < PLAYED_FRAMES) {
                Assertions.assertTrue(playback.step(0));
            }

            Assertions.assertFalse(plugin.getScript().isStopped());
            Assertions.assertNotNull(plugin.getImageReplacements().findImageGraphics(REPLACED_IMAGE_TYPE), "the replay's script reads the GRP");

            MAP_FOLDER.deleteTree();

            IllegalStateException refusal = Assertions.assertThrows(IllegalStateException.class,
                                                                    () -> RunningGameScenario.createRuntime(replay, resources.getGameData()));

            Assertions.assertTrue(refusal.getMessage().contains("no map in"), refusal.getMessage());
        }
    }

    @Test
    void a_replay_of_a_protected_map_carries_the_protected_scripts(@NotNull InstallationTestResources resources) throws IOException {
        Map<String, byte[]> files = ScriptGraphicsTest.createResources();

        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), Path.of(MAP_FOLDER.getLocation()), SCRIPT,
                                                                               files, true)) {
            scenario.stepFrames(PLAYED_FRAMES);

            byte[] section = scenario.getGame().getReplaySections().get(ScriptStorageUtils.REPLAY_SECTION);

            Assertions.assertEquals(List.of("started true"), scenario.getPrints());
            Assertions.assertNotNull(section);

            ScriptTrailer recorded = ScriptStorageUtils.readReplaySection(section);
            ReplayRuntime playback = RunningGameScenario.createRuntime(ReplayFile.parse(scenario.writeReplay()), resources.getGameData());
            Game game = playback.getGame();
            ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(game);

            this.openGames.add(game);

            Assertions.assertTrue(recorded.isProtected());
            Assertions.assertEquals(ScriptProtector.protect("main.js", SCRIPT).getText(),
                                    new String(recorded.getScripts().getScripts().get("main.js"), StandardCharsets.UTF_8));
            Assertions.assertNotNull(plugin, "the replay holds the protected script");

            playback.start(0);

            while (game.getCurrentFrame() < PLAYED_FRAMES) {
                Assertions.assertTrue(playback.step(0));
            }

            Assertions.assertFalse(plugin.getScript().isStopped());
            Assertions.assertNotNull(plugin.getImageReplacements().findImageGraphics(REPLACED_IMAGE_TYPE), "the replay's script reads the GRP");
        }
    }
}
