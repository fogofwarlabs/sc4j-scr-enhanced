package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameContext;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpritePool;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.LockstepMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageFileScenario;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageGraphics;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageReplacements;
import org.fogofwarlabs.sc4j.screnhanced.save.ExtendedSaveLayout;
import org.fogofwarlabs.sc4j.screnhanced.script.inspector.ScriptGameInspector;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Tests the hooks, decisions, local code and channels of a map script that {@link ScriptSimulationPlugin} runs in live games and replays, and
 * the saved games of script maps.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScriptSimulationPluginTest {
    /**
     * Defines {@code spawn()}, which creates a Marine of the human player a little toward the map center from the human's Command Center and,
     * unless {@code withoutZergling} is set, a Zergling of the computer player next to the Marine; {@code onFrame} calls it once the
     * Command Center exists, then {@code afterSpawn(frame)} if the script has it.
     */
    private static final @NotNull String SPAWN_SCRIPT = """
                                                        var human, computer, marine, zergling, spawnFrame, withoutZergling;
                                                        function spawn() {
                                                            human = game.players.getHumans()[0];
                                                            computer = game.units.findOne({type: UnitType.ZergHatchery}).getOwner();
                                                            var commandCenter = game.units.findOne({type: UnitType.TerranCommandCenter, owner: human});
                                                            var directionX = commandCenter.getX() < game.map.getWidth() / 2 ? 1 : -1;
                                                            var directionY = commandCenter.getY() < game.map.getHeight() / 2 ? 1 : -1;
                                                            marine = game.units.create(UnitType.TerranMarine, human,
                                                                                     Position.of(commandCenter.getX() + 160 * directionX, commandCenter.getY() + 160 * directionY));
                                                            if (!withoutZergling) {
                                                                zergling = game.units.create(UnitType.ZergZergling, computer, Position.of(marine.getX() + 48 * directionX, marine.getY()));
                                                            }
                                                        }
                                                        function onFrame(frame) {
                                                            if (spawnFrame === undefined && game.units.findOne({type: UnitType.TerranCommandCenter}) !== null) {
                                                                spawnFrame = frame;
                                                                spawn();
                                                            }
                                                            if (spawnFrame !== undefined && typeof afterSpawn === 'function') {
                                                                afterSpawn(frame);
                                                            }
                                                        }
                                                        """;

    private static final int FIGHT_FRAMES = 400;

    /**
     * The frame sets the replacement test gives a Marine, and the frames it plays after the Marine's death.
     */
    private static final int REPLACED_FRAME_SETS = 3;
    private static final int REMAINS_FRAMES = 40;

    /**
     * The human peers, the seed and the frames of the game of several peers.
     */
    private static final int PEERS = 2;
    private static final int LOCKSTEP_SEED = 0x2F6A11;
    private static final int LOCKSTEP_FRAMES = 60;

    private static final int KEY_Q = 0x51;
    private static final int KEY_W = 0x57;

    /**
     * The {@code stat_txt} string that {@code onLocalFrame} writes what it reads to.
     */
    private static final int LOCAL_TEXT = 1000;

    /**
     * The frames the selection test runs before the start units are in place, and the slot of the human player.
     */
    private static final int START_FRAMES = 8;
    private static final int HUMAN = 0;

    /**
     * The switches the channel test reads: the 32 bits of the digest of the handler calls, then one switch per call.
     */
    private static final int CHANNEL_SWITCHES = 36;

    /**
     * The switches the pause test script sets when its third paused frame resumes the game and when the game runs again, the frame it runs again
     * at, and the most frames the test waits for that.
     */
    private static final int PAUSED_SWITCH = 1;
    private static final int RESUMED_SWITCH = 2;
    private static final int PAUSE_RESUMED_FRAME = 4;
    private static final int PAUSE_FRAMES = 20;

    /**
     * The most frames the terrain test waits for its report, and the frames it plays after the report.
     */
    private static final int TERRAIN_FRAMES = 60;
    private static final int TERRAIN_AFTER_FRAMES = 40;

    /**
     * The switch the terrain test script sets when the changed tiles moved the Marine.
     */
    private static final int TERRAIN_SWITCH = 3;

    /**
     * The switch the save hook test script sets when it receives the save event.
     */
    private static final int SAVE_SWITCH = 4;

    /**
     * The frames a saved game plays before its save, the frames the saved and the loaded game play after it, and the frame of those before which
     * the loaded game of the replay test is saved again.
     */
    private static final int SAVE_FRAMES = 30;
    private static final int CONTINUE_FRAMES = 30;
    private static final int RESAVE_FRAME = 10;

    /**
     * The image type whose graphics the saved game test script replaces.
     */
    private static final int SAVED_IMAGE_TYPE = 239;
    /**
     * The tokens at the start of a print of the saved game test script that its own state gives: the prefix, its frame count, the frame, the
     * drawn number, the total, the history length, the counter and the stats of the worker.
     */
    private static final int SCRIPT_VALUE_COUNT = 8;

    /**
     * The script of the saved game tests: shared code keeps counters, a closure, the script RNG, the units it saw created, an image
     * replacement with a resource GRP, a worker with stats of its own and a removed unit, and prints its state every frame.
     */
    private static final @NotNull String SAVED_SCRIPT = """
                                                        var frames = 0;
                                                        var total = 0;
                                                        var history = [];
                                                        var units = [];
                                                        var grp = null;
                                                        var worker = null;
                                                        var removed = null;
                                                        function makeCounter(step) {
                                                            var value = 0;
                                                            return function () {
                                                                value += step;
                                                                return value;
                                                            };
                                                        }
                                                        var counter = makeCounter(7);
                                                        function onUnitCreated(event) {
                                                            units.push(event.getUnit());
                                                        }
                                                        function onFrame(frame) {
                                                            frames++;
                                                            var drawn = random.nextInt(1000);
                                                            total += drawn;
                                                            history.push(drawn);
                                                            if (frames === 5) {
                                                                grp = game.map.resources.getGrp('units/marine.grp');
                                                                display.images.replace(ImageType.get(239), {sd: grp});
                                                                worker = game.units.findOne({type: UnitType.TerranSCV});
                                                                worker.setMaxHp(200);
                                                                worker.setSpeedPercent(150);
                                                                worker.setWeaponRangeBonus(32);
                                                                removed = game.units.create(UnitType.TerranMarine, worker.getOwner(), worker.getPosition());
                                                                removed.remove();
                                                            }
                                                            var alive = units.filter(function (unit) { return unit.exists(); }).length;
                                                            var stats = worker === null ? 'none' : [worker.exists(), worker.getMaxHp(), worker.getSpeedPercent(), worker.getWeaponRangeBonus(),
                                                                                                    removed.exists()].join(':');
                                                            game.print('ES ' + frames + ' ' + frame + ' ' + drawn + ' ' + total + ' ' + history.length + ' ' + counter() + ' ' +
                                                                       stats + ' ' + units.length + ' ' + alive + ' ' + (grp === null ? 'none' : grp.getId() + ':' + grp.getName()));
                                                        }
                                                        """;

    /**
     * The script of the replay test of a loaded game: it sums drawn numbers every frame, sets a switch from the sum, and prints the sum and the
     * frame of each save event it receives. After a save it adds larger steps and sets a switch ({@link #SAVE_SWITCH}).
     */
    private static final @NotNull String SAVE_HOOK_SCRIPT = """
                                                            var total = 0;
                                                            var step = 1;
                                                            function onGameSaved(event) {
                                                                step += 10;
                                                                game.switches.set(4, true);
                                                                game.print('ES saved ' + event.getFrame());
                                                            }
                                                            function onFrame(frame) {
                                                                total += step * random.nextInt(1000);
                                                                game.switches.set(1, total % 2 === 1);
                                                                game.print('ES total ' + frame + ' ' + total);
                                                            }
                                                            """;

    /**
     * The sheets and the tile picture of the restore test, and their colour.
     */
    private static final int TREE_FRAME_WIDTH = 16;
    private static final int TREE_FRAME_HEIGHT = 32;
    private static final int TREE_FRAMES = 2;
    private static final int BOLT_SIZE = 8;
    private static final int TILE_PICTURE_SIDE = 32;
    private static final int OPAQUE_GREEN = 0xFF20A040;
    /**
     * The image types whose graphics the restore test script replaces with a sheet in its own order and in other frame sets.
     */
    private static final int OWN_ORDER_IMAGE_TYPE = 239;
    private static final int FRAME_SET_IMAGE_TYPE = 240;
    /**
     * The fog brightness of visible tiles, the unit colour and the minimap colour of player {@code 0} and the cheat flag the restore test script
     * sets in {@code onStart}.
     */
    private static final int RESTORED_FOG_BRIGHTNESS = 20;
    private static final int RESTORED_UNIT_COLOR = 111;
    private static final int RESTORED_MINIMAP_COLOR = 112;
    private static final int RESTORED_CHEAT_FLAG = GameCheats.UNIDENTIFIED_CHEAT;

    /**
     * The script of the restore test: it registers image, sprite and flingy types of sheets, gives a tile a picture, and in {@code onStart}
     * raises the Marine's hit points, creates an effect of its sprite type, replaces image graphics with a sheet and the console art with a
     * picture, sets the fog brightness, a unit colour and the minimap colour of player {@code 0} and a cheat flag. Every fourth frame it creates
     * a bullet of its flingy type and holds it. It prints its frame count, the frame, a drawn number, the ids of its types, the Marine's hit
     * points, the bullets it created, the generation of the last one and whether the effect exists.
     */
    private static final @NotNull String RESTORED_SCRIPT = """
                                                           var tree = game.map.resources.getSheet('art/tree.png', {frameWidth: 16, frameHeight: 32});
                                                           var treeImage = ImageType.create({sheet: tree, name: 'Tree', animation: {frameSets: [0, 1], frameTime: 4}});
                                                           var treeSprite = SpriteType.create({image: treeImage, name: 'Tree'});
                                                           var bolt = ImageType.create({sheet: game.map.resources.getSheet('art/bolt.png', {frameWidth: 8, frameHeight: 8}),
                                                                                        script: ImageScript.Projectile});
                                                           var boltFlingy = FlingyType.create({sprite: SpriteType.create({image: bolt}), topSpeed: 2560, acceleration: 1000});
                                                           game.map.terrain.replaceTileImage(game.map.terrain.getTile(0, 0), game.map.resources.getImage('tiles/wall.png'));
                                                           var frames = 0;
                                                           var marine = null;
                                                           var effect = null;
                                                           var bullets = 0;
                                                           var generation = 0;
                                                           function onStart() {
                                                               var human = game.players.getHumans()[0];
                                                               var commandCenter = game.units.findOne({type: UnitType.TerranCommandCenter, owner: human});
                                                               UnitType.TerranMarine.setMaxHp(60);
                                                               marine = game.units.create(UnitType.TerranMarine, human, commandCenter.getPosition());
                                                               effect = game.createEffect(treeSprite, Position.of(commandCenter.getX() + 96, commandCenter.getY()));
                                                               display.images.replace(ImageType.get(239), {sheet: tree});
                                                               display.images.replace(ImageType.get(240), {sheet: tree, frameSets: [1, 0]});
                                                               display.console.replaceImage(ConsoleImage.Console, game.map.resources.getImage('ui/console.png'));
                                                               core.vision.setFogBrightness(20);
                                                               core.player.setUnitColor(0, 0, 111);
                                                               core.player.setMinimapColor(0, 112);
                                                               core.game.setCheatFlags(core.game.getCheatFlags() | 0x100000);
                                                           }
                                                           function onFrame(frame) {
                                                               frames++;
                                                               var drawn = random.nextInt(1000);
                                                               if (frames % 4 === 0 && marine !== null && marine.exists()) {
                                                                   var bullet = game.createBullet(WeaponType.get(0), marine, marine.getPosition(),
                                                                                                  {target: Position.of(marine.getX() + 32, marine.getY()), flingy: boltFlingy});
                                                                   if (bullet !== null) {
                                                                       core.bullet.setHeld(bullet.getId(), true);
                                                                       bullets++;
                                                                       generation = core.bullet.getGeneration(bullet.getId());
                                                                   }
                                                               }
                                                               game.print('ES ' + frames + ' ' + frame + ' ' + drawn + ' ' + treeImage.getId() + ' ' + boltFlingy.getId() + ' ' +
                                                                          UnitType.TerranMarine.getMaxHp() + ' ' + bullets + ' ' + generation + ' ' + (effect !== null && effect.exists()));
                                                           }
                                                           """;

    /**
     * The script of the screen pixel test: shared code shows a rectangle of classic screen pixels, and local code shows one more pixel beside it.
     */
    private static final @NotNull String SCREEN_PIXEL_SCRIPT = """
                                                               function onStart() {
                                                                   core.screen.fillPixels(10, 0, 3, 2, 5);
                                                               }
                                                               function onLocalFrame(frame) {
                                                                   core.screen.setPixel(13, 0, 7);
                                                               }
                                                               """;

    /**
     * Counts the images of the game's sprites that draw nothing ({@link ImageGraphics#HIDDEN}).
     */
    private static int countHidden(@NotNull Game game, @NotNull ImageReplacements replacements) {
        SpritePool sprites = game.getSpriteSystem().requireSpritePool();
        int count = 0;

        for (int slot = 0; slot < sprites.getCapacity(); slot++) {
            if (!sprites.isAllocated(slot)) {
                continue;
            }

            for (SpriteImage image : sprites.getSprite(slot).getImages()) {
                if (replacements.findGraphics(image) == ImageGraphics.HIDDEN) {
                    count++;
                }
            }
        }

        return count;
    }

    /**
     * Takes the tokens of each print of the saved game test script that its own state gives ({@link #SCRIPT_VALUE_COUNT}).
     */
    private static @NotNull List<String> takeScriptValues(@NotNull List<String> prints) {
        List<String> values = new ArrayList<>();

        for (String print : prints) {
            values.add(String.join(" ", Arrays.asList(print.split(" ")).subList(0, SCRIPT_VALUE_COUNT)));
        }

        return values;
    }

    /**
     * Finds which console art files the console settings of a script plugin draw a picture for, in {@link ScrConsoleArt} order.
     */
    private static @NotNull List<Boolean> findReplacedConsoleArts(@NotNull ScriptSimulationPlugin plugin) {
        List<Boolean> replaced = new ArrayList<>();

        for (ScrConsoleArt art : ScrConsoleArt.values()) {
            replaced.add(plugin.getConsoleSettings().getArt(art) != null);
        }

        return replaced;
    }

    /**
     * Describes the pixels a game shows over its screen.
     *
     * @return the offset and the palette index of each shown pixel, in offset order
     */
    private static @NotNull List<String> describeScreenPixels(@NotNull Game game) {
        List<String> pixels = new ArrayList<>();

        for (ScrOverlayPlugin plugin : game.getGamePlugins().getOverlayPlugins()) {
            ScrScreenOverlay overlay = plugin.findScreenOverlay();

            for (int offset = 0; overlay != null && offset < overlay.getWidth() * overlay.getHeight(); offset++) {
                if (overlay.isShown(offset)) {
                    pixels.add(offset + ":" + overlay.getPixel(offset));
                }
            }
        }

        return pixels;
    }

    private static @NotNull ScriptInputPlugin findInputPlugin(@NotNull Game game) {
        for (ScrGamePlugin plugin : game.getGamePlugins().getPlugins()) {
            if (plugin instanceof ScriptInputPlugin inputPlugin) {
                return inputPlugin;
            }
        }

        return Assertions.fail("The game has no script input plugin.");
    }

    private static @NotNull String readSwitches(@NotNull Game game) {
        ScrTriggerContext context = game.getTriggerContext();
        StringBuilder switches = new StringBuilder();

        Assertions.assertNotNull(context);

        for (int index = 0; index < CHANNEL_SWITCHES; index++) {
            switches.append(context.isSwitchSet(index) ? '1' : '0');
        }

        return switches.toString();
    }


    private final @NotNull List<Game> openGames;

    /**
     * Creates a {@link ScriptSimulationPluginTest} instance without open games.
     */
    ScriptSimulationPluginTest() {
        this.openGames = new ArrayList<>();
    }

    /**
     * Closes the simulation plugins of the games the test played apart from its scenario.
     */
    @AfterEach
    void closeOpenGames() {
        for (Game game : this.openGames) {
            ScriptMapGameScenario.closePlugins(game);
        }
    }

    /**
     * Plays a replay up to a frame; the game's simulation plugins close after the test.
     *
     * @return the game of the replay at the frame
     */
    private @NotNull Game playReplay(@NotNull InstallationTestResources resources, byte @NotNull [] replay, int frames) throws IOException {
        ReplayRuntime playback = RunningGameScenario.createRuntime(ReplayFile.parse(replay), resources.getGameData());
        Game game = playback.getGame();

        this.openGames.add(game);

        playback.start(0);

        while (game.getCurrentFrame() < frames) {
            Assertions.assertTrue(playback.step(0));
        }

        return game;
    }


    @Test
    void a_map_script_starts_runs_its_frames_and_receives_the_start_units(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, """
                                                                                                                var frames = [];
                                                                                                                var commandCenter = null;
                                                                                                                function onStart() {
                                                                                                                    frames.push('start ' + game.getFrame());
                                                                                                                }
                                                                                                                function onUnitCreated(event) {
                                                                                                                    if (event.getUnitType() === UnitType.TerranCommandCenter) {
                                                                                                                        commandCenter = event;
                                                                                                                    }
                                                                                                                }
                                                                                                                function onFrame(frame) {
                                                                                                                    frames.push(frame);
                                                                                                                    if (frames.length === 4) {
                                                                                                                        var unit = commandCenter.getUnit();
                                                                                                                        game.print('ES frames ' + frames.join(' ') + ', center ' + (unit === game.units.findOne({type: UnitType.TerranCommandCenter})) +
                                                                                                                                   ' ' + unit.exists() + ' ' + commandCenter.getOwner().isHuman() + ' ' + commandCenter.getFrame());
                                                                                                                    }
                                                                                                                }
                                                                                                                """)) {
            scenario.stepFrames(4);

            ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(scenario.getGame());

            Assertions.assertNotNull(plugin);

            MapScript script = plugin.getScript();

            Assertions.assertFalse(script.isStopped());
            Assertions.assertTrue(scenario.getGame().isSaveAllowed(), "a started script game can be saved");
            Assertions.assertEquals(List.of("frames start 1 1 2 3, center true true true 0"), scenario.getPrints());
        }
    }

    @Test
    void a_paused_game_runs_the_frame_hook_until_the_script_resumes_it_live_and_in_the_replay(@NotNull InstallationTestResources resources,
                                                                                              @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, """
                                                                                                                var paused = 0;
                                                                                                                var pausedFrame = -1;
                                                                                                                var reported = false;
                                                                                                                function onFrame(frame) {
                                                                                                                    if (frame === 3 && pausedFrame < 0 && !game.isPaused()) {
                                                                                                                        game.pause();
                                                                                                                    }
                                                                                                                    if (game.isPaused()) {
                                                                                                                        paused++;
                                                                                                                        if (pausedFrame < 0) {
                                                                                                                            pausedFrame = frame;
                                                                                                                        }
                                                                                                                        if (paused === 3) {
                                                                                                                            game.switches.set(1, true);
                                                                                                                            game.resume();
                                                                                                                        }
                                                                                                                    } else if (paused > 0 && !reported) {
                                                                                                                        reported = true;
                                                                                                                        game.switches.set(2, true);
                                                                                                                        game.print('ES paused ' + paused + ' at ' + pausedFrame + ', now ' + frame);
                                                                                                                    }
                                                                                                                }
                                                                                                                """)) {
            scenario.stepUntilPrinted("paused", PAUSE_FRAMES);

            Game live = scenario.getGame();

            Assertions.assertEquals(List.of("paused 3 at 3, now 4"), scenario.getPrints(), "the frame hook runs at every trigger step of the pause");
            Assertions.assertEquals(PAUSE_RESUMED_FRAME, live.getCurrentFrame());

            Game game = this.playReplay(resources, scenario.writeReplay(), PAUSE_RESUMED_FRAME);
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);
            Assertions.assertTrue(triggers.isSwitchSet(PAUSED_SWITCH), "the replay pauses and runs the paused frames");
            Assertions.assertTrue(triggers.isSwitchSet(RESUMED_SWITCH));
            Assertions.assertEquals(0, triggers.getPhaseGate());
        }
    }

    @Test
    void terrain_changes_apply_at_the_frame_start_live_and_in_the_replay(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               withoutZergling = true;
                                                                                                                               var blocked, changeFrame, tileX, tileY;
                                                                                                                               function findBlocked() {
                                                                                                                                   for (var y = 0; y < game.map.getTileHeight(); y++) {
                                                                                                                                       for (var x = 0; x < game.map.getTileWidth(); x++) {
                                                                                                                                           var tile = game.map.terrain.getTile(x, y);
                                                                                                                                           if (!tile.isWalkable() && !tile.isPartiallyWalkable() && !tile.hasCreep()) {
                                                                                                                                               return tile;
                                                                                                                                           }
                                                                                                                                       }
                                                                                                                                   }
                                                                                                                                   return null;
                                                                                                                               }
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (changeFrame === undefined && frame >= spawnFrame + 4) {
                                                                                                                                       changeFrame = frame;
                                                                                                                                       blocked = findBlocked();
                                                                                                                                       tileX = Math.floor(marine.getX() / 32);
                                                                                                                                       tileY = Math.floor(marine.getY() / 32);
                                                                                                                                       for (var dy = -1; dy <= 1; dy++) {
                                                                                                                                           for (var dx = -1; dx <= 1; dx++) {
                                                                                                                                               game.map.terrain.setTile(tileX + dx, tileY + dy, blocked);
                                                                                                                                           }
                                                                                                                                       }
                                                                                                                                   } else if (changeFrame !== undefined && frame === changeFrame + 1) {
                                                                                                                                       var moved = Math.floor(marine.getX() / 32) !== tileX || Math.floor(marine.getY() / 32) !== tileY;
                                                                                                                                       game.switches.set(3, moved && game.map.terrain.getTile(tileX, tileY) === blocked);
                                                                                                                                       game.print('ES terrain ' + moved + ' ' + (game.map.terrain.getTile(tileX, tileY) === blocked) + ' ' +
                                                                                                                                                  core.terrain.isTileWalkable(core.terrain.getTile(tileX, tileY)));
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("terrain", TERRAIN_FRAMES);
            scenario.stepFrames(TERRAIN_AFTER_FRAMES);

            Game live = scenario.getGame();

            Assertions.assertEquals(List.of("terrain true true false"), scenario.getPrints(), "the changed tiles move the Marine at the frame start");

            Game replayed = this.playReplay(resources, scenario.writeReplay(), live.getCurrentFrame());
            ScrTriggerContext triggers = replayed.getTriggerContext();

            Assertions.assertNotNull(triggers);
            Assertions.assertTrue(triggers.isSwitchSet(TERRAIN_SWITCH), "the replay moves the Marine at the same frame");

            for (int tileIndex = 0; tileIndex < live.getMap().getTileCount(); tileIndex++) {
                Assertions.assertEquals(live.getMap().getTerrainTileId(tileIndex), replayed.getMap().getTerrainTileId(tileIndex));
            }
        }
    }

    @Test
    void on_unit_died_receives_the_killer_and_the_weapon(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               var victim;
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame) {
                                                                                                                                       zergling.setHp(1);
                                                                                                                                       victim = game.units.create(UnitType.TerranMarine, human, marine.getPosition());
                                                                                                                                       victim.kill();
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function onUnitDied(event) {
                                                                                                                                   if (event.getUnit() === zergling) {
                                                                                                                                       game.print('ES zergling ' + (event.getKiller() === marine) + ' ' + (event.getKillerPlayer() === human) + ' ' +
                                                                                                                                                  event.getWeapon() + ' ' + event.getUnitType() + ' ' + (event.getOwner() === computer) + ' ' +
                                                                                                                                                  event.getUnit().exists());
                                                                                                                                   }
                                                                                                                                   if (event.getUnit() === victim) {
                                                                                                                                       game.print('ES victim ' + event.getKiller() + ' ' + event.getKillerPlayer() + ' ' + event.getWeapon() + ' ' +
                                                                                                                                                  victim.exists());
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("zergling", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("victim null null null false", "zergling true true Gauss Rifle Zerg Zergling true false"),
                                    scenario.getPrints());
        }
    }

    @Test
    void a_kill_with_a_source_names_the_killer_in_on_unit_died(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               var victim;
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame) {
                                                                                                                                       victim = game.units.create(UnitType.ZergZergling, computer, marine.getPosition());
                                                                                                                                       zergling.kill(marine);
                                                                                                                                       victim.damage(victim.getHp(), human);
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function onUnitDied(event) {
                                                                                                                                   if (event.getUnit() === zergling || event.getUnit() === victim) {
                                                                                                                                       game.print('ES ' + (event.getUnit() === zergling ? 'zergling ' : 'victim ') +
                                                                                                                                                  (event.getKiller() === marine) + ' ' + (event.getKillerPlayer() === human) + ' ' +
                                                                                                                                                  event.getWeapon());
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("victim", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("victim false true null", "zergling true true null"), scenario.getPrints());
        }
    }

    @Test
    void replace_unit_uses_frame_sets_and_hides_the_shadow_and_the_remains(@NotNull InstallationTestResources resources,
                                                                           @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               withoutZergling = true;
                                                                                                                               var sheet = game.map.resources.getSheet('art/pixels.png', {frameWidth: 1, frameHeight: 1});
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame) {
                                                                                                                                       display.images.replaceUnit(marine, {sheet: sheet, frameSets: [1, 0, 1]},
                                                                                                                                                                  {shadow: null, remains: null});
                                                                                                                                       game.print('ES replaced ' + marine.getId() + ' ' +
                                                                                                                                                  marine.getSprite().getMainImage().getType().getId());
                                                                                                                                   } else if (frame === spawnFrame + 1) {
                                                                                                                                       marine.kill();
                                                                                                                                       game.print('ES killed');
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """,
                                                                               Map.of("art/pixels.png", ImageFileScenario.createPng()))) {
            scenario.stepUntilPrinted("replaced", FIGHT_FRAMES);

            String[] values = scenario.getPrints().getFirst().split(" ");
            Game game = scenario.getGame();
            Unit marine = game.getUnitSystem().requireUnitPool().getUnit(Integer.parseInt(values[1]));
            ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(game);

            Assertions.assertNotNull(plugin);

            ImageReplacements replacements = plugin.getImageReplacements();
            ImageGraphics graphics = replacements.findUnitImageGraphics(marine, Integer.parseInt(values[2]));

            Assertions.assertNotNull(graphics);
            Assertions.assertNotNull(graphics.getGrp());
            Assertions.assertEquals(REPLACED_FRAME_SETS, graphics.getGrp().getFrameCount(), "one frame of the sheet per given frame set");
            Assertions.assertEquals(1, countHidden(game, replacements), "the shadow");

            scenario.stepUntilPrinted("killed", FIGHT_FRAMES);
            scenario.stepFrames(REMAINS_FRAMES);

            Assertions.assertTrue(countHidden(game, replacements) > 0, "the remains of the dead Marine");
        }
    }

    @Test
    void every_player_runs_its_local_code_on_its_own_peer_and_the_shared_code_on_every_peer(@NotNull InstallationTestResources resources,
                                                                                            @TempDir @NotNull Path folder) throws IOException {
        Path map = ScriptMapGameScenario.packMap(folder, """
                                                         var channel = sync.createChannel(function (player, value) {
                                                             game.print('ES ' + player.getName() + ' ' + value);
                                                         });
                                                         var sent = false;
                                                         function onLocalFrame(frame) {
                                                             if (!sent && frame >= START_FRAMES) {
                                                                 sent = true;
                                                                 channel.send('from ' + local.getPlayer().getName());
                                                             }
                                                         }
                                                         """.replace("START_FRAMES", String.valueOf(START_FRAMES)), Map.of(), false);
        LockstepMapGameScenario scenario = LockstepMapGameScenario.startUseMapSettings(resources.getGameData(), map, PEERS, LOCKSTEP_SEED);
        List<Set<String>> prints = new ArrayList<>();

        for (int peer = 0; peer < PEERS; peer++) {
            prints.add(new LinkedHashSet<>());
            this.openGames.add(scenario.getGame(peer));
        }

        for (int frame = 0; frame < LOCKSTEP_FRAMES; frame++) {
            scenario.stepFrame();

            for (int peer = 0; peer < PEERS; peer++) {
                ScriptMapGameScenario.collectPrints(scenario.getGame(peer), prints.get(peer));
            }
        }

        Set<String> expected = Set.of("player1 from player1", "player2 from player2");

        Assertions.assertEquals(expected, prints.get(0), "the shared handler of the first peer");
        Assertions.assertEquals(expected, prints.get(1), "the shared handler of the second peer");
        Assertions.assertEquals(0, scenario.getDesyncCount());
    }

    @Test
    void on_before_damage_doubles_the_damage_of_a_weapon_hit(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               var printed = false;
                                                                                                                               function onBeforeDamage(damage) {
                                                                                                                                   if (damage.getTarget() === zergling && damage.getWeapon() === WeaponType.GaussRifle) {
                                                                                                                                       damage.setAmount(damage.getAmount() * 2);
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function onUnitDamaged(event) {
                                                                                                                                   if (event.getUnit() === zergling && !printed) {
                                                                                                                                       printed = true;
                                                                                                                                       game.print('ES damaged ' + event.getAmount() + ' ' + (event.getSource() === marine) + ' ' + zergling.getHp());
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("damaged", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("damaged 12 true 23"), scenario.getPrints());
        }
    }

    @Test
    void on_before_damage_cancels_every_weapon_hit(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               var cancelled = 0;
                                                                                                                               function onBeforeDamage(damage) {
                                                                                                                                   damage.cancel();
                                                                                                                                   cancelled++;
                                                                                                                               }
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame + 200) {
                                                                                                                                       game.print('ES hit points ' + marine.getHp() + ' ' + zergling.getHp() + ' ' + (cancelled > 1));
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("hit points", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("hit points 40 35 true"), scenario.getPrints());
        }
    }

    @Test
    void a_unit_keeps_its_own_maximum_hit_points_weapon_range_and_speed(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               withoutZergling = true;
                                                                                                                               var other;
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame) {
                                                                                                                                       other = game.units.create(UnitType.TerranMarine, human, marine.getPosition());
                                                                                                                                       var range = marine.getWeaponRange(WeaponType.GaussRifle);
                                                                                                                                       var before = marine.getMaxHp() + ' ' + marine.getWeaponRangeBonus() + ' ' + marine.getSpeedPercent();
                                                                                                                                       marine.setMaxHp(100);
                                                                                                                                       marine.setHp(90);
                                                                                                                                       marine.setWeaponRangeBonus(32);
                                                                                                                                       marine.setSpeedPercent(200);
                                                                                                                                       var stats = marine.getMaxHp() + ' ' + marine.getHp() + ' ' + other.getMaxHp() + ' ' +
                                                                                                                                                   (marine.getWeaponRange(WeaponType.GaussRifle) - range) + ' ' +
                                                                                                                                                   (other.getWeaponRange(WeaponType.GaussRifle) === range) + ' ' + marine.getSpeedPercent();
                                                                                                                                       marine.setMaxHp(20);
                                                                                                                                       var lowered = marine.getHp();
                                                                                                                                       marine.setMaxHp(null);
                                                                                                                                       game.print('ES stats ' + before + ' ' + stats + ' ' + lowered + ' ' + marine.getMaxHp());
                                                                                                                                       marine.issueOrder(Order.Move, Position.of(marine.getX(), marine.getY() + 256));
                                                                                                                                       other.issueOrder(Order.Move, Position.of(other.getX(), other.getY() + 256));
                                                                                                                                   } else if (frame === spawnFrame + 12) {
                                                                                                                                       game.print('ES faster ' + (marine.getCurrentSpeed() > other.getCurrentSpeed()));
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("faster", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("stats 40 0 100 100 90 40 32 true 200 20 40", "faster true"), scenario.getPrints());
        }
    }

    @Test
    void apply_damage_runs_on_before_damage_and_the_death_keeps_the_position(@NotNull InstallationTestResources resources,
                                                                             @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               withoutZergling = true;
                                                                                                                               var target, deathX, deathY;
                                                                                                                               var decided = [];
                                                                                                                               function onBeforeDamage(damage) {
                                                                                                                                   if (damage.getTarget() === target) {
                                                                                                                                       decided.push((damage.getWeapon() === WeaponType.GaussRifle) + ' ' + damage.getAmount() + ' ' +
                                                                                                                                                    (damage.getSource() === marine) + ' ' + (damage.getSourcePlayer() === human));
                                                                                                                                       damage.setAmount(damage.getAmount() * 2);
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame) {
                                                                                                                                       target = game.units.create(UnitType.ZergZergling, computer, marine.getPosition());
                                                                                                                                       target.applyDamage(6, marine, {weapon: WeaponType.GaussRifle});
                                                                                                                                       var hit = target.getHp();
                                                                                                                                       target.damage(5, marine);
                                                                                                                                       game.print('ES hit ' + hit + ' ' + target.getHp() + ' ' + decided.join(','));
                                                                                                                                       deathX = target.getX();
                                                                                                                                       deathY = target.getY();
                                                                                                                                       target.applyDamage(100, human);
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function onUnitDied(event) {
                                                                                                                                   if (event.getUnit() === target) {
                                                                                                                                       game.print('ES died ' + (event.getPosition().getX() === deathX) + ' ' + (event.getPosition().getY() === deathY) +
                                                                                                                                                  ' ' + (deathX > 0) + ' ' + event.getUnit().exists() + ' ' + (event.getKillerPlayer() === human) + ' ' +
                                                                                                                                                  event.getWeapon() + ' ' + decided[1]);
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("died", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("hit 23 18 true 6 true true", "died true true true false true null false 100 false true"),
                                    scenario.getPrints());
        }
    }

    @Test
    void on_before_order_rejects_an_order(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               withoutZergling = true;
                                                                                                                               var moved = false;
                                                                                                                               function onBeforeOrder(order) {
                                                                                                                                   if (order.getUnit() === marine && order.getOrder() === Order.Move) {
                                                                                                                                       order.reject();
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function onOrderIssued(event) {
                                                                                                                                   if (event.getUnit() === marine && event.getOrder() === Order.Move) {
                                                                                                                                       moved = true;
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame) {
                                                                                                                                       marine.issueOrder(Order.Move, Position.of(marine.getX() + 64, marine.getY()));
                                                                                                                                       game.print('ES order ' + (marine.getOrder() === Order.Move));
                                                                                                                                   } else if (frame === spawnFrame + 2) {
                                                                                                                                       game.print('ES issued ' + moved);
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("issued", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("order false", "issued false"), scenario.getPrints());
        }
    }

    @Test
    void promise_jobs_of_a_decision_run_after_the_call_that_caused_it(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               withoutZergling = true;
                                                                                                                               var steps = [];
                                                                                                                               function onBeforeOrder(order) {
                                                                                                                                   if (order.getUnit() === marine && order.getOrder() === Order.Move) {
                                                                                                                                       Promise.resolve().then(function () { steps.push('decision job ' + game.isReadOnly()); });
                                                                                                                                       steps.push('decision');
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame === spawnFrame) {
                                                                                                                                       Promise.resolve().then(function () { steps.push('frame job ' + game.isReadOnly()); });
                                                                                                                                       marine.issueOrder(Order.Move, Position.of(marine.getX() + 64, marine.getY()));
                                                                                                                                       steps.push('issued');
                                                                                                                                   } else if (frame === spawnFrame + 1) {
                                                                                                                                       game.print('ES steps ' + steps.join(', '));
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("steps", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("steps decision, issued, frame job false, decision job false"), scenario.getPrints());
        }
    }

    @Test
    void on_before_order_reads_the_requested_position_and_the_ground_queries_follow_the_terrain(@NotNull InstallationTestResources resources,
                                                                                                @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               withoutZergling = true;
                                                                                                                               var requested = null;
                                                                                                                               function onBeforeOrder(order) {
                                                                                                                                   if (order.getUnit() === marine && order.getOrder() === Order.Move) {
                                                                                                                                       requested = order.getRequestedPosition().getX() + ' ' + order.isInserted();
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               function findBlocked() {
                                                                                                                                   for (var tileY = 2; tileY < game.map.getTileHeight() - 2; tileY++) {
                                                                                                                                       for (var tileX = 2; tileX < game.map.getTileWidth() - 2; tileX++) {
                                                                                                                                           var tile = core.terrain.getTile(tileX, tileY);
                                                                                                                                           var left = core.terrain.getTile(tileX - 1, tileY);
                                                                                                                                           if (!core.terrain.isTileWalkable(tile) && !core.terrain.isTilePartiallyWalkable(tile) &&
                                                                                                                                               core.terrain.isTileWalkable(left) && !core.terrain.isTilePartiallyWalkable(left)) {
                                                                                                                                               return Position.of(tileX * 32 + 16, tileY * 32 + 16);
                                                                                                                                           }
                                                                                                                                       }
                                                                                                                                   }
                                                                                                                                   return null;
                                                                                                                               }
                                                                                                                               function afterSpawn(frame) {
                                                                                                                                   if (frame !== spawnFrame) {
                                                                                                                                       return;
                                                                                                                                   }
                                                                                                                                   var target = Position.of(marine.getX() + 64, marine.getY());
                                                                                                                                   marine.issueOrder(Order.Move, target);
                                                                                                                                   var issued = requested === target.getX() + ' false';
                                                                                                                                   var here = game.map.findWalkablePosition(marine.getPosition(), marine);
                                                                                                                                   var stays = here.getX() === marine.getX() && here.getY() === marine.getY();
                                                                                                                                   var blocked = findBlocked();
                                                                                                                                   var ground = Position.of(blocked.getX() - 32, blocked.getY());
                                                                                                                                   var found = game.map.findWalkablePosition(blocked, ground, UnitType.TerranMarine);
                                                                                                                                   game.print('ES checks ' + issued + ' ' + stays + ' ' + marine.canReach(marine.getPosition()) + ' ' +
                                                                                                                                              (found.getX() !== blocked.getX() || found.getY() !== blocked.getY()) + ' ' +
                                                                                                                                              game.map.isReachable(ground, found) + ' ' + game.map.isReachable(ground, blocked) + ' ' +
                                                                                                                                              marine.canReach(blocked));
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("checks", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("checks true true true true true false false"), scenario.getPrints());
        }
    }

    @Test
    void a_state_change_in_a_decision_throws_and_leaves_the_decision(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               var errors = [];
                                                                                                                               var printed = false;
                                                                                                                               function onBeforeDamage(damage) {
                                                                                                                                   if (damage.getTarget() !== zergling) {
                                                                                                                                       return;
                                                                                                                                   }
                                                                                                                                   try {
                                                                                                                                       zergling.setHp(1);
                                                                                                                                   } catch (error) {
                                                                                                                                       errors.push(error.name + ' ' + game.isReadOnly());
                                                                                                                                   }
                                                                                                                                   damage.setAmount(0);
                                                                                                                                   zergling.kill();
                                                                                                                               }
                                                                                                                               function onUnitDamaged(event) {
                                                                                                                                   if (event.getUnit() === zergling && !printed) {
                                                                                                                                       printed = true;
                                                                                                                                       game.print('ES damaged ' + event.getAmount() + ' ' + errors[0] + ' ' + game.isReadOnly() + ' ' + zergling.getHp());
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("damaged", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("damaged 6 TypeError true false 29"), scenario.getPrints());
        }
    }

    @Test
    void trigger_writes_in_a_decision_throw_while_the_local_display_runs(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SPAWN_SCRIPT + """
                                                                                                                               var refused = null;
                                                                                                                               var displayed = false;
                                                                                                                               var printed = false;
                                                                                                                               function onBeforeDamage(damage) {
                                                                                                                                   if (damage.getTarget() !== zergling || refused !== null) {
                                                                                                                                       return;
                                                                                                                                   }
                                                                                                                                   var writes = [
                                                                                                                                       function () { game.switches.set(0, true); },
                                                                                                                                       function () { game.countdown.set(30); },
                                                                                                                                       function () { human.deaths.set(UnitType.TerranMarine, 1); },
                                                                                                                                       function () { human.score.set(ScoreType.Custom, 1); },
                                                                                                                                       function () { computer.units.kill(UnitType.ZergDrone); },
                                                                                                                                       function () { human.setAlliance(computer, Alliance.Ally); },
                                                                                                                                       function () { computer.runAiScript('EnBk'); },
                                                                                                                                       function () { human.setMissionObjectives('Objectives'); },
                                                                                                                                       function () { game.leaderboard.showGreed(10); },
                                                                                                                                       function () { zergling.disableDoodad(); }
                                                                                                                                   ];
                                                                                                                                   refused = writes.filter(function (write) {
                                                                                                                                       try {
                                                                                                                                           write();
                                                                                                                                           return false;
                                                                                                                                       } catch (error) {
                                                                                                                                           return error.name === 'TypeError';
                                                                                                                                       }
                                                                                                                                   }).length + '/' + writes.length;
                                                                                                                                   human.pingMinimap(marine.getPosition());
                                                                                                                                   human.print('a decision text');
                                                                                                                                   human.deaths.get(UnitType.TerranMarine);
                                                                                                                                   human.units.count(UnitType.TerranMarine);
                                                                                                                                   displayed = true;
                                                                                                                               }
                                                                                                                               function onUnitDamaged(event) {
                                                                                                                                   if (event.getUnit() === zergling && !printed) {
                                                                                                                                       printed = true;
                                                                                                                                       game.print('ES refused ' + refused + ' ' + displayed + ' ' + game.switches.isSet(0) + ' ' + game.countdown.get() + ' ' +
                                                                                                                                                  human.deaths.get(UnitType.TerranMarine) + ' ' + computer.units.count(UnitType.ZergDrone));
                                                                                                                                   }
                                                                                                                               }
                                                                                                                               """)) {
            scenario.stepUntilPrinted("refused", FIGHT_FRAMES);

            Assertions.assertEquals(List.of("refused 10/10 true false 0 0 4"), scenario.getPrints());
        }
    }

    @Test
    void channel_messages_of_shared_code_and_local_hooks_reach_the_handler_live_and_in_the_replay(@NotNull InstallationTestResources resources,
                                                                                                  @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, """
                                                                                                                var DIGEST_BITS = 32;
                                                                                                                var human;
                                                                                                                var digest = 0;
                                                                                                                var count = 0;
                                                                                                                var score = sync.createPlayerValue(0);
                                                                                                                var channel = sync.createChannel(function (player, value) {
                                                                                                                    var text = 'channel ' + (player === human) + ' ' + (typeof value === 'string' ? value : JSON.stringify(value)) + ' ' +
                                                                                                                               score.get(player);
                                                                                                                    game.print('ES ' + text);
                                                                                                                    for (var index = 0; index < text.length; index++) {
                                                                                                                        digest = (digest * 31 + text.charCodeAt(index)) | 0;
                                                                                                                    }
                                                                                                                    for (var bit = 0; bit < DIGEST_BITS; bit++) {
                                                                                                                        game.switches.set(bit, (digest >>> bit & 1) === 1);
                                                                                                                    }
                                                                                                                    game.switches.set(DIGEST_BITS + count++, true);
                                                                                                                });
                                                                                                                function onStart() {
                                                                                                                    human = game.players.getHumans()[0];
                                                                                                                    channel.send({start: [1, 'two', true, null]});
                                                                                                                    game.print('ES started');
                                                                                                                }
                                                                                                                function onLocalKeyDown(event) {
                                                                                                                    if (event.getKey() === Key.Q) {
                                                                                                                        score.set(7);
                                                                                                                        channel.send('key ' + event.isShift() + ' ' + event.getMousePosition());
                                                                                                                        event.consume();
                                                                                                                    }
                                                                                                                }
                                                                                                                function onLocalChat(event) {
                                                                                                                    if (event.getText().charAt(0) === '!') {
                                                                                                                        channel.send(event.getText());
                                                                                                                        event.consume();
                                                                                                                    }
                                                                                                                }
                                                                                                                """)) {
            scenario.stepUntilPrinted("channel", FIGHT_FRAMES);

            ScriptInputPlugin plugin = findInputPlugin(scenario.getGame());

            scenario.getGame().getInterfaceLink().getLocalView().setView(640, 320, 100, 50);

            Assertions.assertTrue(plugin.onKeyInput(new ScrKeyInput(KEY_Q, true, ScrInputModifiers.SHIFT)));
            Assertions.assertFalse(plugin.onKeyInput(new ScrKeyInput(KEY_W, true, 0)));
            Assertions.assertTrue(plugin.onChatInput("!go"));
            Assertions.assertFalse(plugin.onChatInput("hello"));

            scenario.stepUntilPrinted("channel true !go", FIGHT_FRAMES);

            List<String> expected = List.of("started",
                                            "channel true {\"start\":[1,\"two\",true,null]} 0",
                                            "channel true key true (740, 370) 7",
                                            "channel true !go 7");

            Assertions.assertEquals(expected, scenario.getPrints());
            Assertions.assertTrue(readSwitches(scenario.getGame()).endsWith("1110"), "one switch per handler call");

            Game game = this.playReplay(resources, scenario.writeReplay(), scenario.getGame().getCurrentFrame());

            Assertions.assertEquals(readSwitches(scenario.getGame()), readSwitches(game), "the replay calls the handler with the recorded commands");
            Assertions.assertFalse(findInputPlugin(game).onKeyInput(new ScrKeyInput(KEY_Q, true, 0)), "a replay calls no local hook");
        }
    }

    @Test
    void player_selections_follow_the_selection_commands_and_set_selection_live_and_in_the_replay(@NotNull InstallationTestResources resources,
                                                                                                  @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, """
                                                                                                                var human, computer, last = null, set = false;
                                                                                                                var LOCAL_TEXT = 1000;
                                                                                                                function describe(units) {
                                                                                                                    return units.map(function (unit) { return unit.getId(); }).join(',');
                                                                                                                }
                                                                                                                function onStart() {
                                                                                                                    human = game.players.getHumans()[0];
                                                                                                                    computer = game.units.findOne({type: UnitType.ZergHatchery}).getOwner();
                                                                                                                }
                                                                                                                function onFrame(frame) {
                                                                                                                    var selection = human.getSelection();
                                                                                                                    var text = describe(selection);
                                                                                                                    if (text !== last) {
                                                                                                                        last = text;
                                                                                                                        game.print('ES selection [' + text + ']');
                                                                                                                    }
                                                                                                                    if (selection.length === 4 && !set) {
                                                                                                                        set = true;
                                                                                                                        var scvs = game.units.find({type: UnitType.TerranSCV, owner: human});
                                                                                                                        var center = game.units.findOne({type: UnitType.TerranCommandCenter, owner: human});
                                                                                                                        var neutral = game.units.findOne(function (unit) { return unit.getOwner().getId() === 11; });
                                                                                                                        var drones = game.units.find({type: UnitType.ZergDrone, owner: computer});
                                                                                                                        var tooMany = 'none';
                                                                                                                        try {
                                                                                                                            human.setSelection(scvs.concat(scvs, scvs, scvs));
                                                                                                                        } catch (error) {
                                                                                                                            tooMany = error.name;
                                                                                                                        }
                                                                                                                        var mixed = human.setSelection([scvs[1], center, neutral, scvs[2]]);
                                                                                                                        var computerSet = computer.setSelection(drones.slice(0, 2));
                                                                                                                        game.print('ES set ' + tooMany + ' ' + mixed + ' [' + describe(human.getSelection()) + '] ' + computerSet + ' ' +
                                                                                                                                   (describe(computer.getSelection()) === describe(drones.slice(0, 2))));
                                                                                                                    }
                                                                                                                }
                                                                                                                function onLocalFrame(frame) {
                                                                                                                    display.strings.setStatText(LOCAL_TEXT, 'local ' + local.getPlayer() + ' ' + local.isReplay() + ' [' + describe(local.getSelection()) + ']');
                                                                                                                    if (local.isReplay() && local.getPlayer() === null && local.getSelection().length === 0) {
                                                                                                                        local.setScreenPosition(Position.of(64, 96));
                                                                                                                    }
                                                                                                                }
                                                                                                                """)) {
            scenario.stepFrames(START_FRAMES);

            Game live = scenario.getGame();
            UnitPool pool = live.getUnitSystem().requireUnitPool();
            List<Integer> scvs = new ArrayList<>();

            for (int id = 1; id <= pool.getCapacity(); id++) {
                Unit unit = pool.isAllocated(id) ? pool.getUnit(id) : null;

                if (unit != null && unit.getSpriteOrNull() != null && unit.getUnitId() == ScrUnitIds.TERRAN_SCV && unit.getOwnerIndex() == HUMAN) {
                    scvs.add(id);
                }
            }

            long[] handles = new long[scvs.size()];

            for (int index = 0; index < handles.length; index++) {
                handles[index] = Integer.toUnsignedLong(pool.getHandle(scvs.get(index)));
            }

            Assertions.assertEquals(4, scvs.size(), "the start SCVs");
            Assertions.assertTrue(scenario.submit(ReplayCommandIds.SELECT_121, ReplayCommandCodecs.encode(
                    ReplayCommandCodecs.SELECT_121, ReplaySelectionCommand.create(SelectionRequest.Operation.REPLACE, Integer.BYTES, handles)
            )));

            scenario.stepUntilPrinted("set", FIGHT_FRAMES);
            scenario.stepFrames(1);

            String all = scvs.stream().map(String::valueOf).collect(Collectors.joining(","));
            String kept = scvs.get(1) + "," + scvs.get(2);

            Assertions.assertEquals(List.of("selection []", "selection [" + all + "]", "set RangeError false [" + kept + "] true true",
                                            "selection [" + kept + "]"), scenario.getPrints());

            LocalSelection shown = live.getInterfaceLink().getLocalSelection();

            Assertions.assertEquals(scvs.get(1), shown.getSelectedPoolIndex(0), "the local player sees the selection the script set");
            Assertions.assertEquals(scvs.get(2), shown.getSelectedPoolIndex(1));
            Assertions.assertEquals(LocalSelection.EMPTY_SLOT, shown.getSelectedPoolIndex(2));

            findInputPlugin(live).onFramePlayed(live.getCurrentFrame());

            Assertions.assertEquals("local Player 0 false [" + kept + "]", live.getInterfaceLink().getStatTextOverrides().find(LOCAL_TEXT),
                                    "onLocalFrame reads the local values");

            int frames = live.getCurrentFrame();
            byte[] replay = scenario.writeReplay();
            Game game = this.playReplay(resources, replay, frames);
            Game otherPeer = this.playReplay(resources, replay, frames);

            UnitSelection liveSelection = live.requireSelection();
            UnitSelection replaySelection = game.requireSelection();

            for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
                for (int position = 0; position < UnitSelection.MAXIMUM_SELECTED; position++) {
                    Assertions.assertEquals(liveSelection.getSelectedPoolIndexRaw(player, position),
                                            replaySelection.getSelectedPoolIndexRaw(player, position),
                                            "the selection of player " + player + " at " + position);
                }
            }

            Assertions.assertEquals(game.getEngineGame().computeStateHash(), otherPeer.getEngineGame().computeStateHash(),
                                    "two peers of one identity have one state");

            LocalView view = game.getInterfaceLink().getLocalView();

            view.setView(0, 0, 0, 0);
            view.setScreenGeometry(640, 480, LocalView.calculatePlayViewRows(480), 2000, 1000);
            findInputPlugin(game).onFramePlayed(game.getCurrentFrame());

            Assertions.assertEquals(64, view.getScreenX(), "a replay calls onLocalFrame without a local player or a local selection");
            Assertions.assertEquals(96, view.getScreenY());
        }
    }

    @Test
    void hooks_of_define_hooks_play_the_game_as_top_level_function_hooks(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        String state = """
                       var damaged = 0, drawn = 0;
                       function report(frame) {
                           game.print('ES report ' + frame + ' ' + damaged + ' ' + drawn + ' ' + [marine, zergling].map(function (unit) {
                               return unit.exists() ? unit.getHp() : 'dead';
                           }).join(' '));
                       }
                       """;
        String functionHooks = """
                               function onStart() {
                                   game.every(16, function () { drawn += random.nextInt(100); });
                               }
                               function afterSpawn(frame) {
                                   if ((frame - spawnFrame) % 50 === 0) {
                                       report(frame);
                                   }
                               }
                               function onBeforeDamage(damage) {
                                   if (random.chance(0.5)) {
                                       damage.setAmount(damage.getAmount() * 2);
                                   }
                               }
                               function onUnitDamaged(event) {
                                   damaged++;
                               }
                               function onUnitDied(event) {
                                   game.print('ES died ' + event.getUnitType() + ' ' + event.getFrame());
                               }
                               """;
        String definedHooks = """
                              function afterSpawn(frame) {
                                  if ((frame - spawnFrame) % 50 === 0) {
                                      report(frame);
                                  }
                              }
                              defineHooks({
                                  onStart() {
                                      game.every(16, function () { drawn += random.nextInt(100); });
                                  },
                                  onBeforeDamage(damage) {
                                      if (random.chance(0.5)) {
                                          damage.setAmount(damage.getAmount() * 2);
                                      }
                                  },
                                  onUnitDamaged(event) {
                                      damaged++;
                                  },
                                  onUnitDied(event) {
                                      game.print('ES died ' + event.getUnitType() + ' ' + event.getFrame());
                                  }
                              });
                              """;
        List<ScriptMapGameScenario> scenarios = List.of(
                ScriptMapGameScenario.startMelee(resources.getGameData(), folder.resolve("function"), SPAWN_SCRIPT + state + functionHooks),
                ScriptMapGameScenario.startMelee(resources.getGameData(), folder.resolve("defined"), SPAWN_SCRIPT + state + definedHooks),
                ScriptMapGameScenario.startMelee(resources.getGameData(), folder.resolve("protected"), SPAWN_SCRIPT + state + definedHooks,
                                                 Map.of(), true)
        );

        for (ScriptMapGameScenario scenario : scenarios) {
            this.openGames.add(scenario.getGame());
            scenario.stepFrames(FIGHT_FRAMES);
        }

        ScriptMapGameScenario expected = scenarios.getFirst();

        Assertions.assertTrue(expected.getPrints().stream().anyMatch(text -> text.startsWith("died ")), expected.getPrints()::toString);

        for (ScriptMapGameScenario scenario : scenarios.subList(1, scenarios.size())) {
            Assertions.assertEquals(expected.getPrints(), scenario.getPrints());
            Assertions.assertEquals(expected.getGame().getEngineGame().computeStateHash(), scenario.getGame().getEngineGame().computeStateHash());
        }
    }

    @Test
    void a_map_without_a_script_package_gets_no_plugin(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, null)) {
            scenario.stepFrames(3);

            Assertions.assertNull(ScriptMapGameScenario.findPlugin(scenario.getGame()));
            Assertions.assertNull(scenario.getGame().getSimulationPlugins(), "a map without a script package gets no simulation plugin");
            Assertions.assertEquals(List.of(), scenario.getPrints());
        }
    }

    @Test
    void a_single_player_game_runs_the_debug_build_while_the_devtools_console_runs(@NotNull InstallationTestResources resources,
                                                                                   @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, "var frames = 0;")) {
            ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(scenario.getGame());

            Assertions.assertNotNull(plugin);

            ScriptGameInspector gameInspector = plugin.getScript().getHost().getInspector();
            ScriptInspector inspector = new ScriptInspector(ScriptRunner.MOD_ID, TestWorkUtils.getScope());

            inspector.start(0);
            gameInspector.setInspector(inspector);

            try {
                scenario.stepFrames(2);

                Assertions.assertNotNull(plugin.getScript().findDebugger());
            } finally {
                gameInspector.setInspector(null);
                inspector.stop();
            }
        }
    }

    @Test
    void a_multiplayer_game_runs_the_release_build_while_the_devtools_console_runs(@NotNull InstallationTestResources resources,
                                                                                   @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario scenario = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, "var frames = 0;")) {
            Game game = scenario.getGame();
            ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(game);

            Assertions.assertNotNull(plugin);

            ScriptGameInspector gameInspector = plugin.getScript().getHost().getInspector();
            ScriptInspector inspector = new ScriptInspector(ScriptRunner.MOD_ID, TestWorkUtils.getScope());

            inspector.start(0);
            gameInspector.setInspector(inspector);

            try {
                ScrTriggerContext triggers = game.getTriggerContext();
                PlayerTable players = game.getPlayerTable();
                int[] controls = new int[ScrTriggerContext.CONTROL_COUNT];

                Assertions.assertNotNull(triggers);

                // Marks the trigger context as a multiplayer game from the start.
                controls[ScrTriggerContext.CONTROL_MULTIPLAYER_SESSION] = 1;
                controls[ScrTriggerContext.CONTROL_LOCAL_PLAYER]        = triggers.getLocalPlayer();

                triggers.initializeEvaluation(players.requireUnitAccounting(), players.requirePlayerRelations(), controls);
                scenario.stepFrames(2);

                Assertions.assertFalse(ScriptGameInspector.isInspectable(game));
                Assertions.assertNull(plugin.getScript().findDebugger());
            } finally {
                gameInspector.setInspector(null);
                inspector.stop();
            }
        }
    }

    @Test
    void a_saved_script_game_loads_and_runs_on_as_the_saved_one(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        Map<String, byte[]> files = Map.of("units/marine.grp", ImageFileScenario.createGrp(0));

        try (ScriptMapGameScenario saved = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SAVED_SCRIPT, files)) {
            saved.stepFrames(SAVE_FRAMES);

            Assertions.assertTrue(saved.getGame().isSaveAllowed(), "a started script game can be saved");
            Assertions.assertTrue(saved.getGame().isReplayAllowed());

            SaveGameFile file = saved.save();

            Assertions.assertInstanceOf(ExtendedSaveLayout.class, file.getLayout(), "a script game is saved in the extended layout");
            Assertions.assertNotNull(file.readModSection(ExtendedSaveLayout.SOURCE_PART));
            Assertions.assertNotNull(file.readModSection(ExtendedSaveLayout.STATE_PART));

            try (ScriptMapGameScenario first = saved.load(resources.getGameData(), file)) {
                SaveGameFile resaved = first.save();

                try (ScriptMapGameScenario second = first.load(resources.getGameData(), resaved)) {
                    ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(first.getGame());

                    Assertions.assertNotNull(plugin);
                    Assertions.assertTrue(saved.getGame().isReplayAllowed(), "a saved script game records its replay");
                    Assertions.assertTrue(first.getGame().isReplayAllowed(), "a loaded script game records its replay");
                    Assertions.assertArrayEquals(file.readModSection(ExtendedSaveLayout.SOURCE_PART),
                                                 resaved.readModSection(ExtendedSaveLayout.SOURCE_PART),
                                                 "the loaded game saves the same script source");
                    Assertions.assertArrayEquals(resaved.readModSection(ExtendedSaveLayout.STATE_PART),
                                                 second.save().readModSection(ExtendedSaveLayout.STATE_PART),
                                                 "a game loaded from the re-save saves the same script state");
                    Assertions.assertNotNull(plugin.getScript().getGame().getImageReplacements().findImageGraphics(SAVED_IMAGE_TYPE),
                                             "the loaded game keeps the replacement");

                    int savedPrints = saved.getPrints().size();

                    saved.stepFrames(CONTINUE_FRAMES);
                    first.stepFrames(CONTINUE_FRAMES);
                    second.stepFrames(CONTINUE_FRAMES);

                    List<String> straight = saved.getPrints().subList(savedPrints, saved.getPrints().size());
                    List<String> continued = first.getPrints();

                    Assertions.assertFalse(continued.isEmpty());
                    Assertions.assertTrue(continued.stream().allMatch(print -> print.contains(" true:200:150:32:false ")), continued::toString);
                    Assertions.assertEquals(continued, second.getPrints(), "the games loaded from the save and from its re-save print the same");
                    Assertions.assertEquals(first.getGame().getEngineGame().computeStateHash(), second.getGame().getEngineGame().computeStateHash(),
                                            "the games loaded from the save and from its re-save continue identically");
                    Assertions.assertEquals(takeScriptValues(straight), takeScriptValues(continued), "the loaded script continues the saved script");
                }
            }
        }
    }

    @Test
    void the_replay_of_a_loaded_and_saved_script_game_plays_as_the_live_game(@NotNull InstallationTestResources resources,
                                                                             @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario saved = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SAVE_HOOK_SCRIPT)) {
            saved.stepFrames(SAVE_FRAMES);

            try (ScriptMapGameScenario loaded = saved.load(resources.getGameData(), saved.save())) {
                List<Long> hashes = new ArrayList<>();
                int startFrame = loaded.getGame().getCurrentFrame();

                for (int frame = 0; frame < CONTINUE_FRAMES; frame++) {
                    if (frame == RESAVE_FRAME) {
                        loaded.save();
                    }

                    loaded.stepFrames(1);
                    hashes.add(loaded.getGame().getEngineGame().computeSharedStateHash());
                }

                saved.stepFrames(1);

                Assertions.assertTrue(saved.getPrints().contains("saved " + startFrame),
                                      () -> "the saved game receives the event of its save: " + saved.getPrints());
                Assertions.assertFalse(loaded.getPrints().contains("saved " + startFrame),
                                       "the loaded game does not receive the event of the save it came from");
                Assertions.assertTrue(loaded.getPrints().contains("saved " + (startFrame + RESAVE_FRAME)),
                                      () -> "a loaded game receives the event of its save: " + loaded.getPrints());

                ReplayFile replay = ReplayFile.parse(loaded.writeReplay());
                ReplayRuntime playback = RunningGameScenario.createRuntime(replay, resources.getGameData());
                Game game = playback.getGame();

                this.openGames.add(game);

                playback.start(0);

                Assertions.assertNotNull(replay.getSavedGame());
                Assertions.assertEquals(startFrame, game.getCurrentFrame(), "the replay starts from the saved game");

                for (int frame = 0; frame < CONTINUE_FRAMES; frame++) {
                    Assertions.assertTrue(playback.step(0));
                    Assertions.assertEquals(hashes.get(frame), game.getEngineGame().computeSharedStateHash(), "frame " + (startFrame + frame));
                }

                ScrTriggerContext triggers = game.getTriggerContext();

                Assertions.assertNotNull(triggers);
                Assertions.assertTrue(triggers.isSwitchSet(SAVE_SWITCH), "the script of the replay receives the save event");
            }
        }
    }

    @Test
    void a_game_saved_from_the_replay_of_a_script_game_loads_and_runs_on_as_the_replayed_one(@NotNull InstallationTestResources resources,
                                                                                             @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario live = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SAVE_HOOK_SCRIPT)) {
            live.stepFrames(SAVE_FRAMES + CONTINUE_FRAMES);

            ReplayRuntime playback = RunningGameScenario.createRuntime(ReplayFile.parse(live.writeReplay()), resources.getGameData());

            this.openGames.add(playback.getGame());

            playback.start(0);

            for (int frame = 0; frame < SAVE_FRAMES; frame++) {
                Assertions.assertTrue(playback.step(0));
            }

            SaveGameFile file = live.save(new SaveGameContext(playback, 0));

            try (ScriptMapGameScenario loaded = live.load(resources.getGameData(), file)) {
                Assertions.assertEquals(playback.getGame().getCurrentFrame(), loaded.getGame().getCurrentFrame());

                loaded.stepFrames(CONTINUE_FRAMES);

                Assertions.assertEquals(live.getGame().getCurrentFrame(), loaded.getGame().getCurrentFrame());
                Assertions.assertEquals(live.getPrints().getLast(), loaded.getPrints().getLast(), "the loaded script continues the replayed script");
                Assertions.assertTrue(live.getPrints().containsAll(loaded.getPrints()), "the script receives no event of a save of its replay");
            }
        }
    }

    @Test
    void a_saved_script_game_restores_its_types_tables_graphics_and_generations(@NotNull InstallationTestResources resources,
                                                                                @TempDir @NotNull Path folder) throws IOException {
        int treeWidth = TREE_FRAME_WIDTH * TREE_FRAMES;
        Map<String, byte[]> files = Map.of("art/tree.png", ImageFileScenario.createPng(treeWidth, TREE_FRAME_HEIGHT, OPAQUE_GREEN),
                                           "art/bolt.png", ImageFileScenario.createPng(BOLT_SIZE, BOLT_SIZE, OPAQUE_GREEN),
                                           "tiles/wall.png", ImageFileScenario.createPng(TILE_PICTURE_SIDE, TILE_PICTURE_SIDE, OPAQUE_GREEN),
                                           "ui/console.png", ImageFileScenario.createPng());

        try (ScriptMapGameScenario saved = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, RESTORED_SCRIPT, files)) {
            saved.stepFrames(SAVE_FRAMES);

            SaveGameFile file = saved.save();

            try (ScriptMapGameScenario first = saved.load(resources.getGameData(), file)) {
                SaveGameFile resaved = first.save();

                try (ScriptMapGameScenario second = first.load(resources.getGameData(), resaved)) {
                    ScriptSimulationPlugin savedPlugin = ScriptMapGameScenario.findPlugin(saved.getGame());
                    ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(first.getGame());
                    ScriptContentExtension.Entries entries = ScriptContentExtension.findEntries(resources.getGameData().getAddedGraphics());

                    Assertions.assertNotNull(savedPlugin);
                    Assertions.assertNotNull(plugin);
                    Assertions.assertNotNull(entries);
                    Assertions.assertArrayEquals(resaved.readModSection(ExtendedSaveLayout.STATE_PART),
                                                 second.save().readModSection(ExtendedSaveLayout.STATE_PART),
                                                 "a game loaded from the re-save saves the same script state");

                    GrpFile savedFrames = saved.getGame().requireGameData().getGrpFile(entries.getFirstImage());
                    GrpFile loadedFrames = first.getGame().requireGameData().getGrpFile(entries.getFirstImage());

                    Assertions.assertEquals(TREE_FRAMES, loadedFrames.getFrameCount(), "the loaded game has the frames of the registered image type");
                    Assertions.assertEquals(savedFrames.getWidth(), loadedFrames.getWidth());
                    Assertions.assertEquals(savedFrames.getHeight(), loadedFrames.getHeight());
                    Assertions.assertNotNull(plugin.getImageReplacements().findImageGraphics(OWN_ORDER_IMAGE_TYPE), "the sheet in its own order");
                    Assertions.assertNotNull(plugin.getImageReplacements().findImageGraphics(FRAME_SET_IMAGE_TYPE), "the sheet in other frame sets");
                    Assertions.assertFalse(plugin.getTerrainReplacements().isEmpty(), "the loaded game keeps the tile picture");
                    Assertions.assertTrue(findReplacedConsoleArts(plugin).contains(true), "the loaded game keeps the console art");
                    Assertions.assertEquals(findReplacedConsoleArts(savedPlugin), findReplacedConsoleArts(plugin));

                    PlayerColorRows colors = first.getGame().getPlayerTable().getPlayerColorRows();

                    Assertions.assertNotNull(colors);
                    Assertions.assertEquals(RESTORED_FOG_BRIGHTNESS, first.getGame().getGameContext().getVisibleFogLevel(), "the fog brightness");
                    Assertions.assertEquals(RESTORED_UNIT_COLOR, colors.getUnitColor(0, 0), "the unit color");
                    Assertions.assertEquals(RESTORED_MINIMAP_COLOR, colors.getMinimapColor(0), "the minimap color");
                    Assertions.assertEquals(saved.getGame().getCheatFlags(), first.getGame().getCheatFlags(), "the cheat flags");
                    Assertions.assertNotEquals(0, first.getGame().getCheatFlags() & RESTORED_CHEAT_FLAG);

                    int savedPrints = saved.getPrints().size();

                    saved.stepFrames(CONTINUE_FRAMES);
                    first.stepFrames(CONTINUE_FRAMES);
                    second.stepFrames(CONTINUE_FRAMES);

                    List<String> straight = saved.getPrints().subList(savedPrints, saved.getPrints().size());
                    List<String> continued = first.getPrints();

                    Assertions.assertFalse(continued.isEmpty());
                    Assertions.assertTrue(continued.getLast().endsWith(" true"), "the effect of the registered sprite type lives on");
                    Assertions.assertEquals(continued, second.getPrints(), "the games loaded from the save and from its re-save print the same");
                    Assertions.assertEquals(first.getGame().getEngineGame().computeStateHash(), second.getGame().getEngineGame().computeStateHash(),
                                            "the games loaded from the save and from its re-save continue identically");
                    Assertions.assertEquals(straight, continued, "the loaded game continues the types, the tables and the bullet generations");
                }
            }
        }
    }

    @Test
    void a_loaded_script_game_shows_the_screen_pixels_of_the_saved_one(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario saved = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, SCREEN_PIXEL_SCRIPT)) {
            saved.stepFrames(SAVE_FRAMES);
            findInputPlugin(saved.getGame()).onFramePlayed(saved.getGame().getCurrentFrame());

            List<String> pixels = describeScreenPixels(saved.getGame());

            Assertions.assertEquals(List.of("10:5", "11:5", "12:5", "13:7", "650:5", "651:5", "652:5"), pixels);

            try (ScriptMapGameScenario loaded = saved.load(resources.getGameData(), saved.save())) {
                Assertions.assertEquals(pixels, describeScreenPixels(loaded.getGame()));
            }
        }
    }

    @Test
    void a_game_whose_script_stopped_saves_and_loads_with_the_stopped_script(@NotNull InstallationTestResources resources,
                                                                             @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario saved = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, """
                                                                                                             var frames = 0;
                                                                                                             function onFrame(frame) {
                                                                                                                 frames++;
                                                                                                                 if (frames === 3) {
                                                                                                                     while (true) {}
                                                                                                                 }
                                                                                                             }
                                                                                                             """)) {
            saved.stepFrames(SAVE_FRAMES);

            ScriptSimulationPlugin savedPlugin = ScriptMapGameScenario.findPlugin(saved.getGame());

            Assertions.assertNotNull(savedPlugin);
            Assertions.assertTrue(savedPlugin.getScript().isStopped());
            Assertions.assertTrue(saved.getGame().isSaveAllowed(), "a game whose script stopped can be saved");

            try (ScriptMapGameScenario first = saved.load(resources.getGameData(), saved.save());
                 ScriptMapGameScenario second = first.load(resources.getGameData(), first.save())) {
                ScriptSimulationPlugin firstPlugin = ScriptMapGameScenario.findPlugin(first.getGame());
                ScriptSimulationPlugin secondPlugin = ScriptMapGameScenario.findPlugin(second.getGame());

                Assertions.assertNotNull(firstPlugin);
                Assertions.assertNotNull(secondPlugin);
                Assertions.assertTrue(firstPlugin.getScript().isStopped(), "the loaded script stays stopped");
                Assertions.assertTrue(secondPlugin.getScript().isStopped(), "the script loaded again stays stopped");
                Assertions.assertNotNull(second.save().readModSection(ExtendedSaveLayout.STATE_PART), "the game loaded again saves its script state");

                first.stepFrames(CONTINUE_FRAMES);
                second.stepFrames(CONTINUE_FRAMES);

                Assertions.assertEquals(first.getGame().getEngineGame().computeStateHash(), second.getGame().getEngineGame().computeStateHash());
            }
        }
    }

    @Test
    void a_script_game_saves_once_its_script_started_and_a_map_without_a_script_saves_natively(@NotNull InstallationTestResources resources,
                                                                                               @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario unstarted = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, "var frames = 0;")) {
            Assertions.assertFalse(unstarted.getGame().isSaveAllowed(), "a game whose script did not start cannot be saved");
            Assertions.assertEquals("The game cannot be saved: a simulation plugin does not allow it.",
                                    Assertions.assertThrows(IllegalStateException.class, unstarted::save).getMessage());
        }

        try (ScriptMapGameScenario plain = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, null)) {
            plain.stepFrames(SAVE_FRAMES);

            SaveGameFile file = plain.save();

            Assertions.assertInstanceOf(NativeSaveLayout.class, file.getLayout(), "a game without a script is saved in the native layout");
            Assertions.assertNull(file.readModSection(ExtendedSaveLayout.SOURCE_PART));

            try (ScriptMapGameScenario loaded = plain.load(resources.getGameData(), file)) {
                Assertions.assertNull(ScriptMapGameScenario.findPlugin(loaded.getGame()), "a saved game without a script source gets no plugin");
            }
        }
    }

    @Test
    void only_a_plugin_that_waits_for_its_saved_state_reads_it(@NotNull InstallationTestResources resources, @TempDir @NotNull Path folder) throws IOException {
        try (ScriptMapGameScenario saved = ScriptMapGameScenario.startMelee(resources.getGameData(), folder, "var frames = 0;")) {
            saved.stepFrames(SAVE_FRAMES);

            SaveGameFile file = saved.save();
            byte[] state = file.readModSection(ExtendedSaveLayout.STATE_PART);

            Assertions.assertNotNull(state);

            try (ScriptMapGameScenario loaded = saved.load(resources.getGameData(), file)) {
                for (ScriptMapGameScenario scenario : List.of(saved, loaded)) {
                    ScriptSimulationPlugin plugin = ScriptMapGameScenario.findPlugin(scenario.getGame());
                    SaveGameContext context = scenario.createContext();

                    Assertions.assertNotNull(plugin);
                    Assertions.assertEquals("The script of the started game takes no saved state.",
                                            Assertions.assertThrows(IOException.class, () -> plugin.readSavedTables(context, state)).getMessage());
                    Assertions.assertEquals("The script of the started game read no saved tables.",
                                            Assertions.assertThrows(IOException.class, () -> plugin.readSavedState(context)).getMessage());
                }
            }
        }
    }
}
