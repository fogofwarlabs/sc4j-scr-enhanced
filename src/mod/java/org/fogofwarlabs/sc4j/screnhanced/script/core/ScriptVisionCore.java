package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNull;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.visibility.SightCoverage;
import org.jetbrains.annotations.NotNull;

/**
 * Defines {@code core.vision}: the sight of the players on the tiles of the map.
 * <p>
 * {@code getTileVisibility(tileX, tileY)} reads the low WORD of a tile's flags: bit {@code p} is set while player {@code p} does not see the
 * tile, bit {@code 8 + p} while player {@code p} has not explored it. The game marks every tile unseen every hundred frames and the sight of
 * the units clears the bits again; the explored bits stay clear. {@code setTileVisibility(tileX, tileY, bits)} replaces the low WORD of one
 * tile as an EUD write does ({@link GameMap#setTileVisibility}), in shared code only: the visible bits last until the game marks the tiles unseen
 * or the units' sight clears them, the explored bits stay. {@code isVisible(player, x, y)} and {@code isExplored(player, x, y)} test the
 * tile at a map position as the visibility system does. {@code reveal(players, x, y, sightRange, air)} runs the native sight routine of a unit
 * ({@link SightCoverage#reveal}) for the players of a bit mask ({@code 0} to {@value #MAXIMUM_REVEAL_MASK}) with a sight range from {@code 0} to
 * {@value SightCoverage#DESCRIPTOR_COUNT} minus one: an air reveal sees over the terrain, a ground reveal not over higher ground; what it reveals
 * stays seen until the next time the game marks the tiles unseen.
 * <p>
 * {@code getFogBrightness()} and {@code setFogBrightness(level)} read and store the fog brightness of visible tiles, the byte EUD writes change
 * (default {@code 0x1F}, full brightness): the world's fog draws visible tiles at this level, explored tiles at half of it and unexplored tiles
 * black; the minimap does not use it. They are presentation: they run in shared and local code and change no game state.
 * {@code getExploredBrightness()} and {@code setExploredBrightness(level)} read and store the fog brightness of explored tiles that are not
 * visible, {@code 0} to {@value #MAXIMUM_FOG_BRIGHTNESS} ({@code 0} draws them black as unexplored tiles), or {@code null} for the native
 * brightness, half of the fog brightness of visible tiles. They are presentation of the world view as well, in shared and local code; the
 * script keeps the value, and a replay of the game shows it again.
 */
final class ScriptVisionCore {
    /**
     * The largest player mask of a reveal: players {@code 0} to {@code 7}.
     */
    private static final int MAXIMUM_REVEAL_MASK = 0xFF;

    /**
     * The largest fog brightness of visible and explored tiles, a byte.
     */
    private static final int MAXIMUM_FOG_BRIGHTNESS = 0xFF;

    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptVisionCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptVisionCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.vision}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getTileVisibility", 2, call -> {
            GameMap map = this.requireTileFlags();
            int tileX = ScriptCoreUtils.requireId("tile x", call.getInt(0), map.getWidth());
            int tileY = ScriptCoreUtils.requireId("tile y", call.getInt(1), map.getHeight());

            return (double) (map.getTileFlags(tileX, tileY) & MapTileFlags.NOT_VISIBLE_OR_EXPLORED);
        });
        namespace.define("setTileVisibility", 3, call -> {
            this.scriptGame.checkWritable();

            GameMap map = this.requireTileFlags();
            int tileX = ScriptCoreUtils.requireId("tile x", call.getInt(0), map.getWidth());
            int tileY = ScriptCoreUtils.requireId("tile y", call.getInt(1), map.getHeight());
            int bits = call.getInt(2);

            if (bits < 0 || bits > MapTileFlags.NOT_VISIBLE_OR_EXPLORED) {
                throw ScriptCoreException.newRangeError("The visibility bits {0} are not from 0 to {1}.", bits, MapTileFlags.NOT_VISIBLE_OR_EXPLORED);
            }

            map.setTileVisibility(tileX, tileY, bits);

            return null;
        });
        namespace.define("getFogBrightness", 0, call -> (double) this.scriptGame.getGame().getGameContext().getVisibleFogLevel());
        namespace.define("setFogBrightness", 1, call -> {
            int level = call.getInt(0);

            if (level < 0 || level > MAXIMUM_FOG_BRIGHTNESS) {
                throw ScriptCoreException.newRangeError("The fog brightness {0} is not from 0 to {1}.", level, MAXIMUM_FOG_BRIGHTNESS);
            }

            this.scriptGame.getGame().getGameContext().setVisibleFogLevel(level);

            return null;
        });
        namespace.define("getExploredBrightness", 0, call -> {
            int level = this.scriptGame.getExploredFogLevel();

            return level == ScriptGame.NATIVE_EXPLORED_FOG_LEVEL ? ScriptNull.INSTANCE : level;
        });
        namespace.define("setExploredBrightness", 1, call -> {
            if (call.isNull(0)) {
                this.scriptGame.setExploredFogLevel(ScriptGame.NATIVE_EXPLORED_FOG_LEVEL);

                return null;
            }

            int level = call.getInt(0);

            if (level < 0 || level > MAXIMUM_FOG_BRIGHTNESS) {
                throw ScriptCoreException.newRangeError("The explored brightness {0} is not from 0 to {1}.", level, MAXIMUM_FOG_BRIGHTNESS);
            }

            this.scriptGame.setExploredFogLevel(level);

            return null;
        });
        namespace.define("isVisible", 3, call -> {
            int player = this.readPlayer(call);
            int x = call.getInt(1);
            int y = call.getInt(2);

            this.requireTileFlags();

            return this.getVisibility().isVisible(this.scriptGame.getGame().getEngineGame().getPlayer(player), x, y);
        });
        namespace.define("isExplored", 3, call -> {
            int player = this.readPlayer(call);
            int x = call.getInt(1);
            int y = call.getInt(2);

            this.requireTileFlags();

            return this.getVisibility().isExplored(this.scriptGame.getGame().getEngineGame().getPlayer(player), x, y);
        });
        namespace.define("reveal", 5, call -> {
            this.scriptGame.checkWritable();

            int mask = call.getInt(0);
            int x = call.getInt(1);
            int y = call.getInt(2);
            int sightRange = ScriptCoreUtils.requireId("sight range", call.getInt(3), SightCoverage.DESCRIPTOR_COUNT);
            boolean air = call.getBoolean(4);
            Game game = this.scriptGame.getGame();
            SightCoverage sight = game.getSightCoverage();

            if (mask < 0 || mask > MAXIMUM_REVEAL_MASK) {
                throw ScriptCoreException.newRangeError("The player mask {0} is not from 0 to {1}.", mask, MAXIMUM_REVEAL_MASK);
            }

            if (sight == null) {
                throw ScriptCoreException.newTypeError("The game has no sight coverage.");
            }

            this.requireTileFlags();
            sight.reveal(game, (short) x, (short) y, air, mask, sightRange);

            return null;
        });
    }

    private @NotNull VisibilitySystem getVisibility() {
        return this.scriptGame.getGame().getEngineGame().getSystem(VisibilitySystem.KEY);
    }

    private int readPlayer(@NotNull ScriptCall call) throws ScriptException {
        return ScriptCoreUtils.requireId("player", call.getInt(0), PlayerTable.PLAYER_SLOTS);
    }

    /**
     * @return the map of the game
     * @throws ScriptCoreException if the map has no tile flags
     */
    private @NotNull GameMap requireTileFlags() {
        GameMap map = this.scriptGame.getGame().getMap();

        if (!map.hasTileFlags()) {
            throw ScriptCoreException.newTypeError("The map has no tile flags.");
        }

        return map;
    }
}
