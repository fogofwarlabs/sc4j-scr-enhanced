package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotSubject;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsoleArt;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ConsoleSettings;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageFileScenario;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageGraphics;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptMapScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the save form of the game binding ({@link ScriptGame#writeSaveForm}, {@link ScriptGame#writeSavedGraphics}) through its map script: a
 * map script created again from the script, given the saved graphics and the saved state, runs on as the saved one does and saves the same
 * bytes again, and saved graphics whose counts exceed their bytes are refused.
 */
final class ScriptSaveFormTest {
    private static final int REPLACED_IMAGE_TYPE = 239;

    private static final @NotNull String FIRST_SOUND_NAME = "sounds/first.wav";
    private static final @NotNull String SECOND_SOUND_NAME = "sounds/second.wav";
    /**
     * The script of the sound file test: it gets two sound handles and plays them in the other order, so the sound ids of the files differ
     * from their handle order.
     */
    private static final @NotNull String SOUND_SCRIPT = """
                                                        var first = game.map.resources.getSound('sounds/first.wav');
                                                        var second = game.map.resources.getSound('sounds/second.wav');
                                                        function onFrame(frame) {
                                                            if (frame === 1) {
                                                                display.sound.playAt(second, Position.of(8, 8));
                                                            }
                                                            if (frame === 3) {
                                                                display.sound.playAt(first, Position.of(8, 8));
                                                            }
                                                        }
                                                        """;

    private static final @NotNull String CONSOLE_ART_NAME = "ui/console.png";
    private static final @NotNull String CONSOLE_TIME_NAME = "ui/time.dds";
    /**
     * The script of the console picture test: shared code gives two console art files one picture and a third file another one.
     */
    private static final @NotNull String CONSOLE_SCRIPT = """
                                                          var art = game.map.resources.getImage('ui/console.png');
                                                          var time = game.map.resources.getImage('ui/time.dds');
                                                          function onFrame(frame) {
                                                              if (frame === 2) {
                                                                  display.console.replaceImage(ConsoleImage.Console, art);
                                                                  display.console.replaceImage(ConsoleImage.ConsoleRight, art);
                                                              }
                                                              if (frame === 4) {
                                                                  display.console.replaceImage(ConsoleImage.ConsoleTime, time);
                                                              }
                                                          }
                                                          """;

    private static final @NotNull String SHEET_NAME = "art/tree.png";
    private static final int SHEET_FRAME_WIDTH = 16;
    private static final int SHEET_FRAME_HEIGHT = 32;
    private static final int SHEET_FRAMES = 2;
    private static final int OPAQUE_GREEN = 0xFF20A040;
    /**
     * The script of the malformed graphics test: it gets a sheet handle, whose log entry holds the count of its layout arguments.
     */
    private static final @NotNull String SHEET_SCRIPT = """
                                                        var tree = game.map.resources.getSheet('art/tree.png', {frameWidth: 16, frameHeight: 32});
                                                        """;

    private static final int RANGE_BONUS = 96;
    private static final int SPEED_PERCENT = 150;
    private static final int MAXIMUM_HIT_POINTS = 500 << 8;

    private static final int SAVE_FRAME = 6;
    private static final int CONTINUE_FRAMES = 6;

    /**
     * The script: shared code keeps counters, objects, arrays, closures and draws from the script RNG, gets graphics handles while it runs and
     * replaces the graphics of an image type; every frame logs its state.
     */
    private static final @NotNull String SCRIPT = """
                                                  var frames = 0;
                                                  var history = [];
                                                  var table = {total: 0, names: []};
                                                  var handles = [];
                                                  function makeCounter(step) {
                                                      var value = 0;
                                                      return function () {
                                                          value += step;
                                                          return value;
                                                      };
                                                  }
                                                  var counter = makeCounter(3);
                                                  function onFrame(frame) {
                                                      frames++;
                                                      var drawn = random.nextInt(1000);
                                                      history.push(drawn);
                                                      table.total += drawn;
                                                      table.names.push('n' + frames);
                                                      if (frames === 2) {
                                                          handles.push(game.map.resources.getGrp('units/marine.grp'));
                                                      }
                                                      if (frames === 3) {
                                                          handles.push(game.map.resources.getAnim('units/marine.anim'));
                                                          handles.push(game.map.resources.getAnim('units/marine-hd2.anim'));
                                                          display.images.replace(ImageType.get(239), {sd: handles[0], hd: handles[1], hd2: handles[2]});
                                                      }
                                                      if (frames === 9) {
                                                          display.images.restore(ImageType.get(239));
                                                      }
                                                      log.info(frames, drawn, table.total, table.names.length, counter(), history.length,
                                                               handles.map(function (handle) { return handle.getId() + ':' + handle.getName(); }).join(','));
                                                  }
                                                  """;

    /**
     * The game of a map script's save form, which the state snapshot of a saved game reads and writes.
     */
    private static final class SaveFormSubject implements SnapshotSubject {
        private final @NotNull Game game;
        private final @NotNull MapScript script;

        private SaveFormSubject(@NotNull Game game, @NotNull MapScript script) {
            this.game   = game;
            this.script = script;
        }

        @Override
        public int getTick() {
            return this.game.getCurrentFrame();
        }

        @Override
        public @NotNull TypeResolver getTypes() {
            return this.game.getEngineGame().getTypes();
        }

        @Override
        public int getPlayerCount() {
            return this.game.getEngineGame().getPlayerCount();
        }

        @Override
        public @NotNull Player getPlayer(int index) {
            return this.game.getEngineGame().getPlayer(index);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.script.writeSaveForm(writer);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.script.readSaveForm(reader);
        }

        @Override
        public long computeStateHash() {
            StateHash hash = new StateHash();

            this.script.contributeStateHash(hash, StateScope.SHARED);

            return hash.getValue();
        }
    }

    /**
     * The saved graphics and the saved state of a map script.
     */
    private static final class SavedForm {
        private final byte @NotNull [] graphics;
        private final byte @NotNull [] state;

        private SavedForm(byte @NotNull [] graphics, byte @NotNull [] state) {
            this.graphics = graphics;
            this.state    = state;
        }
    }

    /**
     * Creates the unit pool of a game with one slot and commits its unit.
     */
    private static @NotNull Unit createUnit(@NotNull Game game) {
        game.getUnitSystem().initializeUnitPool(1);

        UnitPool pool = game.getUnitSystem().requireUnitPool();
        Unit unit = pool.getUnit(pool.getFirstFreeIndex());

        pool.advanceGeneration(unit);
        pool.commitInitializedUnit(unit);

        return unit;
    }

    /**
     * Creates the resources of two sound files of different samples.
     */
    private static @NotNull ScriptResources createSoundResources() throws IOException {
        byte[] second = SoundFileScenario.createWave();
        Map<String, byte[]> files = new LinkedHashMap<>();

        second[second.length - 1]++;
        files.put(FIRST_SOUND_NAME, SoundFileScenario.createWave());
        files.put(SECOND_SOUND_NAME, second);

        return ScriptMapScenario.createResources(files);
    }

    /**
     * Creates the resources of two console pictures.
     */
    private static @NotNull ScriptResources createConsoleResources() throws IOException {
        return ScriptMapScenario.createResources(Map.of(CONSOLE_ART_NAME, ImageFileScenario.createPng(),
                                                        CONSOLE_TIME_NAME, ImageFileScenario.createDds()));
    }

    /**
     * Creates the resources of a sheet of two frames.
     */
    private static @NotNull ScriptResources createSheetResources() throws IOException {
        return ScriptMapScenario.createResources(Map.of(SHEET_NAME, ImageFileScenario.createPng(SHEET_FRAME_WIDTH * SHEET_FRAMES, SHEET_FRAME_HEIGHT,
                                                                                                OPAQUE_GREEN)));
    }

    /**
     * Finds the end of the first occurrence of a sheet name in a saved graphics log.
     */
    private static int findNameEnd(byte @NotNull [] graphics, @NotNull String name) {
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);

        for (int offset = 0; offset + bytes.length <= graphics.length; offset++) {
            if (Arrays.equals(graphics, offset, offset + bytes.length, bytes, 0, bytes.length)) {
                return offset + bytes.length;
            }
        }

        throw Exceptions.newIllegalStateException("The saved graphics log holds no name {0}.", name);
    }

    private static @NotNull SavedForm save(@NotNull Game game, @NotNull MapScript script) throws IOException {
        ByteArrayOutputStream graphics = new ByteArrayOutputStream();
        ByteArrayOutputStream state = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(graphics)) {
            script.writeSavedGraphics(output);
        }

        try (DataOutputStream output = new DataOutputStream(state)) {
            StateSnapshot.capture(new SaveFormSubject(game, script)).write(output);
        }

        return new SavedForm(graphics.toByteArray(), state.toByteArray());
    }

    private static void load(@NotNull SavedForm saved, @NotNull Game game, @NotNull MapScript script) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(saved.graphics))) {
            script.replaySavedGraphics(input);

            Assertions.assertEquals(-1, input.read(), "the replay reads all saved graphics");
        }

        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(saved.state))) {
            StateSnapshot.read(input).restore(new SaveFormSubject(game, script));
        }
    }


    @Test
    void a_map_script_loaded_from_the_save_form_runs_on_as_the_saved_one() throws IOException {
        Game savedGame = TestGameUtils.createGame();
        Game loadedGame = TestGameUtils.createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SCRIPT, ScriptGameScenario.createGraphicsResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SCRIPT, ScriptGameScenario.createGraphicsResources())) {
            MapScript savedScript = saved.getScript();
            MapScript loadedScript = loaded.getScript();

            savedScript.start();
            saved.runFrames(0, SAVE_FRAME);

            SavedForm form = save(savedGame, savedScript);
            int captured = saved.getInfoMessages().size();

            saved.runFrames(SAVE_FRAME, CONTINUE_FRAMES);

            List<String> straight = saved.getInfoMessages(captured);
            SavedForm straightEnd = save(savedGame, savedScript);

            load(form, loadedGame, loadedScript);

            SavedForm resaved = save(loadedGame, loadedScript);

            Assertions.assertArrayEquals(form.graphics, resaved.graphics, "the loaded script saves the same graphics");
            Assertions.assertArrayEquals(form.state, resaved.state, "the loaded script saves the same state");

            ImageGraphics replaced = loadedScript.getGame().getImageReplacements().findImageGraphics(REPLACED_IMAGE_TYPE);

            Assertions.assertNotNull(replaced, "the loaded script keeps the replacement");
            Assertions.assertNotNull(replaced.getGrp());
            Assertions.assertEquals(ScriptGameScenario.GRP_NAME, replaced.getGrp().getName());
            Assertions.assertNotNull(replaced.getHd2Anim());
            Assertions.assertEquals(ScriptGameScenario.HD2_ANIM_NAME, replaced.getHd2Anim().getName());

            int restored = loaded.getInfoMessages().size();

            loaded.runFrames(SAVE_FRAME, CONTINUE_FRAMES);

            Assertions.assertEquals(straight, loaded.getInfoMessages(restored), loaded.getLines()::toString);
            Assertions.assertTrue(straight.getLast().startsWith("12 "), straight::toString);
            Assertions.assertNull(loadedScript.getGame().getImageReplacements().findImageGraphics(REPLACED_IMAGE_TYPE),
                                  "the script restored the image");

            SavedForm loadedEnd = save(loadedGame, loadedScript);

            Assertions.assertArrayEquals(straightEnd.graphics, loadedEnd.graphics, "the runs end with the same graphics");
            Assertions.assertArrayEquals(straightEnd.state, loadedEnd.state, "the runs end in the same state");
        }
    }

    @Test
    void the_played_sound_files_keep_their_sound_ids_in_a_loaded_map_script() throws IOException {
        Game savedGame = TestGameUtils.createGame();
        Game loadedGame = TestGameUtils.createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SOUND_SCRIPT, createSoundResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SOUND_SCRIPT, createSoundResources())) {
            MapScript savedScript = saved.getScript();
            MapScript loadedScript = loaded.getScript();

            savedScript.start();
            saved.runFrames(0, SAVE_FRAME);

            SavedForm form = save(savedGame, savedScript);

            load(form, loadedGame, loadedScript);

            SavedForm resaved = save(loadedGame, loadedScript);

            Assertions.assertArrayEquals(form.graphics, resaved.graphics, "the loaded script saves the same graphics");
            Assertions.assertArrayEquals(form.state, resaved.state, "the loaded script saves the same state");

            for (int soundId = SfxdataDat.SOUND_COUNT; soundId <= SfxdataDat.SOUND_COUNT + 2; soundId++) {
                Assertions.assertArrayEquals(savedScript.getGame().findSoundFile(soundId), loadedScript.getGame().findSoundFile(soundId),
                                             "sound id " + soundId);
            }

            byte[] firstPlayed = loadedScript.getGame().findSoundFile(SfxdataDat.SOUND_COUNT);
            byte[] secondPlayed = loadedScript.getGame().findSoundFile(SfxdataDat.SOUND_COUNT + 1);

            Assertions.assertNotNull(firstPlayed);
            Assertions.assertFalse(Arrays.equals(firstPlayed, secondPlayed), "the two files have two sound ids");
            Assertions.assertNull(loadedScript.getGame().findSoundFile(SfxdataDat.SOUND_COUNT + 2));
        }
    }

    @Test
    void the_console_pictures_keep_their_files_and_their_sharing_in_a_loaded_map_script() throws IOException {
        Game savedGame = TestGameUtils.createGame();
        Game loadedGame = TestGameUtils.createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, CONSOLE_SCRIPT, createConsoleResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, CONSOLE_SCRIPT, createConsoleResources())) {
            MapScript savedScript = saved.getScript();
            MapScript loadedScript = loaded.getScript();

            savedScript.start();
            saved.runFrames(0, SAVE_FRAME);

            SavedForm form = save(savedGame, savedScript);

            load(form, loadedGame, loadedScript);

            SavedForm resaved = save(loadedGame, loadedScript);
            ConsoleSettings settings = loadedScript.getGame().getConsoleSettings();

            Assertions.assertArrayEquals(form.graphics, resaved.graphics, "the loaded script saves the same graphics");
            Assertions.assertArrayEquals(form.state, resaved.state, "the loaded script saves the same state");
            Assertions.assertNotNull(settings.getArt(ScrConsoleArt.CONSOLE));
            Assertions.assertSame(settings.getArt(ScrConsoleArt.CONSOLE), settings.getArt(ScrConsoleArt.CONSOLE_RIGHT), "one picture for both files");
            Assertions.assertNotNull(settings.getArt(ScrConsoleArt.CONSOLE_TIME));
            Assertions.assertNotSame(settings.getArt(ScrConsoleArt.CONSOLE), settings.getArt(ScrConsoleArt.CONSOLE_TIME));
            Assertions.assertNull(settings.getArt(ScrConsoleArt.CONSOLE_LEFT));
        }
    }

    @Test
    void read_save_form_should_restore_the_unit_stats() throws IOException {
        Game savedGame = TestGameUtils.createGame();
        Game loadedGame = TestGameUtils.createGame();
        Unit savedUnit = createUnit(savedGame);
        Unit loadedUnit = createUnit(loadedGame);

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SCRIPT, ScriptGameScenario.createGraphicsResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SCRIPT, ScriptGameScenario.createGraphicsResources())) {
            ScriptUnitStats stats = saved.getScript().getGame().getUnitStats();

            stats.setWeaponRangeBonus(savedUnit, RANGE_BONUS);
            stats.setSpeedPercent(savedUnit, SPEED_PERCENT);
            stats.setMaximumHitPoints(savedUnit, MAXIMUM_HIT_POINTS);

            load(save(savedGame, saved.getScript()), loadedGame, loaded.getScript());

            ScriptUnitStats loadedStats = loaded.getScript().getGame().getUnitStats();

            Assertions.assertEquals(RANGE_BONUS, loadedStats.getWeaponRangeBonus(loadedUnit));
            Assertions.assertEquals(SPEED_PERCENT, loadedStats.getSpeedPercent(loadedUnit));
            Assertions.assertEquals(MAXIMUM_HIT_POINTS, loadedStats.getMaximumHitPoints(loadedUnit));
        }
    }

    @Test
    void replay_saved_graphics_should_reject_a_count_larger_than_the_saved_bytes() throws IOException {
        Game savedGame = TestGameUtils.createGame();
        Game loadedGame = TestGameUtils.createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SHEET_SCRIPT, createSheetResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SHEET_SCRIPT, createSheetResources())) {
            saved.getScript().start();

            byte[] graphics = save(savedGame, saved.getScript()).graphics;

            // The count of the sheet's layout arguments follows its name.
            ByteBuffer.wrap(graphics).putInt(findNameEnd(graphics, SHEET_NAME), Integer.MAX_VALUE);

            try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(graphics))) {
                IOException failure = Assertions.assertThrows(IOException.class, () -> loaded.getScript().replaySavedGraphics(input));

                Assertions.assertEquals(Exceptions.format("The saved graphics log holds the count {0}.", Integer.MAX_VALUE), failure.getMessage());
            }
        }
    }

    @Test
    void the_saved_graphics_are_replayed_only_into_a_map_script_without_graphics() throws IOException {
        Game savedGame = TestGameUtils.createGame();
        Game loadedGame = TestGameUtils.createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SCRIPT, ScriptGameScenario.createGraphicsResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SCRIPT, ScriptGameScenario.createGraphicsResources())) {
            saved.getScript().start();
            saved.runFrames(0, SAVE_FRAME);
            loaded.getScript().start();
            loaded.runFrames(0, SAVE_FRAME);

            SavedForm form = save(savedGame, saved.getScript());

            Assertions.assertThrows(IllegalStateException.class, () -> load(form, loadedGame, loaded.getScript()));
        }
    }
}
