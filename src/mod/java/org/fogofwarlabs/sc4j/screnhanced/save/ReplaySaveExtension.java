package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSaveRequester;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.function.Supplier;

/**
 * Adds the slash command {@value #COMMAND_NAME} to the replay viewer: it writes the replayed game as a saved game to go on as one of its human
 * players ({@link ScrSaveRequester}), which Load Game continues as a live game. The replay plays on unchanged.
 */
public final class ReplaySaveExtension implements ScrClientExtension {
    /**
     * The name of the command.
     */
    static final @NotNull String COMMAND_NAME = "/save";
    /**
     * The reply outside a replay.
     */
    static final @NotNull String NO_REPLAY_REPLY = "Use /save in a replay; a game is saved with Save Game of its menu.";
    /**
     * The reply to arguments that name no player and no name.
     */
    static final @NotNull String USAGE_REPLY = "Use /save <player> <name>, such as /save 1 before the attack.";

    private static final @NotNull String PLAYER_PATTERN = "[1-8]";
    private static final @NotNull String WORD_SEPARATOR = " ";

    private static @Nullable ScrSaveRequester findRequester(@Nullable ScrPresentation game) {
        return game == null ? null : game.getInterfaceLink().getSaveRequester();
    }

    /**
     * Writes the replayed game as a saved game.
     *
     * @param game      the presentation state of the running game, or {@code null} while none runs
     * @param arguments the words after the command: the player number, {@code 1} up to {@value PlayerTable#PLAYABLE_PLAYER_SLOTS}, and the words of the name
     * @return the reply
     */
    private static @NotNull String saveGame(@Nullable ScrPresentation game, @NotNull String @NotNull [] arguments) {
        ScrSaveRequester requester = findRequester(game);

        if (requester == null) {
            return NO_REPLAY_REPLY;
        }

        if (arguments.length < 2 || !arguments[0].matches(PLAYER_PATTERN)) {
            return USAGE_REPLY;
        }

        int player = Integer.parseInt(arguments[0]);
        String name = String.join(WORD_SEPARATOR, Arrays.copyOfRange(arguments, 1, arguments.length));

        return requester.saveGame(name, player - 1)
               ? "Saved " + name + ". Load it to go on as player " + player + "."
               : "Not saved: player " + player + " must be a human player and the name a valid file name.";
    }


    /**
     * Creates a {@link ReplaySaveExtension} instance.
     */
    public ReplaySaveExtension() {
    }

    /**
     * Registers slash commands of the mod behind the client's own, once, when the client starts. A command runs on the thread that runs and
     * draws the game, in the glue screens as well, where no game runs.
     * <p>
     * Registers {@value #COMMAND_NAME}.
     *
     * @param registry the slash commands of the client
     * @param game     supplies the presentation state of the running game, live or a replay, or {@code null} while none runs
     */
    @Override
    public void registerCommands(@NotNull ConsoleCommandRegistry registry, @NotNull Supplier<@Nullable ScrPresentation> game) {
        registry.register(ConsoleCommand.of(COMMAND_NAME, "<player> <name>", "save the replayed game to go on playing it")
                                        .otherwise("<player> <name>",
                                                   "write the replayed game as a saved game of that player, 1 to 8, which Load Game continues",
                                                   arguments -> saveGame(game.get(), arguments))
                                        .availability("the replay viewer.")
                                        .example("/save 1 before the attack"));
    }
}
