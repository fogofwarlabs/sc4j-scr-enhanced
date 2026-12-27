package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsoleArt;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ClassicConsoleGraphics;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ConsoleSettings;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageFileScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptMapScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Tests the console settings that {@code core.console} and its upper API set in shared and local code on a game without game data.
 */
final class ScriptConsoleCoreTest {
    private static final int MAP_TILE_SIZE = 4;

    private static final int GAS_ICONS = 3;

    /**
     * The two control IDs the control test script sets.
     */
    private static final int CONTROL = 12;
    private static final int OTHER_CONTROL = 13;

    private static final int LARGE_MINIMAP = 192;
    /**
     * The minimap dialog's rectangle the fake client gives: x, y, width, height.
     */
    private static final float @NotNull [] MINIMAP_RECTANGLE = {6, 348.5f, 180, 132};

    /**
     * Defines {@code error(fn)}, which returns the name of the error {@code fn} throws, or {@code "none"}.
     */
    private static final @NotNull String ERROR_FUNCTION = """
                                                          function error(fn) {
                                                              try {
                                                                  fn();
                                                                  return 'none';
                                                              } catch (e) {
                                                                  return e.name;
                                                              }
                                                          }
                                                          """;

    private static @NotNull Game createGame() {
        return Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, 0, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);
    }

    private static @NotNull ScriptResources createResources() throws IOException {
        return ScriptMapScenario.createResources(Map.of("ui/console.png", ImageFileScenario.createPng(), "ui/gas.dds", ImageFileScenario.createDds()));
    }


    @Test
    void console_settings_follow_shared_and_local_code() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), ERROR_FUNCTION + """
                                                                                                 var art = game.map.resources.getImage('ui/console.png');
                                                                                                 var gas = game.map.resources.getImage('ui/gas.dds');
                                                                                                 var minimap = display.console.getControl(ConsoleControl.Minimap);
                                                                                                 minimap.setPosition(10.4, 20.6);
                                                                                                 display.console.getControl(ConsoleControl.CommandCard).setVisible(false);
                                                                                                 display.console.replaceImage(ConsoleImage.Console, art);
                                                                                                 display.console.replaceImage(ConsoleImage.ConsoleRight, art);
                                                                                                 display.console.replaceImage(ConsoleImage.ConsoleTime, gas);
                                                                                                 display.console.setResourceIcon(ResourceType.Gas, gas);
                                                                                                 log.info(minimap === display.console.getControl(ConsoleControl.Minimap), minimap.getControl() === ConsoleControl.Minimap,
                                                                                                          display.console.getControl(ConsoleControl.CommandCard).isVisible(), minimap.isVisible(), display.console.isVisible());
                                                                                                 log.info(error(function () { display.console.setResourceIcon(ResourceType.MineralsAndGas, gas); }),
                                                                                                          error(function () { display.console.getControl(3); }), error(function () { core.console.setDialogVisible(11, true); }),
                                                                                                          error(function () { core.console.replaceImage(7, -1); }), error(function () { core.console.setResourceIcon(7, -1); }));
                                                                                                 log.info(ConsoleImage.getCount(), ConsoleImage.Console.getId(), ConsoleImage.ConsoleLeft.getId(), ConsoleImage.ConsoleCenter.getId(),
                                                                                                          ConsoleImage.ConsoleRight.getId(), ConsoleImage.ConsoleTime.getId(), ConsoleImage.ConsoleApm.getId(),
                                                                                                          ConsoleImage.Conover.getId());
                                                                                                 function onLocalFrame(frame) {
                                                                                                     display.console.setVisible(false);
                                                                                                     display.console.setResourceIcon(ResourceType.Minerals, gas);
                                                                                                     display.console.replaceImage(ConsoleImage.Console, null);
                                                                                                 }
                                                                                                 """, createResources())) {
            scenario.getRuntime().start();

            ConsoleSettings settings = scenario.getRuntime().getConsoleSettings();

            Assertions.assertEquals(List.of("true true false true true", "TypeError TypeError RangeError RangeError RangeError", "7 0 1 2 3 4 5 6"),
                                    scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertTrue(settings.isDialogPositionSet(ScrConsolePlacement.Dialog.MINIMAP));
            Assertions.assertEquals(10, settings.getDialogLeft(ScrConsolePlacement.Dialog.MINIMAP));
            Assertions.assertEquals(21, settings.getDialogTop(ScrConsolePlacement.Dialog.MINIMAP));
            Assertions.assertFalse(settings.isDialogVisible(ScrConsolePlacement.Dialog.COMMAND_CARD));
            Assertions.assertNotNull(settings.getArt(ScrConsoleArt.CONSOLE));
            Assertions.assertSame(settings.getArt(ScrConsoleArt.CONSOLE), settings.getArt(ScrConsoleArt.CONSOLE_RIGHT));
            Assertions.assertNotNull(settings.getArt(ScrConsoleArt.CONSOLE_TIME));
            Assertions.assertNull(settings.getArt(ScrConsoleArt.CONSOLE_LEFT));
            Assertions.assertNull(settings.getResourceIcon(0));

            for (int icon = 1; icon <= GAS_ICONS; icon++) {
                Assertions.assertNotNull(settings.getResourceIcon(icon), "every race's gas icon");
            }

            Assertions.assertNull(settings.getResourceIcon(GAS_ICONS + 1));

            ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);
            ScrConsolePlacement placement = graphics.findConsolePlacement();

            Assertions.assertNotNull(placement);
            Assertions.assertTrue(placement.isDialogHidden(ScrConsolePlacement.Dialog.COMMAND_CARD));
            Assertions.assertEquals(10, placement.getDialogLeft(ScrConsolePlacement.Dialog.MINIMAP));
            Assertions.assertSame(settings.getArt(ScrConsoleArt.CONSOLE), graphics.findConsoleArt(ScrConsoleArt.CONSOLE));
            Assertions.assertFalse(graphics.isConsoleHidden());

            scenario.getRuntime().callLocalFrame(1);

            Assertions.assertTrue(graphics.isConsoleHidden(), "local code sets the local console");
            Assertions.assertNotNull(graphics.findResourceIconPicture(0));
            Assertions.assertNull(graphics.findConsoleArt(ScrConsoleArt.CONSOLE));
            Assertions.assertNotNull(graphics.findConsoleArt(ScrConsoleArt.CONSOLE_RIGHT), "the other files stay");
        }
    }

    @Test
    void console_control_settings_follow_shared_and_local_code_until_restored() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), ERROR_FUNCTION + """
                                                                                                 var card = display.console.getControl(ConsoleControl.CommandCard);
                                                                                                 card.setChildPosition(12, 30.4, -40.6);
                                                                                                 card.setChildVisible(13, false);
                                                                                                 display.console.getControl(ConsoleControl.Minimap).setChildVisible(12, false);
                                                                                                 log.info(error(function () { core.console.setControlVisible(0, 32768, false); }),
                                                                                                          error(function () { core.console.restoreControl(7, 1); }), error(function () { card.restoreChild(-32769); }));
                                                                                                 function onLocalFrame(frame) {
                                                                                                     card.restoreChild(13);
                                                                                                     display.console.getControl(ConsoleControl.Minimap).restoreChild(12);
                                                                                                 }
                                                                                                 """)) {
            scenario.getRuntime().start();

            ConsoleSettings settings = scenario.getRuntime().getConsoleSettings();
            ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);
            ScrConsolePlacement placement = graphics.findConsolePlacement();

            Assertions.assertEquals(List.of("RangeError RangeError RangeError"), scenario.getInfoMessages(), scenario.getLines()::toString);
            Assertions.assertNotNull(placement);
            Assertions.assertEquals(30, placement.getControlLeft(ScrConsolePlacement.Dialog.COMMAND_CARD, CONTROL));
            Assertions.assertEquals(-41, placement.getControlTop(ScrConsolePlacement.Dialog.COMMAND_CARD, CONTROL));
            Assertions.assertTrue(placement.isControlHidden(ScrConsolePlacement.Dialog.COMMAND_CARD, OTHER_CONTROL));
            Assertions.assertTrue(placement.isControlHidden(ScrConsolePlacement.Dialog.MINIMAP, CONTROL));

            scenario.getRuntime().callLocalFrame(1);

            placement = graphics.findConsolePlacement();

            Assertions.assertNotNull(placement);
            Assertions.assertFalse(placement.isControlHidden(ScrConsolePlacement.Dialog.COMMAND_CARD, OTHER_CONTROL), "local code restores the control");
            Assertions.assertEquals(0, placement.getPlacedControls(ScrConsolePlacement.Dialog.MINIMAP).length);
            Assertions.assertArrayEquals(new int[]{CONTROL}, placement.getPlacedControls(ScrConsolePlacement.Dialog.COMMAND_CARD));
        }
    }

    @Test
    void readout_controls_are_only_shown_or_hidden_in_shared_and_local_code() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), ERROR_FUNCTION + """
                                                                                                 var timer = display.console.getControl(ConsoleControl.GameTimer);
                                                                                                 var apm = display.console.getControl(ConsoleControl.Apm);
                                                                                                 var messages = display.console.getControl(ConsoleControl.Messages);
                                                                                                 timer.setVisible(false);
                                                                                                 messages.setVisible(false);
                                                                                                 log.info(ConsoleControl.getCount(), ConsoleControl.GameTimer.getId(), ConsoleControl.Apm.getId(), ConsoleControl.Messages.getId(),
                                                                                                          timer.isVisible(), apm.isVisible(), messages.isVisible(), core.console.isDialogVisible(7));
                                                                                                 log.info(error(function () { timer.setPosition(1, 2); }), error(function () { apm.setChildVisible(1, false); }),
                                                                                                          error(function () { messages.setAnchor(ConsoleAnchor.Right); }), error(function () { core.console.isDialogVisible(11); }));
                                                                                                 function onLocalFrame(frame) {
                                                                                                     apm.setVisible(false);
                                                                                                     messages.setVisible(true);
                                                                                                     timer.setVisible(true);
                                                                                                     log.info(timer.isVisible(), apm.isVisible(), messages.isVisible(), error(function () { apm.getRectangle(); }));
                                                                                                 }
                                                                                                 """)) {
            scenario.getRuntime().start();

            ConsoleSettings settings = scenario.getRuntime().getConsoleSettings();
            ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);
            ScrConsolePlacement placement = graphics.findConsolePlacement();

            Assertions.assertNotNull(placement);
            Assertions.assertTrue(placement.isReadoutHidden(ScrConsolePlacement.Readout.GAME_TIMER));
            Assertions.assertFalse(placement.isReadoutHidden(ScrConsolePlacement.Readout.APM));
            Assertions.assertTrue(placement.isReadoutHidden(ScrConsolePlacement.Readout.MESSAGES));
            Assertions.assertFalse(graphics.isConsoleHidden());

            scenario.getRuntime().callLocalFrame(1);

            placement = graphics.findConsolePlacement();

            Assertions.assertNotNull(placement);
            Assertions.assertFalse(placement.isReadoutHidden(ScrConsolePlacement.Readout.GAME_TIMER), "local code shows the game timer");
            Assertions.assertTrue(placement.isReadoutHidden(ScrConsolePlacement.Readout.APM), "local code hides the APM");
            Assertions.assertFalse(placement.isReadoutHidden(ScrConsolePlacement.Readout.MESSAGES), "local code shows the message lines");
            Assertions.assertEquals(List.of("11 7 8 9 false true false false", "RangeError RangeError RangeError RangeError",
                                            "true false true RangeError"),
                                    scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void the_art_control_is_only_shown_or_hidden_and_the_console_visibility_writes_every_part() throws IOException {
        try (ScriptGameScenario scenario = new ScriptGameScenario(createGame(), ERROR_FUNCTION + """
                                                                                                 var art = display.console.getControl(ConsoleControl.Art);
                                                                                                 var minimap = display.console.getControl(ConsoleControl.Minimap);
                                                                                                 var textBox = display.console.getControl(ConsoleControl.TextBox);
                                                                                                 var messages = display.console.getControl(ConsoleControl.Messages);
                                                                                                 art.setVisible(false);
                                                                                                 log.info(ConsoleControl.Art.getId(), art.isVisible(), core.console.isDialogVisible(10), display.console.isVisible());
                                                                                                 log.info(error(function () { art.setPosition(1, 2); }), error(function () { art.setAnchor(ConsoleAnchor.Right); }),
                                                                                                          error(function () { art.setChildVisible(1, false); }));
                                                                                                 display.console.setVisible(false);
                                                                                                 log.info(display.console.isVisible(), art.isVisible(), minimap.isVisible());
                                                                                                 minimap.setVisible(true);
                                                                                                 log.info(display.console.isVisible());
                                                                                                 textBox.setVisible(true);
                                                                                                 messages.setVisible(true);
                                                                                                 log.info(textBox.isVisible(), messages.isVisible());
                                                                                                 function onLocalFrame(frame) {
                                                                                                     display.console.setVisible(true);
                                                                                                     log.info(display.console.isVisible(), art.isVisible());
                                                                                                 }
                                                                                                 """)) {
            scenario.getRuntime().start();

            ConsoleSettings settings = scenario.getRuntime().getConsoleSettings();
            ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);
            ScrConsolePlacement placement = graphics.findConsolePlacement();

            Assertions.assertNotNull(placement);
            Assertions.assertTrue(placement.isArtHidden());
            Assertions.assertTrue(graphics.isPlayViewFullHeight(), "the hidden art covers no rows");
            Assertions.assertFalse(graphics.isConsoleHidden(), "the minimap, the text box and the message lines are shown");

            scenario.getRuntime().callLocalFrame(1);

            placement = graphics.findConsolePlacement();

            Assertions.assertNotNull(placement);
            Assertions.assertFalse(placement.isArtHidden(), "local code shows every part");
            Assertions.assertFalse(graphics.isPlayViewFullHeight());
            Assertions.assertEquals(List.of("10 false false true", "RangeError RangeError RangeError", "false false false", "true", "true true",
                                            "true true"),
                                    scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }

    @Test
    void anchors_and_the_minimap_size_reach_the_placement_and_local_code_reads_the_drawn_rectangles() throws IOException {
        Game game = createGame();

        try (ScriptGameScenario scenario = new ScriptGameScenario(game, ERROR_FUNCTION + """
                                                                                         var minimap = display.console.getControl(ConsoleControl.Minimap);
                                                                                         minimap.setAnchor(ConsoleAnchor.Right);
                                                                                         display.console.setMinimapSize(192);
                                                                                         log.info(display.console.getMinimapSize(), ConsoleAnchor.Right.getId(), error(function () { display.console.setMinimapSize(0); }),
                                                                                                  error(function () { display.console.setMinimapSize(481); }), error(function () { core.console.setDialogAnchor(4, 3); }),
                                                                                                  error(function () { minimap.setAnchor(2); }), error(function () { minimap.getRectangle(); }),
                                                                                                  error(function () { display.console.getMinimapRectangle(); }));
                                                                                         log.info(ConsoleChild.MinimapArea, ConsoleChild.MinimapDiplomacy, ConsoleChild.CommandCardButton9, ConsoleChild.SelectionQueue1,
                                                                                                  ConsoleChild.SelectionGroup12, ConsoleChild.ResourcesCounter6, ConsoleChild.TextBoxEdit, Object.isFrozen(ConsoleChild));
                                                                                         function onLocalFrame(frame) {
                                                                                             var rectangle = minimap.getRectangle();
                                                                                             var area = minimap.getChildRectangle(1);
                                                                                             var minimapArea = display.console.getMinimapRectangle();
                                                                                             log.info(rectangle === null ? 'none' : rectangle.x + ' ' + rectangle.y + ' ' + rectangle.width + ' ' + rectangle.height + ' ' +
                                                                                                                                    Object.isFrozen(rectangle),
                                                                                                      area === null ? 'none' : area.x + ' ' + area.width, minimap.getChildRectangle(2),
                                                                                                      minimapArea === null ? 'none' : minimapArea.y + ' ' + minimapArea.width);
                                                                                         }
                                                                                         """)) {
            scenario.getRuntime().start();

            ConsoleSettings settings = scenario.getRuntime().getConsoleSettings();
            ScrConsolePlacement placement = new ClassicConsoleGraphics(() -> settings).findConsolePlacement();

            Assertions.assertNotNull(placement);
            Assertions.assertEquals(ScrConsolePlacement.Anchor.RIGHT, placement.getDialogAnchor(ScrConsolePlacement.Dialog.MINIMAP));
            Assertions.assertEquals(ScrConsolePlacement.Anchor.CENTER, placement.getDialogAnchor(ScrConsolePlacement.Dialog.MENU));
            Assertions.assertEquals(LARGE_MINIMAP, placement.getMinimapSize());

            scenario.getRuntime().callLocalFrame(1);

            game.getInterfaceLink().getLocalDisplay().setConsoleRectangles(new LocalDisplay.ConsoleRectangles() {
                @Override
                public boolean findDialogRectangle(ScrConsolePlacement.@NotNull Dialog dialog, float @NotNull [] rectangle) {
                    System.arraycopy(MINIMAP_RECTANGLE, 0, rectangle, 0, rectangle.length);

                    return dialog == ScrConsolePlacement.Dialog.MINIMAP;
                }

                @Override
                public boolean findControlRectangle(ScrConsolePlacement.@NotNull Dialog dialog, int control, float @NotNull [] rectangle) {
                    System.arraycopy(MINIMAP_RECTANGLE, 0, rectangle, 0, rectangle.length);

                    rectangle[2] = LARGE_MINIMAP;

                    return control == 1;
                }
            });

            scenario.getRuntime().callLocalFrame(2);

            Assertions.assertEquals(List.of("192 2 RangeError RangeError RangeError TypeError TypeError TypeError", "1 4 9 2 44 6 7 true",
                                            "none none null none", "6 348.5 180 132 true 6 192 null 348.5 192"),
                                    scenario.getInfoMessages(), scenario.getLines()::toString);
        }
    }
}
