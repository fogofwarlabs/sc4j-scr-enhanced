package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.game.presentation.UnitSounds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptMapScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests that {@code core.sound} and {@code display.sound} queue table sounds and resource sound files on a game without game data.
 */
final class ScriptSoundCoreTest {
    private static final int MAP_TILE_SIZE = 4;

    /**
     * The sounds and the positions the test script plays.
     */
    private static final int SHARED_SOUND = 7;
    private static final int LOCAL_SOUND = 1143;
    private static final int SOUND_X = 40;
    private static final int SOUND_Y = 72;
    private static final int LOCAL_X = 1;
    private static final int LOCAL_Y = 2;

    /**
     * The sound resource ({@link SoundFileScenario#createWave()}) and a resource that is no sound.
     */
    private static final @NotNull String SOUND_NAME = "sounds/hit.wav";
    private static final @NotNull String TEXT_NAME = "notes.txt";
    /**
     * The Ogg Vorbis resource ({@link SoundFileScenario#createOggVorbis()}) and the same file without its last byte.
     */
    private static final @NotNull String OGG_NAME = "sounds/hit.ogg";
    private static final @NotNull String CUT_OGG_NAME = "sounds/cut.ogg";

    @Test
    void play_at_queues_shared_sounds_at_once_and_local_sounds_at_the_next_frame_start() throws IOException {
        Game game = Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, 0, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);

        try (ScriptGameScenario scenario = new ScriptGameScenario(game, """
                                                                        display.sound.playAt(7, Position.of(40, 72));
                                                                        [function () { core.sound.playAt(1144, 0, 0); }, function () { core.sound.playAt(-1, 0, 0); },
                                                                         function () { display.sound.playAt(7, null); }].forEach(function (call) {
                                                                            try {
                                                                                call();
                                                                            } catch (error) {
                                                                                log.info(error.name);
                                                                            }
                                                                        });
                                                                        function onLocalFrame(frame) {
                                                                            core.sound.playAt(1143, 1, 2);
                                                                        }
                                                                        """)) {
            UnitSounds sounds = game.getUnitSounds();

            scenario.getRuntime().start();

            Assertions.assertEquals(List.of("RangeError", "RangeError", "TypeError"), scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertEquals(1, sounds.getCount());
            Assertions.assertEquals(SHARED_SOUND, sounds.getValues(0).getSoundId());
            Assertions.assertEquals(SOUND_X, sounds.getX(0));
            Assertions.assertEquals(SOUND_Y, sounds.getY(0));
            Assertions.assertEquals(ScrUnitIds.NONE, sounds.getValues(0).getVoice());
            Assertions.assertNull(scenario.getRuntime().findSoundFile(SHARED_SOUND), "a sound of the table has no sound file");

            sounds.clear();
            scenario.getRuntime().callLocalFrame(1);

            Assertions.assertEquals(0, sounds.getCount(), "a local sound waits for the next frame start");

            scenario.getRuntime().playLocalSounds();
            scenario.getRuntime().playLocalSounds();

            Assertions.assertEquals(1, sounds.getCount());
            Assertions.assertEquals(LOCAL_SOUND, sounds.getValues(0).getSoundId());
        }
    }

    @Test
    void play_at_queues_a_sound_file_of_the_resources() throws IOException {
        byte[] wave = SoundFileScenario.createWave();
        Map<String, byte[]> files = new LinkedHashMap<>();

        files.put(SOUND_NAME, wave);
        files.put(TEXT_NAME, "no sound".getBytes(StandardCharsets.UTF_8));

        Game game = Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, 0, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);

        try (ScriptGameScenario scenario = new ScriptGameScenario(game, """
                                                                        var sound = game.map.resources.getSound('sounds/hit.wav');
                                                                        display.sound.playAt(sound, Position.of(40, 72));
                                                                        log.info(sound.getName(), sound === game.map.resources.getSound('sounds/hit.wav'), sound.getId() === core.resources.getSound('sounds/hit.wav'));
                                                                        [function () { game.map.resources.getSound('notes.txt'); }, function () { game.map.resources.getSound('none.wav'); },
                                                                         function () { core.sound.playResourceAt(-1, 0, 0); }, function () { core.sound.playResourceAt(sound.getId() + 1, 0, 0); },
                                                                         function () { display.sound.playAt(sound, null); }].forEach(function (call) {
                                                                            try {
                                                                                call();
                                                                            } catch (error) {
                                                                                log.info(error.name);
                                                                            }
                                                                        });
                                                                        function onLocalFrame(frame) {
                                                                            display.sound.playAt(sound, Position.of(1, 2));
                                                                        }
                                                                        """, ScriptMapScenario.createResources(files))) {
            UnitSounds sounds = game.getUnitSounds();

            scenario.getRuntime().start();

            Assertions.assertEquals(List.of("sounds/hit.wav true true", "Error", "Error", "RangeError", "RangeError", "TypeError"),
                                    scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertEquals(1, sounds.getCount());
            Assertions.assertEquals(SfxdataDat.SOUND_COUNT, sounds.getValues(0).getSoundId(),
                                    "the first sound file takes the first id past the sound table");
            Assertions.assertArrayEquals(wave, scenario.getRuntime().findSoundFile(SfxdataDat.SOUND_COUNT));
            Assertions.assertNull(scenario.getRuntime().findSoundFile(SfxdataDat.SOUND_COUNT + 1));
            Assertions.assertEquals(SOUND_X, sounds.getX(0));
            Assertions.assertEquals(SOUND_Y, sounds.getY(0));
            Assertions.assertEquals(ScrUnitIds.NONE, sounds.getValues(0).getVoice());

            sounds.clear();
            scenario.getRuntime().callLocalFrame(1);

            Assertions.assertEquals(0, sounds.getCount(), "a local sound waits for the next frame start");

            scenario.getRuntime().playLocalSounds();

            Assertions.assertEquals(1, sounds.getCount());
            Assertions.assertEquals(SfxdataDat.SOUND_COUNT, sounds.getValues(0).getSoundId(), "a sound file keeps its sound id");
            Assertions.assertEquals(LOCAL_X, sounds.getX(0));
            Assertions.assertEquals(LOCAL_Y, sounds.getY(0));
        }
    }

    @Test
    void get_sound_reads_an_ogg_vorbis_file() throws IOException {
        byte[] ogg = SoundFileScenario.createOggVorbis();
        Map<String, byte[]> files = Map.of(OGG_NAME, ogg, CUT_OGG_NAME, Arrays.copyOf(ogg, ogg.length - 1));
        Game game = Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, 0, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);

        try (ScriptGameScenario scenario = new ScriptGameScenario(game, """
                                                                        display.sound.playAt(game.map.resources.getSound('sounds/hit.ogg'), Position.of(40, 72));
                                                                        try {
                                                                            game.map.resources.getSound('sounds/cut.ogg');
                                                                        } catch (error) {
                                                                            log.info(error.name);
                                                                        }
                                                                        """, ScriptMapScenario.createResources(files))) {
            scenario.getRuntime().start();

            Assertions.assertEquals(List.of("Error"), scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertEquals(1, game.getUnitSounds().getCount());
            Assertions.assertArrayEquals(ogg, scenario.getRuntime().findSoundFile(SfxdataDat.SOUND_COUNT));
        }
    }
}
