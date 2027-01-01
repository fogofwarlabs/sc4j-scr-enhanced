package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.map.ScrTerrainChanges;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Changes rectangles of tiles of a running game's map for {@code core.terrain} ({@link ScriptTerrainCore}): it queues one change for each tile of a
 * rectangle ({@link ScrTerrainChanges#setTile}). The script's simulation plugin applies the queued changes ({@link ScrTerrainChanges#apply}) at
 * the end of its frame start, before the triggers.
 */
final class ScriptTerrainRectangles {
    private final @NotNull Game game;
    private final @NotNull ScrTerrainChanges changes;

    /**
     * Creates a {@link ScriptTerrainRectangles} instance.
     *
     * @param game    the game whose map changes
     * @param changes the queued tile changes of the game
     */
    ScriptTerrainRectangles(@NotNull Game game, @NotNull ScrTerrainChanges changes) {
        this.game    = game;
        this.changes = changes;
    }

    /**
     * Queues a change of every tile of a rectangle of the map to one tile WORD.
     *
     * @param left   the left column in tiles
     * @param top    the top row in tiles
     * @param width  the width in tiles
     * @param height the height in tiles
     * @param tileId the new tile WORD ({@link TerrainTileset#hasTile})
     * @throws IndexOutOfBoundsException if the rectangle leaves the map
     * @throws IllegalArgumentException  if the tile WORD names no tile of the map's tileset
     * @throws IllegalStateException     if the map has no expanded terrain flags or overlays, or the tileset cannot be loaded
     */
    void fillTiles(int left, int top, int width, int height, int tileId) {
        this.checkRectangle(left, top, width, height);

        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                this.changes.setTile(left + column, top + row, tileId);
            }
        }
    }

    /**
     * Queues the changes that copy the tiles of a rectangle of the map, as {@link ScrTerrainChanges#getTile} reads them, onto the rectangle of
     * the same size at another place; the rectangles may overlap.
     *
     * @param sourceLeft the left column of the copied rectangle in tiles
     * @param sourceTop  the top row of the copied rectangle in tiles
     * @param width      the width in tiles
     * @param height     the height in tiles
     * @param targetLeft the left column of the changed rectangle in tiles
     * @param targetTop  the top row of the changed rectangle in tiles
     * @throws IndexOutOfBoundsException if a rectangle leaves the map
     * @throws IllegalStateException     if the map has no expanded terrain flags or overlays, or the tileset cannot be loaded
     */
    void copyTiles(int sourceLeft, int sourceTop, int width, int height, int targetLeft, int targetTop) {
        this.checkRectangle(sourceLeft, sourceTop, width, height);
        this.checkRectangle(targetLeft, targetTop, width, height);

        int[] tiles = new int[width * height];

        for (int index = 0; index < tiles.length; index++) {
            tiles[index] = this.changes.getTile(sourceLeft + index % width, sourceTop + index / width);
        }

        this.setTiles(targetLeft, targetTop, width, height, tiles);
    }

    /**
     * Queues a change of every tile of a rectangle of the map; nothing is queued when a tile WORD names no tile of the map's tileset.
     *
     * @param left    the left column in tiles
     * @param top     the top row in tiles
     * @param width   the width in tiles
     * @param height  the height in tiles
     * @param tileIds the new tile WORDs of the rectangle, row by row from the top left tile
     * @throws IndexOutOfBoundsException if the rectangle leaves the map
     * @throws IllegalArgumentException  if the number of tile WORDs does not fit the rectangle or a tile WORD names no tile of the tileset
     * @throws IllegalStateException     if the map has no expanded terrain flags or overlays, or the tileset cannot be loaded
     */
    void setTiles(int left, int top, int width, int height, int @NotNull [] tileIds) {
        this.checkRectangle(left, top, width, height);

        if (tileIds.length != width * height) {
            throw Exceptions.newIllegalArgumentException("A rectangle of {0}x{1} tiles takes {2} tiles, not {3}.",
                                                         width, height, width * height, tileIds.length);
        }

        TerrainTileset terrain = this.requireTileset();

        for (int tileId : tileIds) {
            if (!terrain.hasTile(tileId)) {
                throw Exceptions.newIllegalArgumentException("The tile {0} is not a tile of the tileset of the map.", tileId);
            }
        }

        for (int index = 0; index < tileIds.length; index++) {
            this.changes.setTile(left + index % width, top + index / width, tileIds[index]);
        }
    }

    /**
     * Checks that a rectangle of tiles lies inside the map.
     *
     * @throws IndexOutOfBoundsException if the rectangle leaves the map or has a negative size
     */
    private void checkRectangle(int left, int top, int width, int height) {
        GameMap map = this.game.getMap();

        if (left < 0 || top < 0 || width < 0 || height < 0 || left > map.getWidth() - width || top > map.getHeight() - height) {
            throw Exceptions.newIndexOutOfBoundsException("The {0}x{1} tiles at {2}, {3} leave the map.", width, height, left, top);
        }
    }

    /**
     * @return the tileset of the map
     * @throws IllegalStateException if the tileset cannot be loaded
     */
    @NotNull TerrainTileset requireTileset() {
        try {
            return this.game.requireGameData().getTerrainTileset(this.game.getMap().getTileset());
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The tileset of the map cannot be loaded.");
        }
    }
}
