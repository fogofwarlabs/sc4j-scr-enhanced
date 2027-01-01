package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.map.ScrTerrainChanges;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;

/**
 * Tests that {@link ScriptTerrainRectangles} queues the tile changes of rectangles of the map of a live melee game.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScriptTerrainRectanglesTest {
    private static final int MAXIMUM_TILE_ID = 0xFFFF;

    @Test
    void copy_tiles_should_queue_the_tiles_read_before_the_copy(@NotNull InstallationTestResources resources) throws IOException {
        try (LiveScriptGameScenario scenario = LiveScriptGameScenario.startMelee(resources.getGameData(), "")) {
            Game game = scenario.getGame();
            ScrTerrainChanges changes = new ScrTerrainChanges(game);
            ScriptTerrainRectangles rectangles = new ScriptTerrainRectangles(game, changes);
            int first = changes.getTile(0, 0);
            int second = changes.getTile(1, 0);
            int third = changes.getTile(2, 0);

            rectangles.copyTiles(0, 0, 2, 1, 1, 0);

            Assertions.assertEquals(first, changes.getTile(0, 0));
            Assertions.assertEquals(first, changes.getTile(1, 0));
            Assertions.assertEquals(second, changes.getTile(2, 0), "an overlapping copy reads the tiles before it changes them");

            rectangles.setTiles(0, 1, 3, 1, new int[]{third, second, first});

            Assertions.assertEquals(third, changes.getTile(0, 1));
            Assertions.assertEquals(first, changes.getTile(2, 1));
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> rectangles.fillTiles(game.getMap().getWidth() - 1, 0, 2, 1, first));
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> rectangles.copyTiles(0, 0, 1, 1, 0, game.getMap().getHeight()));
            Assertions.assertThrows(IllegalArgumentException.class, () -> rectangles.setTiles(0, 0, 2, 1, new int[]{first}));
            Assertions.assertThrows(IllegalArgumentException.class, () -> rectangles.setTiles(0, 2, 2, 1, new int[]{first, MAXIMUM_TILE_ID + 1}));

            int lastColumn = game.getMap().getWidth() - 1;

            Assertions.assertEquals(game.getMap().getTerrainTileId(lastColumn), changes.getTile(lastColumn, 0), "a refused rectangle queues nothing");
            Assertions.assertEquals(game.getMap().getTerrainTileId(2 * game.getMap().getWidth()), changes.getTile(0, 2),
                                    "a rectangle with an invalid tile queues nothing");
        }
    }
}
