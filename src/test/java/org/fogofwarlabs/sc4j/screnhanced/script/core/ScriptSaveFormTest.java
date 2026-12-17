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
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ConsoleSettings;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageFileScenario;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageGraphics;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptMapScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptRuntime;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Tests the save form of the game binding ({@link ScriptGame#writeSaveForm}, {@link ScriptGame#writeSavedGraphics}) through its runtime: a runtime
 * created again from the script, given the saved graphics and the saved state, runs on as the saved runtime does and saves the same bytes again,
 * and saved graphics whose counts exceed their bytes are refused.
 */
final class ScriptSaveFormTest {
    private static final int MAP_TILE_SIZE = 4;
    private static final int MAP_TILESET = 0;

    private static final @NotNull String GRP_NAME = "units/marine.grp";
    private static final @NotNull String HD_ANIM_NAME = "units/marine.anim";
    private static final @NotNull String HD2_ANIM_NAME = "units/marine-hd2.anim";

    private static final int REPLACED_IMAGE_TYPE = 239;

    private static final @NotNull String FIRST_SOUND_NAME = "sounds/first.wav";
    private static final @NotNull String SECOND_SOUND_NAME = "sounds/second.wav";
    /**
     * The script of the sound file test: it takes two sound handles and plays them in the other order, so the sound ids of the files differ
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
     * The script of the malformed graphics test: it takes a sheet handle, whose log entry holds the count of its layout arguments.
     */
    private static final @NotNull String SHEET_SCRIPT = """
                                                        var tree = game.map.resources.getSheet('art/tree.png', {frameWidth: 16, frameHeight: 32});
                                                        """;

    private static final int SAVE_FRAME = 6;
    private static final int CONTINUE_FRAMES = 6;

    /**
     * The script: shared code keeps counters, objects, arrays, closures and draws from the script RNG, takes graphics handles while it runs and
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
     * The game of a runtime's save form, which the state snapshot of a saved game reads and writes.
     */
    private static final class SaveFormSubject implements SnapshotSubject {
        private final @NotNull Game game;
        private final @NotNull ScriptRuntime runtime;

        private SaveFormSubject(@NotNull Game game, @NotNull ScriptRuntime runtime) {
            this.game    = game;
            this.runtime = runtime;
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
            this.runtime.writeSaveForm(writer);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.runtime.readSaveForm(reader);
        }

        @Override
        public long computeStateHash() {
            StateHash hash = new StateHash();

            this.runtime.contributeStateHash(hash, StateScope.SHARED);

            return hash.getValue();
        }
    }

    /**
     * The saved graphics and the saved state of a runtime.
     */
    private static final class SavedForm {
        private final byte @NotNull [] graphics;
        private final byte @NotNull [] state;

        private SavedForm(byte @NotNull [] graphics, byte @NotNull [] state) {
            this.graphics = graphics;
            this.state    = state;
        }
    }

    private static @NotNull Game createGame() {
        return Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, MAP_TILESET, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);
    }

    /**
     * Creates the resources of a GRP, an HD anim and an HD2 anim.
     */
    private static @NotNull ScriptResources createResources() throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();

        files.put(GRP_NAME, ImageFileScenario.createGrp(0));
        files.put(HD_ANIM_NAME, ImageFileScenario.createAnim(ImageFileScenario.HD_SCALE));
        files.put(HD2_ANIM_NAME, ImageFileScenario.createAnim(ImageFileScenario.HD2_SCALE));

        return ScriptMapScenario.createResources(files);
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

    private static @NotNull SavedForm save(@NotNull Game game, @NotNull ScriptRuntime runtime) throws IOException {
        ByteArrayOutputStream graphics = new ByteArrayOutputStream();
        ByteArrayOutputStream state = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(graphics)) {
            runtime.writeSavedGraphics(output);
        }

        try (DataOutputStream output = new DataOutputStream(state)) {
            StateSnapshot.capture(new SaveFormSubject(game, runtime)).write(output);
        }

        return new SavedForm(graphics.toByteArray(), state.toByteArray());
    }

    private static void load(@NotNull SavedForm saved, @NotNull Game game, @NotNull ScriptRuntime runtime) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(saved.graphics))) {
            runtime.replaySavedGraphics(input);

            Assertions.assertEquals(-1, input.read(), "the replay reads all saved graphics");
        }

        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(saved.state))) {
            StateSnapshot.read(input).restore(new SaveFormSubject(game, runtime));
        }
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
    void a_runtime_loaded_from_the_save_form_runs_on_as_the_saved_one() throws IOException {
        Game savedGame = createGame();
        Game loadedGame = createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SCRIPT, createResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SCRIPT, createResources())) {
            ScriptRuntime savedRuntime = saved.getRuntime();
            ScriptRuntime loadedRuntime = loaded.getRuntime();

            savedRuntime.start();
            runFrames(savedRuntime, 0, SAVE_FRAME);

            SavedForm form = save(savedGame, savedRuntime);
            int captured = saved.getInfoMessages().size();

            runFrames(savedRuntime, SAVE_FRAME, CONTINUE_FRAMES);

            List<String> straight = takeMessages(saved, captured);
            SavedForm straightEnd = save(savedGame, savedRuntime);

            load(form, loadedGame, loadedRuntime);

            SavedForm resaved = save(loadedGame, loadedRuntime);

            Assertions.assertArrayEquals(form.graphics, resaved.graphics, "the loaded runtime saves the same graphics");
            Assertions.assertArrayEquals(form.state, resaved.state, "the loaded runtime saves the same state");

            ImageGraphics replaced = loadedRuntime.getImageReplacements().findImageGraphics(REPLACED_IMAGE_TYPE);

            Assertions.assertNotNull(replaced, "the loaded runtime keeps the replacement");
            Assertions.assertNotNull(replaced.getGrp());
            Assertions.assertEquals(GRP_NAME, replaced.getGrp().getName());
            Assertions.assertNotNull(replaced.getHd2Anim());
            Assertions.assertEquals(HD2_ANIM_NAME, replaced.getHd2Anim().getName());

            int restored = loaded.getInfoMessages().size();

            runFrames(loadedRuntime, SAVE_FRAME, CONTINUE_FRAMES);

            Assertions.assertEquals(straight, takeMessages(loaded, restored), loaded.getLines()::toString);
            Assertions.assertTrue(straight.getLast().startsWith("12 "), straight::toString);
            Assertions.assertNull(loadedRuntime.getImageReplacements().findImageGraphics(REPLACED_IMAGE_TYPE), "the script restored the image");

            SavedForm loadedEnd = save(loadedGame, loadedRuntime);

            Assertions.assertArrayEquals(straightEnd.graphics, loadedEnd.graphics, "the runs end with the same graphics");
            Assertions.assertArrayEquals(straightEnd.state, loadedEnd.state, "the runs end in the same state");
        }
    }

    @Test
    void the_played_sound_files_keep_their_sound_ids_in_a_loaded_runtime() throws IOException {
        Game savedGame = createGame();
        Game loadedGame = createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SOUND_SCRIPT, createSoundResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SOUND_SCRIPT, createSoundResources())) {
            ScriptRuntime savedRuntime = saved.getRuntime();
            ScriptRuntime loadedRuntime = loaded.getRuntime();

            savedRuntime.start();
            runFrames(savedRuntime, 0, SAVE_FRAME);

            SavedForm form = save(savedGame, savedRuntime);

            load(form, loadedGame, loadedRuntime);

            SavedForm resaved = save(loadedGame, loadedRuntime);

            Assertions.assertArrayEquals(form.graphics, resaved.graphics, "the loaded runtime saves the same graphics");
            Assertions.assertArrayEquals(form.state, resaved.state, "the loaded runtime saves the same state");

            for (int soundId = SfxdataDat.SOUND_COUNT; soundId <= SfxdataDat.SOUND_COUNT + 2; soundId++) {
                Assertions.assertArrayEquals(savedRuntime.findSoundFile(soundId), loadedRuntime.findSoundFile(soundId), "sound id " + soundId);
            }

            byte[] firstPlayed = loadedRuntime.findSoundFile(SfxdataDat.SOUND_COUNT);
            byte[] secondPlayed = loadedRuntime.findSoundFile(SfxdataDat.SOUND_COUNT + 1);

            Assertions.assertNotNull(firstPlayed);
            Assertions.assertFalse(Arrays.equals(firstPlayed, secondPlayed), "the two files take two sound ids");
            Assertions.assertNull(loadedRuntime.findSoundFile(SfxdataDat.SOUND_COUNT + 2));
        }
    }

    @Test
    void the_console_pictures_keep_their_files_and_their_sharing_in_a_loaded_runtime() throws IOException {
        Game savedGame = createGame();
        Game loadedGame = createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, CONSOLE_SCRIPT, createConsoleResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, CONSOLE_SCRIPT, createConsoleResources())) {
            ScriptRuntime savedRuntime = saved.getRuntime();
            ScriptRuntime loadedRuntime = loaded.getRuntime();

            savedRuntime.start();
            runFrames(savedRuntime, 0, SAVE_FRAME);

            SavedForm form = save(savedGame, savedRuntime);

            load(form, loadedGame, loadedRuntime);

            SavedForm resaved = save(loadedGame, loadedRuntime);
            ConsoleSettings settings = loadedRuntime.getConsoleSettings();

            Assertions.assertArrayEquals(form.graphics, resaved.graphics, "the loaded runtime saves the same graphics");
            Assertions.assertArrayEquals(form.state, resaved.state, "the loaded runtime saves the same state");
            Assertions.assertNotNull(settings.getArt(ScrConsoleArt.CONSOLE));
            Assertions.assertSame(settings.getArt(ScrConsoleArt.CONSOLE), settings.getArt(ScrConsoleArt.CONSOLE_RIGHT), "one picture for both files");
            Assertions.assertNotNull(settings.getArt(ScrConsoleArt.CONSOLE_TIME));
            Assertions.assertNotSame(settings.getArt(ScrConsoleArt.CONSOLE), settings.getArt(ScrConsoleArt.CONSOLE_TIME));
            Assertions.assertNull(settings.getArt(ScrConsoleArt.CONSOLE_LEFT));
        }
    }

    @Test
    void replay_saved_graphics_should_reject_a_count_larger_than_the_saved_bytes() throws IOException {
        Game savedGame = createGame();
        Game loadedGame = createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SHEET_SCRIPT, createSheetResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SHEET_SCRIPT, createSheetResources())) {
            saved.getRuntime().start();

            byte[] graphics = save(savedGame, saved.getRuntime()).graphics;

            // The count of the sheet's layout arguments follows its name.
            ByteBuffer.wrap(graphics).putInt(findNameEnd(graphics, SHEET_NAME), Integer.MAX_VALUE);

            try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(graphics))) {
                IOException failure = Assertions.assertThrows(IOException.class, () -> loaded.getRuntime().replaySavedGraphics(input));

                Assertions.assertEquals(Exceptions.format("The saved graphics log holds the count {0}.", Integer.MAX_VALUE), failure.getMessage());
            }
        }
    }

    @Test
    void the_saved_graphics_are_replayed_only_into_a_runtime_without_graphics() throws IOException {
        Game savedGame = createGame();
        Game loadedGame = createGame();

        try (ScriptGameScenario saved = new ScriptGameScenario(savedGame, SCRIPT, createResources());
             ScriptGameScenario loaded = new ScriptGameScenario(loadedGame, SCRIPT, createResources())) {
            saved.getRuntime().start();
            runFrames(saved.getRuntime(), 0, SAVE_FRAME);
            loaded.getRuntime().start();
            runFrames(loaded.getRuntime(), 0, SAVE_FRAME);

            SavedForm form = save(savedGame, saved.getRuntime());

            Assertions.assertThrows(IllegalStateException.class, () -> load(form, loadedGame, loaded.getRuntime()));
        }
    }
}
