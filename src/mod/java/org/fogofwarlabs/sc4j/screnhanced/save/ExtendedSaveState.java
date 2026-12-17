package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.scr.game.save.SaveGameContext;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Map;

/**
 * A simulation plugin whose state goes into saved games of the extended layout ({@link ExtendedSaveLayout}) as tagged trailer parts: a game
 * that such a plugin runs is saved in that layout ({@link ExtendedSaveExtension}), and the plugin of a game loaded from such a file reads the
 * parts back.
 */
public interface ExtendedSaveState {
    /**
     * Creates the tagged trailer parts of the plugin's state, before anything of the game is written or changed.
     *
     * @param context the running game
     * @return the parts by tag, in file order
     * @throws IllegalStateException if the state cannot be saved now
     */
    @NotNull Map<@NotNull String, byte @NotNull []> createSaveParts(@NotNull SaveGameContext context);

    /**
     * Reads the parts of the state that the pool parts of a saved game depend on, after the game structure, the random state and the local
     * relations and before the pool parts.
     *
     * @param context   the started game
     * @param statePart the data of the saved game's state part ({@link ExtendedSaveLayout#STATE_PART})
     * @throws IOException if the part is malformed or does not fit the started game
     */
    void readSavedTables(@NotNull SaveGameContext context, byte @NotNull [] statePart) throws IOException;

    /**
     * Reads the rest of the state after the trailer, before the completed Pylons join the provider list.
     *
     * @param context the started game
     * @throws IOException if the state does not fit the started game
     */
    void readSavedState(@NotNull SaveGameContext context) throws IOException;
}
