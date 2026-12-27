package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the slash command that saves a replayed game to go on as one of its players: the player and name it asks the client for, and its
 * refusals without a replay and of other arguments.
 */
final class ReplaySaveExtensionTest {
    private static final int HELP_PAGE_LINES = 10;
    private static final int MAP_TILE_SIZE = 4;

    private static @NotNull String run(@Nullable Game game, @NotNull String line) {
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(HELP_PAGE_LINES);

        ScrClientExtensionUtils.registerCommands(registry, () -> game == null ? null : new ScrPresentation(game));

        return registry.run(line);
    }

    private static @NotNull Game createGame() {
        return Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, 0, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);
    }


    @Test
    void save_should_ask_for_the_player_and_the_name() {
        Game game = createGame();
        List<String> requests = new ArrayList<>();

        game.getInterfaceLink().setSaveRequester((name, playerSlot) -> requests.add(playerSlot + " " + name));

        Assertions.assertEquals("Saved before the attack. Load it to go on as player 2.", run(game, "/save 2 before the attack"));
        Assertions.assertEquals(List.of("1 before the attack"), requests);
    }

    @Test
    void save_should_refuse_a_game_without_a_replay_and_other_arguments() {
        Game game = createGame();

        Assertions.assertEquals(ReplaySaveExtension.NO_REPLAY_REPLY, run(null, "/save 1 name"));
        Assertions.assertEquals(ReplaySaveExtension.NO_REPLAY_REPLY, run(game, "/save 1 name"));

        game.getInterfaceLink().setSaveRequester((name, playerSlot) -> false);

        Assertions.assertEquals(ReplaySaveExtension.USAGE_REPLY, run(game, "/save 9 name"));
        Assertions.assertEquals(ReplaySaveExtension.USAGE_REPLY, run(game, "/save 1"));
        Assertions.assertTrue(run(game, "/save 1 name").startsWith("Not saved"));
    }
}
