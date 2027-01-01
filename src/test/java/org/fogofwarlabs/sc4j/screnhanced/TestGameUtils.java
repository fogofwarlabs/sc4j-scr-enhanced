package org.fogofwarlabs.sc4j.screnhanced;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates games on a small empty map for the tests that start no game.
 */
public final class TestGameUtils {
    private static final int MAP_TILE_SIZE = 4;
    private static final int MAP_TILESET = 0;

    /**
     * Creates a game without game data.
     *
     * @return the created {@link Game} instance
     */
    public static @NotNull Game createGame() {
        return createGame(null);
    }

    /**
     * Creates a game with game data.
     *
     * @param gameData the game data, or {@code null} if the game has none
     * @return the created {@link Game} instance
     */
    public static @NotNull Game createGame(@Nullable GameData gameData) {
        return Game.create(gameData, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, MAP_TILESET, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);
    }


    private TestGameUtils() {
    }
}
