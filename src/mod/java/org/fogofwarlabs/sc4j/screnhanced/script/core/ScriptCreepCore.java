package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepField;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;

/**
 * Defines {@code core.creep}: the routines of the game that add and remove creep, in shared code only. A footprint or a spread scan that leaves
 * the map throws a {@code RangeError}.
 * <p>
 * {@code fill(unitType, x, y)} covers the footprint of a building of the unit type centered at the map position with creep and grows it until
 * no tile is added, as the game does for a building that needs creep ({@link CreepField#fillMoved}). {@code spread(unitType, x, y)} runs one
 * spread step of a creep source of the unit type there ({@link CreepField#spread}): {@code 1} when it added a tile, {@code 2} when it added
 * none and an occupied tile blocked it, else {@code 0}; a type that spreads creep keeps to its ellipse.
 * {@code fillTiles(left, top, width, height)} adds creep to every tile of a rectangle of tiles that can take it, as a finished building adds
 * creep under its footprint ({@link CreepField#fillTile}), row by row from the top left tile, and returns the number of tiles that took creep;
 * a rectangle that leaves the map throws a {@code RangeError}. {@code removeTile(tileX, tileY)} removes the creep of a tile at once and gives
 * back the terrain below it ({@link CreepField#removeTile}). {@code recede(tileX, tileY)} starts the recession of a creep tile as a removed
 * building does ({@link CreepField#recedeTile}): a tile that is not receding, not occupied and not sustained by a grounded Zerg building
 * recedes later at the pace of the recession; it returns {@code false} for a skipped tile and when no recession record is free. Creep that a
 * script adds has no source and stays until a script removes it or makes it recede.
 */
final class ScriptCreepCore {
    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptCreepCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptCreepCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.creep}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("fill", 3, call -> {
            this.scriptGame.checkWritable();

            int unitType = readUnitType(call);
            int x = this.readMapX(call, 1);
            int y = this.readMapY(call, 2);

            try {
                this.requireCreepField().fillMoved(this.scriptGame.getGame(), unitType, x, y);
            } catch (UnsupportedOperationException exception) {
                throw ScriptCoreException.newRangeError("The footprint of the unit type {0} at {1}, {2} leaves the map.", unitType, x, y);
            }

            return null;
        });
        namespace.define("spread", 3, call -> {
            this.scriptGame.checkWritable();

            int unitType = readUnitType(call);
            int x = this.readMapX(call, 1);
            int y = this.readMapY(call, 2);

            try {
                return (double) this.requireCreepField().spread(this.scriptGame.getGame(), unitType, x, y);
            } catch (UnsupportedOperationException exception) {
                throw ScriptCoreException.newRangeError("The spread of the unit type {0} at {1}, {2} leaves the map.", unitType, x, y);
            }
        });
        namespace.define("fillTiles", 4, call -> {
            this.scriptGame.checkWritable();

            int left = call.getInt(0);
            int top = call.getInt(1);
            int width = call.getInt(2);
            int height = call.getInt(3);
            GameMap map = this.getMap();

            if (left < 0 || top < 0 || width < 0 || height < 0 || left > map.getWidth() - width || top > map.getHeight() - height) {
                throw ScriptCoreException.newRangeError("The {0}x{1} tiles at {2}, {3} leave the map.", width, height, left, top);
            }

            CreepField creep = this.requireCreepField();
            int filled = 0;

            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    if (creep.fillTile(this.scriptGame.getGame(), left + column, top + row)) {
                        filled++;
                    }
                }
            }

            return (double) filled;
        });
        namespace.define("removeTile", 2, call -> {
            this.scriptGame.checkWritable();

            int tileX = this.readTileX(call);
            int tileY = this.readTileY(call);

            this.requireCreepField().removeTile(this.scriptGame.getGame(), tileX, tileY);

            return null;
        });
        namespace.define("recede", 2, call -> {
            this.scriptGame.checkWritable();

            int tileX = this.readTileX(call);
            int tileY = this.readTileY(call);
            CreepField creep = this.requireCreepField();

            if (this.scriptGame.getGame().getCreepRecession() == null) {
                throw ScriptCoreException.newTypeError("The game has no creep recession.");
            }

            return creep.recedeTile(this.scriptGame.getGame(), tileX, tileY);
        });
    }

    private static int readUnitType(@NotNull ScriptCall call) throws ScriptException {
        return ScriptCoreUtils.requireId("unit type", call.getInt(0), ScrUnitIds.NONE);
    }

    private int readMapX(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("x", call.getInt(index), this.getMap().getWidth() * TerrainTileset.TILE_SIZE);
    }

    private int readMapY(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("y", call.getInt(index), this.getMap().getHeight() * TerrainTileset.TILE_SIZE);
    }

    private int readTileX(@NotNull ScriptCall call) throws ScriptException {
        return ScriptCoreUtils.requireId("tile x", call.getInt(0), this.getMap().getWidth());
    }

    private int readTileY(@NotNull ScriptCall call) throws ScriptException {
        return ScriptCoreUtils.requireId("tile y", call.getInt(1), this.getMap().getHeight());
    }

    private @NotNull GameMap getMap() {
        return this.scriptGame.getGame().getMap();
    }

    /**
     * @return the creep field of the game
     * @throws ScriptCoreException if the game has no creep field
     */
    private @NotNull CreepField requireCreepField() {
        Game game = this.scriptGame.getGame();
        CreepField creep = game.getCreepField();

        if (creep == null) {
            throw ScriptCoreException.newTypeError("The game has no creep.");
        }

        return creep;
    }
}
