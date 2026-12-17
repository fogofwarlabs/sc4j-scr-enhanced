package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptInputPlugin;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.util.List;

/**
 * Tests that {@code core.vision} and the prelude {@code player.vision} and {@code game.vision} groups read and change player vision and fog
 * brightness in a live melee game.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScriptVisionCoreTest {
    /**
     * The frames the shared vision test runs, more than the hundred frames after which the game resets the tile visibility.
     */
    private static final int VISIBILITY_RESET_FRAMES = 110;
    /**
     * The frames the determinism test runs after its start.
     */
    private static final int CHANGE_FRAMES = 4;

    /**
     * The fog brightness of visible tiles that the local code of the tile test sets.
     */
    private static final int LOCAL_FOG_BRIGHTNESS = 25;
    /**
     * The fog brightness of explored tiles that the shared code and the local code of the explored brightness test set.
     */
    private static final int SHARED_EXPLORED_BRIGHTNESS = 12;
    private static final int LOCAL_EXPLORED_BRIGHTNESS = 40;

    private static final @NotNull String SIGHTLESS_CHANGES = """
                                                             function onStart() {
                                                                 UnitType.TerranCommandCenter.setSightless(true);
                                                                 UnitType.TerranSCV.setSightless(true);
                                                             }
                                                             """;
    private static final @NotNull String CHANGES = """
                                                   function onStart() {
                                                       var human = game.players.getHumans()[0];
                                                       var hatchery = game.units.findOne({type: UnitType.ZergHatchery});
                                                       game.vision.reveal(human, hatchery.getPosition(), 10, {air: true});
                                                       human.vision.shareWith(hatchery.getOwner(), true);
                                                   }
                                                   """;
    private static final @NotNull String TILE_CHANGES = """
                                                        function onStart() {
                                                            var human = game.players.getHumans()[0];
                                                            human.vision.setExplored(game.units.findOne({type: UnitType.ZergHatchery}).getPosition(), true);
                                                        }
                                                        """;

    /**
     * Runs a melee game with the given script for {@link #CHANGE_FRAMES} frames.
     *
     * @param resources the installation resources
     * @param source    the main script
     * @return the state hash of the game at the end
     */
    private static long runChanges(@NotNull InstallationTestResources resources, @NotNull String source) throws IOException {
        try (LiveScriptGameScenario scenario = LiveScriptGameScenario.startMelee(resources.getGameData(), source)) {
            for (int frame = 0; frame < CHANGE_FRAMES; frame++) {
                scenario.stepFrame();
            }

            return scenario.getGame().getEngineGame().computeStateHash();
        }
    }


    @Test
    void players_see_their_own_units_and_a_reveal(@NotNull InstallationTestResources resources) throws IOException {
        try (LiveScriptGameScenario scenario = LiveScriptGameScenario.startMelee(resources.getGameData(), """
                                                                                                          var human;
                                                                                                          var hatchery;
                                                                                                          function onStart() {
                                                                                                              human = game.players.getHumans()[0];
                                                                                                              var commandCenter = game.units.findOne({type: UnitType.TerranCommandCenter, owner: human});
                                                                                                              hatchery = game.units.findOne({type: UnitType.ZergHatchery});
                                                                                                              var own = commandCenter.getPosition();
                                                                                                              var other = hatchery.getPosition();
                                                                                                              var tileX = Math.floor(own.getX() / 32);
                                                                                                              var tileY = Math.floor(own.getY() / 32);
                                                                                                              var bit = 1 << human.getId();
                                                                                                              log.info(human.vision.canSee(own), human.vision.hasExplored(own), human.vision.canSee(other), human.vision.hasExplored(other),
                                                                                                                       core.vision.isVisible(human.getId(), own.getX(), own.getY()), (core.vision.getTileVisibility(tileX, tileY) & bit) === 0,
                                                                                                                       (core.terrain.getTileFlags(tileX, tileY) & 0xFFFF) === core.vision.getTileVisibility(tileX, tileY));
                                                                                                              log.info(commandCenter.isVisibleTo(human), commandCenter.isDetectedBy(human), hatchery.isVisibleTo(human),
                                                                                                                       (core.unit.getVisibilityFlags(commandCenter.getId()) & bit) !== 0, commandCenter.getVisibleTo().indexOf(human) >= 0,
                                                                                                                       core.unit.getDetectionFlags(commandCenter.getId()) >= 0);
                                                                                                              game.vision.reveal(human, other, 10, {air: true});
                                                                                                              log.info(human.vision.canSee(other), human.vision.hasExplored(other));
                                                                                                              try {
                                                                                                                  core.vision.reveal(0x100, 0, 0, 1, true);
                                                                                                              } catch (error) {
                                                                                                                  log.info(error.name);
                                                                                                              }
                                                                                                              try {
                                                                                                                  core.vision.reveal(1, 0, 0, 12, true);
                                                                                                              } catch (error) {
                                                                                                                  log.info(error.name);
                                                                                                              }
                                                                                                          }
                                                                                                          function onFrame() {
                                                                                                              log.info('frame ' + hatchery.isVisibleTo(human));
                                                                                                          }
                                                                                                          function onLocalFrame() {
                                                                                                              log.info('local ' + human.vision.canSee(hatchery.getPosition()));
                                                                                                              try {
                                                                                                                  game.vision.reveal(human, hatchery.getPosition(), 10);
                                                                                                              } catch (error) {
                                                                                                                  log.info('local ' + error.name);
                                                                                                              }
                                                                                                          }
                                                                                                          """)) {
            scenario.stepFrame();
            scenario.runLocalFrame();

            Assertions.assertEquals(List.of("true true false false true true true",
                                            "true true false true true true",
                                            "true true",
                                            "RangeError",
                                            "RangeError",
                                            "frame false",
                                            "frame true",
                                            "local true",
                                            "local TypeError"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void shared_vision_sets_the_relations_and_the_sight_coverage(@NotNull InstallationTestResources resources) throws IOException {
        try (LiveScriptGameScenario scenario = LiveScriptGameScenario.startMelee(resources.getGameData(), """
                                                                                                          var human;
                                                                                                          var computer;
                                                                                                          function ids(players) {
                                                                                                              return players.map(function (player) { return player.getId(); }).join(',');
                                                                                                          }
                                                                                                          function onStart() {
                                                                                                              human = game.players.getHumans()[0];
                                                                                                              computer = game.units.findOne({type: UnitType.ZergHatchery}).getOwner();
                                                                                                              log.info(ids(human.vision.getSharedWith()) === String(human.getId()), core.player.getSharedVision(human.getId()) === 1 << human.getId(),
                                                                                                                       human.vision.isSharedWith(computer));
                                                                                                              human.vision.shareWith(computer, true);
                                                                                                              log.info(ids(human.vision.getSharedWith()) === ids([human, computer].sort(function (a, b) { return a.getId() - b.getId(); })),
                                                                                                                       human.vision.isSharedWith(computer), computer.vision.isSharedWith(human));
                                                                                                              computer.vision.setSharedWith([computer, human]);
                                                                                                              log.info(computer.vision.isSharedWith(human));
                                                                                                          }
                                                                                                          var seen = false;
                                                                                                          function onFrame() {
                                                                                                              seen = seen || game.units.findOne({type: UnitType.ZergHatchery}).isVisibleTo(human);
                                                                                                          }
                                                                                                          function onLocalFrame() {
                                                                                                              log.info('local seen ' + seen);
                                                                                                              try {
                                                                                                                  human.vision.shareWith(computer, false);
                                                                                                              } catch (error) {
                                                                                                                  log.info('local ' + error.name + ' ' + human.vision.isSharedWith(computer));
                                                                                                              }
                                                                                                          }
                                                                                                          """)) {
            for (int frame = 0; frame < VISIBILITY_RESET_FRAMES; frame++) {
                scenario.stepFrame();
            }

            scenario.runLocalFrame();

            Assertions.assertEquals(List.of("true true false",
                                            "true true false",
                                            "true",
                                            "local seen true",
                                            "local TypeError true"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void tile_visibility_writes_and_the_fog_brightness_reach_the_tiles_and_the_display(@NotNull InstallationTestResources resources) throws IOException {
        try (LiveScriptGameScenario scenario = LiveScriptGameScenario.startMelee(resources.getGameData(), """
                                                                                                          var human;
                                                                                                          var other;
                                                                                                          function onStart() {
                                                                                                              human = game.players.getHumans()[0];
                                                                                                              other = game.units.findOne({type: UnitType.ZergHatchery}).getPosition();
                                                                                                              var tileX = Math.floor(other.getX() / 32);
                                                                                                              var tileY = Math.floor(other.getY() / 32);
                                                                                                              var bit = 1 << human.getId();
                                                                                                              var flags = core.terrain.getTileFlags(tileX, tileY);
                                                                                                              log.info(human.vision.hasExplored(other));
                                                                                                              human.vision.setExplored(other, true);
                                                                                                              log.info(human.vision.hasExplored(other), human.vision.canSee(other));
                                                                                                              human.vision.setExplored(other, false);
                                                                                                              log.info(human.vision.hasExplored(other), (core.vision.getTileVisibility(tileX, tileY) & (bit | bit << 8)) === (bit | bit << 8));
                                                                                                              core.vision.setTileVisibility(tileX, tileY, core.vision.getTileVisibility(tileX, tileY) & ~(bit | bit << 8));
                                                                                                              log.info(human.vision.canSee(other), human.vision.hasExplored(other),
                                                                                                                       (core.terrain.getTileFlags(tileX, tileY) & ~0xFFFF) === (flags & ~0xFFFF));
                                                                                                              log.info(game.vision.getFogBrightness());
                                                                                                              game.vision.setFogBrightness(20);
                                                                                                              log.info(core.vision.getFogBrightness());
                                                                                                              [function () { core.vision.setTileVisibility(0, 0, 0x10000); }, function () { core.vision.setTileVisibility(-1, 0, 0); },
                                                                                                               function () { game.players.get(8).vision.setExplored(other, true); },
                                                                                                               function () { core.vision.setFogBrightness(256); }].forEach(function (call) {
                                                                                                                  try {
                                                                                                                      call();
                                                                                                                  } catch (error) {
                                                                                                                      log.info(error.name);
                                                                                                                  }
                                                                                                              });
                                                                                                          }
                                                                                                          function onLocalFrame() {
                                                                                                              game.vision.setFogBrightness(25);
                                                                                                              log.info('local ' + game.vision.getFogBrightness());
                                                                                                              try {
                                                                                                                  human.vision.setExplored(other, false);
                                                                                                              } catch (error) {
                                                                                                                  log.info('local ' + error.name + ' ' + human.vision.hasExplored(other));
                                                                                                              }
                                                                                                          }
                                                                                                          """)) {
            scenario.runLocalFrame();

            Assertions.assertEquals(List.of("false",
                                            "true false",
                                            "false true",
                                            "true true true",
                                            "31",
                                            "20",
                                            "RangeError",
                                            "RangeError",
                                            "RangeError",
                                            "RangeError",
                                            "local 25",
                                            "local TypeError true"), scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertEquals(LOCAL_FOG_BRIGHTNESS, scenario.getGame().getGameContext().getVisibleFogLevel());
        }
    }

    @Test
    void the_explored_brightness_reaches_the_world_view_from_shared_and_local_code(@NotNull InstallationTestResources resources) throws IOException {
        try (LiveScriptGameScenario scenario = LiveScriptGameScenario.startMelee(resources.getGameData(), """
                                                                                                          function onStart() {
                                                                                                              log.info(String(game.vision.getExploredBrightness()));
                                                                                                              game.vision.setExploredBrightness(0);
                                                                                                              log.info(game.vision.getExploredBrightness(), core.vision.getExploredBrightness());
                                                                                                              [function () { game.vision.setExploredBrightness(256); },
                                                                                                               function () { game.vision.setExploredBrightness(-1); },
                                                                                                               function () { game.vision.setExploredBrightness('dark'); },
                                                                                                               function () { game.vision.setExploredBrightness(); }].forEach(function (call) {
                                                                                                                  try {
                                                                                                                      call();
                                                                                                                  } catch (error) {
                                                                                                                      log.info(error.name);
                                                                                                                  }
                                                                                                              });
                                                                                                              game.vision.setExploredBrightness(null);
                                                                                                              log.info(String(game.vision.getExploredBrightness()));
                                                                                                              game.vision.setExploredBrightness(12);
                                                                                                          }
                                                                                                          function onLocalFrame() {
                                                                                                              log.info('local ' + game.vision.getExploredBrightness());
                                                                                                              game.vision.setExploredBrightness(LOCAL_LEVEL);
                                                                                                          }
                                                                                                          """.replace("LOCAL_LEVEL", String.valueOf(LOCAL_EXPLORED_BRIGHTNESS)))) {
            ScriptInputPlugin plugin = new ScriptInputPlugin(scenario::getRuntime, () -> null, scenario.getGame().getInterfaceLink().getLocalView());

            scenario.stepFrame();

            Assertions.assertEquals(SHARED_EXPLORED_BRIGHTNESS, plugin.findExploredFogLevel(), "The plugin gives the shared level.");

            scenario.runLocalFrame();

            Assertions.assertEquals(List.of("null",
                                            "0 0",
                                            "RangeError",
                                            "RangeError",
                                            "TypeError",
                                            "TypeError",
                                            "null",
                                            "local 12"), scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertEquals(LOCAL_EXPLORED_BRIGHTNESS, plugin.findExploredFogLevel(), "Local code sets the level on this machine.");
        }
    }

    @Test
    void a_game_without_a_script_draws_explored_tiles_at_the_native_level() {
        ScriptInputPlugin plugin = new ScriptInputPlugin(() -> null, () -> null, new LocalView());

        Assertions.assertEquals(ScriptGame.NATIVE_EXPLORED_FOG_LEVEL, plugin.findExploredFogLevel());
    }

    @Test
    void sightless_unit_types_reveal_no_tile_to_their_owner(@NotNull InstallationTestResources resources) throws IOException {
        try (LiveScriptGameScenario scenario = LiveScriptGameScenario.startMelee(resources.getGameData(), """
                                                                                                          var human;
                                                                                                          var own;
                                                                                                          function onStart() {
                                                                                                              human = game.players.getHumans()[0];
                                                                                                              own = game.units.findOne({type: UnitType.TerranCommandCenter, owner: human}).getPosition();
                                                                                                              log.info(UnitType.TerranNuclearMissile.isSightless(), UnitType.TerranCommandCenter.isSightless(),
                                                                                                                       human.vision.canSee(own));
                                                                                                              UnitType.TerranCommandCenter.setSightless(true);
                                                                                                              UnitType.TerranSCV.setSightless(true);
                                                                                                              log.info(UnitType.TerranCommandCenter.isSightless(), core.unitType.isSightless(UnitType.TerranSCV.getId()));
                                                                                                              try {
                                                                                                                  core.unitType.setSightless(228, true);
                                                                                                              } catch (error) {
                                                                                                                  log.info(error.name);
                                                                                                              }
                                                                                                          }
                                                                                                          function onLocalFrame() {
                                                                                                              log.info('local ' + human.vision.canSee(own));
                                                                                                              try {
                                                                                                                  UnitType.TerranCommandCenter.setSightless(false);
                                                                                                              } catch (error) {
                                                                                                                  log.info('local ' + error.name + ' ' + UnitType.TerranCommandCenter.isSightless());
                                                                                                              }
                                                                                                          }
                                                                                                          """)) {
            for (int frame = 0; frame < VISIBILITY_RESET_FRAMES; frame++) {
                scenario.stepFrame();
            }

            scenario.runLocalFrame();

            Assertions.assertEquals(List.of("true false true",
                                            "true true",
                                            "RangeError",
                                            "local false",
                                            "local TypeError true"), scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void the_same_sightless_unit_types_give_the_same_game_state(@NotNull InstallationTestResources resources) throws IOException {
        long first = runChanges(resources, SIGHTLESS_CHANGES);
        long second = runChanges(resources, SIGHTLESS_CHANGES);

        Assertions.assertEquals(first, second);
    }

    @Test
    void the_same_reveal_and_shared_vision_give_the_same_game_state(@NotNull InstallationTestResources resources) throws IOException {
        long first = runChanges(resources, CHANGES);
        long second = runChanges(resources, CHANGES);
        long unchanged = runChanges(resources, "");

        Assertions.assertEquals(first, second);
        Assertions.assertNotEquals(first, unchanged);
    }

    @Test
    void the_same_tile_visibility_writes_give_the_same_game_state(@NotNull InstallationTestResources resources) throws IOException {
        long first = runChanges(resources, TILE_CHANGES);
        long second = runChanges(resources, TILE_CHANGES);
        long unchanged = runChanges(resources, "");

        Assertions.assertEquals(first, second);
        Assertions.assertNotEquals(first, unchanged);
    }
}
