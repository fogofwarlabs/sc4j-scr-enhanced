package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitGroupMovement;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.screnhanced.graphics.TerrainReplacements;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Defines {@code core.terrain}: the tiles of the map by tile coordinates ({@code 32} pixels), as MTXM values ({@code group << 4 | index}, the
 * CV5 group and the tile's index in it).
 * <p>
 * {@code getTile(tileX, tileY)} reads the tile the map has after the changes queued so far, the tile below creep for a tile with creep;
 * {@code getTileFlags(tileX, tileY)} reads the tile's flag DWORD as the game holds it now (the sight bits of {@code core.vision}, walkability,
 * creep, elevation and occupation, {@link MapTileFlags}); {@code hasCreep(tileX, tileY)} tests the creep flag of those flags;
 * {@code setTile(tileX, tileY, value)} queues a change, which the game applies at the end of the script's next frame start, before the
 * triggers, as on a map that had the tile from the start ({@link ScriptTerrainChanges}); {@code fillTiles(left, top, width, height, value)},
 * {@code copyTiles(sourceLeft, sourceTop, width, height, targetLeft, targetTop)} and {@code setTiles(left, top, width, height, values)} queue the
 * changes of a rectangle of tiles in one call, {@code values} an array of values or of objects with a value {@code id}, row by row; a rectangle
 * that leaves the map throws a {@code RangeError}, and nothing is queued when a value names no tile. {@code getTileGroupCount()} is the
 * number of CV5 groups of the map's tileset and {@code isValidTile(value)} tells whether a value names a tile of it. The terrain a value gives
 * a tile: {@code isTileWalkable(value)} (more than twelve of its sixteen mini-tiles are walkable), {@code isTilePartiallyWalkable(value)}
 * (some but not all are), {@code isTileBuildable(value)}, {@code hasTileCreep(value)}, {@code getTileElevation(value)} ({@code 0} low,
 * {@code 1} middle and {@code 2} high ground) and {@code isTileBlockingSight(value)} (a tile that blocks the sight of ground units at every
 * elevation). A coordinate outside the map or a value that names no tile of the tileset throws a {@code RangeError}.
 * <p>
 * The ground of the pathing regions, in map pixels: {@code findWalkablePosition(x, y, fromX, fromY, unitType)} is the position a move command
 * to {@code x, y} gives one ground unit of the type at {@code fromX, fromY}, as {@code [x, y]}: the position itself where the type stands, else
 * walkable ground nearby on the unit's side ({@link UnitGroupMovement#calculateUnitPosition}); {@code isReachable(fromX, fromY, x, y)} tells
 * whether both positions lie in one connected area of the ground, as the routines test it (an unwalkable position lies in an area of its own
 * blocked region). Both read the regions the game has now and throw a {@code TypeError} when the game has none; a position outside the map
 * throws a {@code RangeError}.
 * <p>
 * {@code replaceTileImage(value, imageId)} replaces the picture of the megatile a value shows, for every tile that shows it, with an image
 * ({@code core.resources.getImage}) as wide and high as a multiple of {@code 32} pixels: the HD and HD2 graphics draw the image stretched over
 * the tile with its alpha over the installed tile, the classic graphics its pixels quantized to the tileset palette where they are opaque
 * ({@link TerrainReplacements}). It is called in shared code at the module top level or in {@code onStart} ({@link ScriptGame#isTypeRegistration()});
 * the replacement is presentation and changes no game state.
 */
final class ScriptTerrainCore {
    /**
     * The elevations of {@code getTileElevation}.
     */
    private static final int LOW_GROUND = 0;
    private static final int MIDDLE_GROUND = TerrainTileset.MIDDLE_GROUND_HEIGHT;
    private static final int HIGH_GROUND = TerrainTileset.HIGH_GROUND_HEIGHT;

    /**
     * The mask of the horizontal WORD of a packed position, and the shift of its vertical WORD.
     */
    private static final int WORD_MASK = 0xFFFF;
    private static final int VERTICAL_SHIFT = Short.SIZE;

    /**
     * The name of the property that holds the value of a tile object.
     */
    private static final @NotNull String TILE_ID_PROPERTY = "id";

    private final @NotNull ScriptGame scriptGame;
    private final @NotNull ScriptGraphicsCore graphicsCore;

    /**
     * Creates a {@link ScriptTerrainCore} instance.
     *
     * @param scriptGame   the game binding
     * @param graphicsCore the resources, which read image arguments and convert them to the tileset palette
     */
    ScriptTerrainCore(@NotNull ScriptGame scriptGame, @NotNull ScriptGraphicsCore graphicsCore) {
        this.scriptGame   = scriptGame;
        this.graphicsCore = graphicsCore;
    }

    /**
     * Defines the functions of {@code core.terrain}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getTile", 2, call -> {
            int tileX = this.readTileX(call, 0);
            int tileY = this.readTileY(call, 1);

            return (double) this.getChanges().getTile(tileX, tileY);
        });
        namespace.define("getTileFlags", 2, call -> {
            int tileX = this.readTileX(call, 0);
            int tileY = this.readTileY(call, 1);
            GameMap map = this.scriptGame.getGame().getMap();

            if (!map.hasTileFlags()) {
                throw ScriptCoreException.newTypeError("The map has no tile flags.");
            }

            return (double) Integer.toUnsignedLong(map.getTileFlags(tileX, tileY));
        });
        namespace.define("hasCreep", 2, call -> {
            int tileX = this.readTileX(call, 0);
            int tileY = this.readTileY(call, 1);
            GameMap map = this.scriptGame.getGame().getMap();

            if (!map.hasTileFlags()) {
                throw ScriptCoreException.newTypeError("The map has no tile flags.");
            }

            return (map.getTileFlags(tileX, tileY) & MapTileFlags.HAS_CREEP) != 0;
        });
        namespace.define("setTile", 3, call -> {
            this.scriptGame.checkWritable();

            int tileX = this.readTileX(call, 0);
            int tileY = this.readTileY(call, 1);
            int value = this.readTile(call, 2);

            this.getChanges().setTile(tileX, tileY, value);

            return null;
        });
        namespace.define("fillTiles", 5, call -> {
            this.scriptGame.checkWritable();

            int value = this.readTile(call, 4);

            try {
                this.getChanges().fillTiles(call.getInt(0), call.getInt(1), call.getInt(2), call.getInt(3), value);
            } catch (IndexOutOfBoundsException exception) {
                throw ScriptCoreException.newRangeError(exception.getMessage());
            }

            return null;
        });
        namespace.define("copyTiles", 6, call -> {
            this.scriptGame.checkWritable();

            try {
                this.getChanges().copyTiles(call.getInt(0), call.getInt(1), call.getInt(2), call.getInt(3), call.getInt(4), call.getInt(5));
            } catch (IndexOutOfBoundsException exception) {
                throw ScriptCoreException.newRangeError(exception.getMessage());
            }

            return null;
        });
        namespace.define("setTiles", 5, call -> {
            this.scriptGame.checkWritable();

            int[] values = readTileValues(call, 4);

            try {
                this.getChanges().setTiles(call.getInt(0), call.getInt(1), call.getInt(2), call.getInt(3), values);
            } catch (IndexOutOfBoundsException | IllegalArgumentException exception) {
                throw ScriptCoreException.newRangeError(exception.getMessage());
            }

            return null;
        });
        namespace.define("replaceTileImage", 2, call -> {
            this.scriptGame.checkWritable();

            if (!this.scriptGame.isTypeRegistration()) {
                throw ScriptCoreException.newTypeError("Tile images are replaced at the module top level or in onStart only.");
            }

            int value = this.readTile(call, 0);
            Picture picture = this.graphicsCore.readPicture(call, 1);
            byte[] coverage = new byte[TerrainTileset.TILE_SIZE * TerrainTileset.TILE_SIZE];
            byte[] pixels;

            try {
                pixels = this.graphicsCore.getConverter().quantizeTile(picture, coverage);
            } catch (IllegalArgumentException exception) {
                throw ScriptCoreException.newRangeError(exception.getMessage());
            }

            this.scriptGame.getTerrainReplacements().replaceTile(this.requireTileset().getMegatileId(value), picture, pixels, coverage);

            return null;
        });
        namespace.define("getTileGroupCount", 0, call -> (double) this.requireTileset().getGroupCount());
        namespace.define("isValidTile", 1, call -> {
            int value = call.getInt(0);

            return this.getChanges().isValidTile(value);
        });

        namespace.define("isTileWalkable", 1, call -> (this.readFlags(call) & MapTileFlags.WALKABLE) != 0);
        namespace.define("isTilePartiallyWalkable", 1, call -> (this.readFlags(call) & MapTileFlags.PARTIALLY_WALKABLE) != 0);
        namespace.define("isTileBuildable", 1, call -> (this.readFlags(call) & MapTileFlags.UNBUILDABLE) == 0);
        namespace.define("hasTileCreep", 1, call -> (this.readFlags(call) & MapTileFlags.HAS_CREEP) != 0);
        namespace.define("getTileElevation", 1, call -> {
            int flags = this.readFlags(call);

            if ((flags & MapTileFlags.HIGH) != 0) {
                return (double) HIGH_GROUND;
            }

            return (double) ((flags & MapTileFlags.MIDDLE) != 0 ? MIDDLE_GROUND : LOW_GROUND);
        });
        namespace.define("isTileBlockingSight", 1, call -> (this.readFlags(call) & MapTileFlags.VERY_HIGH) != 0);

        namespace.define("findWalkablePosition", 5, call -> {
            int x = this.readMapX(call, 0);
            int y = this.readMapY(call, 1);
            int fromX = this.readMapX(call, 2);
            int fromY = this.readMapY(call, 3);
            int unitType = ScriptCoreUtils.requireId("unit type", call.getInt(4), ScrUnitIds.NONE);

            this.requireContours();

            int position = UnitGroupMovement.calculateUnitPosition(this.scriptGame.getGame(), unitType, fromX, fromY, x, y);

            return List.of(position & WORD_MASK, position >>> VERTICAL_SHIFT);
        });
        namespace.define("isReachable", 4, call -> {
            int fromX = this.readMapX(call, 0);
            int fromY = this.readMapY(call, 1);
            int x = this.readMapX(call, 2);
            int y = this.readMapY(call, 3);

            return this.requireContours().getRegions().sharesComponent(fromX, fromY, x, y);
        });
    }

    /**
     * Reads an array argument of tile values: numbers, or plain objects whose {@code id} is the value.
     *
     * @throws ScriptException     if the argument is no plain value
     * @throws ScriptCoreException if the argument is not an array or an element is neither an integer nor an object with an integer {@code id}
     */
    private static int @NotNull [] readTileValues(@NotNull ScriptCall call, int index) throws ScriptException {
        Object argument = call.isUndefined(index) ? null : call.getPlainValue(index);

        if (!(argument instanceof List<?> elements)) {
            throw ScriptCoreException.newTypeError("Argument {0} is not an array.", index + 1);
        }

        int[] values = new int[elements.size()];

        for (int element = 0; element < values.length; element++) {
            Object value = elements.get(element);

            if (value instanceof Map<?, ?> tile) {
                value = tile.get(TILE_ID_PROPERTY);
            }

            double number = value instanceof Number numeric ? numeric.doubleValue() : Double.NaN;

            if ((int) number != number) {
                throw ScriptCoreException.newTypeError("Element {0} of argument {1} is not a tile value.", element, index + 1);
            }

            values[element] = (int) number;
        }

        return values;
    }

    private @NotNull ScriptTerrainChanges getChanges() {
        return this.scriptGame.getTerrainChanges();
    }

    private int readTileX(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("tile x", call.getInt(index), this.scriptGame.getGame().getMap().getWidth());
    }

    private int readTileY(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("tile y", call.getInt(index), this.scriptGame.getGame().getMap().getHeight());
    }

    private int readMapX(@NotNull ScriptCall call, int index) throws ScriptException {
        int width = this.scriptGame.getGame().getMap().getWidth() * TerrainTileset.TILE_SIZE;

        return ScriptCoreUtils.requireId("x", call.getInt(index), width);
    }

    private int readMapY(@NotNull ScriptCall call, int index) throws ScriptException {
        int height = this.scriptGame.getGame().getMap().getHeight() * TerrainTileset.TILE_SIZE;

        return ScriptCoreUtils.requireId("y", call.getInt(index), height);
    }

    /**
     * @return the terrain contours the game has now
     * @throws ScriptCoreException if the game has no pathing regions
     */
    private @NotNull TerrainContours requireContours() {
        TerrainContours contours = this.scriptGame.getGame().getPathSystem().getTerrainContours();

        if (contours == null) {
            throw ScriptCoreException.newTypeError("The game has no pathing regions.");
        }

        return contours;
    }

    /**
     * Reads a tile value argument.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument names no tile of the map's tileset
     */
    private int readTile(@NotNull ScriptCall call, int index) throws ScriptException {
        int value = call.getInt(index);

        if (!this.getChanges().isValidTile(value)) {
            throw ScriptCoreException.newRangeError("The tile {0} is not a tile of the tileset of the map.", value);
        }

        return value;
    }

    /**
     * Reads the terrain flags a tile value argument gives a tile.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument names no tile of the map's tileset
     */
    private int readFlags(@NotNull ScriptCall call) throws ScriptException {
        return this.getChanges().getTerrainFlags(this.readTile(call, 0));
    }

    private @NotNull TerrainTileset requireTileset() {
        Game game = this.scriptGame.getGame();

        try {
            return game.requireGameData().getTerrainTileset(game.getMap().getTileset());
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The tileset of the map cannot be loaded.");
        }
    }
}
