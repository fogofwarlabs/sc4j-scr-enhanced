package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.map.ScrTerrainChanges;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitGroupMovement;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.screnhanced.graphics.TerrainReplacements;
import org.jetbrains.annotations.NotNull;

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
 * triggers, as on a map that had the tile from the start ({@link ScrTerrainChanges}); {@code fillTiles(left, top, width, height, value)},
 * {@code copyTiles(sourceLeft, sourceTop, width, height, targetLeft, targetTop)} and {@code setTiles(left, top, width, height, values)} queue the
 * changes of a rectangle of tiles in one call, {@code values} an array of values or of objects with a value {@code id}, row by row; a rectangle
 * that leaves the map throws a {@code RangeError}, and nothing is queued when a value names no tile. {@code getTileGroupCount()} is the
 * number of CV5 groups of the map's tileset and {@code isValidTile(value)} returns whether a value names a tile of it. The terrain a value gives
 * a tile: {@code isTileWalkable(value)} (more than twelve of its sixteen mini-tiles are walkable), {@code isTilePartiallyWalkable(value)}
 * (some but not all are), {@code isTileBuildable(value)}, {@code hasTileCreep(value)}, {@code getTileElevation(value)} ({@code 0} low,
 * {@code 1} middle and {@code 2} high ground) and {@code isTileBlockingSight(value)} (a tile that blocks the sight of ground units at every
 * elevation). A coordinate outside the map or a value that names no tile of the tileset throws a {@code RangeError}.
 * <p>
 * The ground of the pathing regions, in map pixels: {@code findWalkablePosition(x, y, fromX, fromY, unitType)} is the position a move command
 * to {@code x, y} gives one ground unit of the type at {@code fromX, fromY}, as {@code [x, y]}: the position itself where the type stands, else
 * walkable ground nearby on the unit's side ({@link UnitGroupMovement#calculateUnitPosition}); {@code isReachable(fromX, fromY, x, y)} returns
 * whether both positions lie in one connected area of the ground, as the routines test it (an unwalkable position lies in an area of its own
 * blocked region). Both read the regions the game has now and throw a {@code TypeError} when the game has none; a position outside the map
 * throws a {@code RangeError}.
 * <p>
 * {@code replaceTileImage(value, imageId)} replaces the picture of the megatile a value shows, for every tile that shows it, with an image
 * ({@code core.resources.getImage}) as wide and high as a multiple of {@code 32} pixels: the HD and HD2 graphics draw the image stretched over
 * the tile with its alpha over the installed tile, SD its pixels quantized to the tileset palette where they are opaque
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

    /**
     * Reads an array argument of tile values: numbers, or plain objects whose {@code id} is the value.
     *
     * @throws ScriptException        if the argument is no plain value
     * @throws ScriptRefusalException if the argument is not an array or an element is neither an integer nor an object with an integer {@code id}
     */
    private static int @NotNull [] readTileValues(@NotNull ScriptCall call, int index) throws ScriptException {
        Object argument = call.isUndefined(index) ? null : call.findPlainValue(index);

        if (!(argument instanceof List<?> elements)) {
            throw ScriptRefusalException.newTypeError("Argument {0} is not an array.", index + 1);
        }

        int[] values = new int[elements.size()];

        for (int element = 0; element < values.length; element++) {
            Object value = elements.get(element);

            if (value instanceof Map<?, ?> tile) {
                value = tile.get(TILE_ID_PROPERTY);
            }

            double number = value instanceof Number numeric ? numeric.doubleValue() : Double.NaN;

            if (!ScriptCoreUtils.isInteger(number)) {
                throw ScriptRefusalException.newTypeError("Element {0} of argument {1} is not a tile value.", element, index + 1);
            }

            values[element] = (int) number;
        }

        return values;
    }


    private final @NotNull ScriptGame scriptGame;
    private final @NotNull ScriptGraphicsCore graphicsCore;

    private final @NotNull ScriptTerrainRectangles rectangles;

    /**
     * Creates a {@link ScriptTerrainCore} instance.
     *
     * @param scriptGame   the game binding
     * @param graphicsCore the resources, which read image arguments and convert them to the tileset palette
     */
    ScriptTerrainCore(@NotNull ScriptGame scriptGame, @NotNull ScriptGraphicsCore graphicsCore) {
        this.scriptGame   = scriptGame;
        this.graphicsCore = graphicsCore;

        this.rectangles = new ScriptTerrainRectangles(scriptGame.getGame(), scriptGame.getTerrainChanges());
    }

    /**
     * Defines the functions of {@code core.terrain}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getTile", 2, call -> {
            int tileX = ScriptCoreUtils.readTileX(call, 0, this.getMap());
            int tileY = ScriptCoreUtils.readTileY(call, 1, this.getMap());

            return (double) this.scriptGame.getTerrainChanges().getTile(tileX, tileY);
        });
        namespace.defineFunction("getTileFlags", 2, call -> (double) Integer.toUnsignedLong(this.readMapTileFlags(call)));
        namespace.defineFunction("hasCreep", 2, call -> (this.readMapTileFlags(call) & MapTileFlags.HAS_CREEP) != 0);
        namespace.defineFunction("setTile", 3, call -> {
            this.scriptGame.checkWritable();

            int tileX = ScriptCoreUtils.readTileX(call, 0, this.getMap());
            int tileY = ScriptCoreUtils.readTileY(call, 1, this.getMap());
            int value = this.readTile(call, 2);

            this.scriptGame.getTerrainChanges().setTile(tileX, tileY, value);

            return null;
        });
        namespace.defineFunction("fillTiles", 5, call -> {
            this.scriptGame.checkWritable();

            int value = this.readTile(call, 4);

            try {
                this.rectangles.fillTiles(call.getInt(0), call.getInt(1), call.getInt(2), call.getInt(3), value);
            } catch (IndexOutOfBoundsException exception) {
                throw ScriptRefusalException.newRangeError(exception.getMessage());
            }

            return null;
        });
        namespace.defineFunction("copyTiles", 6, call -> {
            this.scriptGame.checkWritable();

            try {
                this.rectangles.copyTiles(call.getInt(0), call.getInt(1), call.getInt(2), call.getInt(3), call.getInt(4), call.getInt(5));
            } catch (IndexOutOfBoundsException exception) {
                throw ScriptRefusalException.newRangeError(exception.getMessage());
            }

            return null;
        });
        namespace.defineFunction("setTiles", 5, call -> {
            this.scriptGame.checkWritable();

            int[] values = readTileValues(call, 4);

            try {
                this.rectangles.setTiles(call.getInt(0), call.getInt(1), call.getInt(2), call.getInt(3), values);
            } catch (IndexOutOfBoundsException | IllegalArgumentException exception) {
                throw ScriptRefusalException.newRangeError(exception.getMessage());
            }

            return null;
        });
        namespace.defineFunction("replaceTileImage", 2, call -> {
            this.scriptGame.checkWritable();

            if (!this.scriptGame.isTypeRegistration()) {
                throw ScriptRefusalException.newTypeError("Tile images are replaced at the module top level or in onStart only.");
            }

            int value = this.readTile(call, 0);
            Picture picture = this.graphicsCore.readPicture(call, 1);
            byte[] coverage = new byte[TerrainTileset.TILE_SIZE * TerrainTileset.TILE_SIZE];
            byte[] pixels;

            try {
                pixels = this.graphicsCore.getConverter().quantizeTile(picture, coverage);
            } catch (IllegalArgumentException exception) {
                throw ScriptRefusalException.newRangeError(exception.getMessage());
            }

            this.scriptGame.getTerrainReplacements().replaceTile(this.rectangles.requireTileset().getMegatileId(value), picture, pixels, coverage);

            return null;
        });
        namespace.defineFunction("getTileGroupCount", 0, call -> (double) this.rectangles.requireTileset().getGroupCount());
        namespace.defineFunction("isValidTile", 1, call -> {
            int value = call.getInt(0);

            return this.rectangles.requireTileset().hasTile(value);
        });

        namespace.defineFunction("isTileWalkable", 1, call -> (this.readFlags(call) & MapTileFlags.WALKABLE) != 0);
        namespace.defineFunction("isTilePartiallyWalkable", 1, call -> (this.readFlags(call) & MapTileFlags.PARTIALLY_WALKABLE) != 0);
        namespace.defineFunction("isTileBuildable", 1, call -> (this.readFlags(call) & MapTileFlags.UNBUILDABLE) == 0);
        namespace.defineFunction("hasTileCreep", 1, call -> (this.readFlags(call) & MapTileFlags.HAS_CREEP) != 0);
        namespace.defineFunction("getTileElevation", 1, call -> {
            int flags = this.readFlags(call);

            if ((flags & MapTileFlags.HIGH) != 0) {
                return (double) HIGH_GROUND;
            }

            return (double) ((flags & MapTileFlags.MIDDLE) != 0 ? MIDDLE_GROUND : LOW_GROUND);
        });
        namespace.defineFunction("isTileBlockingSight", 1, call -> (this.readFlags(call) & MapTileFlags.VERY_HIGH) != 0);

        namespace.defineFunction("findWalkablePosition", 5, call -> {
            int x = ScriptCoreUtils.readMapX(call, 0, this.getMap());
            int y = ScriptCoreUtils.readMapY(call, 1, this.getMap());
            int fromX = ScriptCoreUtils.readMapX(call, 2, this.getMap());
            int fromY = ScriptCoreUtils.readMapY(call, 3, this.getMap());
            int unitType = ScriptCoreUtils.readUnitType(call, 4);

            this.scriptGame.requireTerrainContours();

            int position = UnitGroupMovement.calculateUnitPosition(this.scriptGame.getGame(), unitType, fromX, fromY, x, y);

            return List.of(position & WORD_MASK, position >>> VERTICAL_SHIFT);
        });
        namespace.defineFunction("isReachable", 4, call -> {
            int fromX = ScriptCoreUtils.readMapX(call, 0, this.getMap());
            int fromY = ScriptCoreUtils.readMapY(call, 1, this.getMap());
            int x = ScriptCoreUtils.readMapX(call, 2, this.getMap());
            int y = ScriptCoreUtils.readMapY(call, 3, this.getMap());

            return this.scriptGame.requireTerrainContours().getRegions().sharesComponent(fromX, fromY, x, y);
        });
    }

    /**
     * Reads a tile value argument.
     *
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no tile of the map's tileset
     */
    private int readTile(@NotNull ScriptCall call, int index) throws ScriptException {
        int value = call.getInt(index);

        if (!this.rectangles.requireTileset().hasTile(value)) {
            throw ScriptRefusalException.newRangeError("The tile {0} is not a tile of the tileset of the map.", value);
        }

        return value;
    }

    /**
     * Reads the flags the map has now at the tile of the first two arguments.
     *
     * @throws ScriptException        if an argument is not an integer
     * @throws ScriptRefusalException if the tile is outside the map or the map has no tile flags
     */
    private int readMapTileFlags(@NotNull ScriptCall call) throws ScriptException {
        int tileX = ScriptCoreUtils.readTileX(call, 0, this.getMap());
        int tileY = ScriptCoreUtils.readTileY(call, 1, this.getMap());

        return this.scriptGame.requireTileFlags().getTileFlags(tileX, tileY);
    }

    /**
     * Reads the terrain flags a tile value argument gives a tile ({@link TerrainTileset#expandTileFlags}), before the bottom border rule.
     *
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no tile of the map's tileset
     */
    private int readFlags(@NotNull ScriptCall call) throws ScriptException {
        int[] tiles = {this.readTile(call, 0)};

        return this.rectangles.requireTileset().expandTileFlags(tiles)[0];
    }

    private @NotNull GameMap getMap() {
        return this.scriptGame.getGame().getMap();
    }
}
