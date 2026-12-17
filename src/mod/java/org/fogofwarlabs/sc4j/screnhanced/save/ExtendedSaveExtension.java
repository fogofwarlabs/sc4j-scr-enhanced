package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Saves a game whose running trigger records are more than the native WORD count holds, or whose simulation plugin saves its state
 * ({@link ExtendedSaveState}), in the extended layout ({@link ExtendedSaveLayout}), and reads the files of that layout; every other game is
 * saved in the native layout.
 */
public final class ExtendedSaveExtension implements ScrSimulationExtension {
    /**
     * The largest number of running trigger records the native layout counts, the largest WORD.
     */
    private static final int MAXIMUM_NATIVE_RECORD_COUNT = 0xFFFF;

    /**
     * Creates an {@link ExtendedSaveExtension} instance.
     */
    public ExtendedSaveExtension() {
    }

    /**
     * Creates the layout a running game is saved in instead of the native layout ({@link NativeSaveLayout}), each time the game is saved
     * ({@link SaveGameUtils#write}); the first extension in extension order that creates a layout decides. A layout's format mark differs from
     * the native mark, and the extension finds the layout again by that mark ({@link #findSaveLayout}) so that its files load.
     * <p>
     * This extension creates the extended layout ({@link ExtendedSaveLayout}) for a game with more than {@code 65535} running trigger records
     * and for a game whose simulation plugin saves its state ({@link ExtendedSaveState}).
     *
     * @param game the running game, after the save was allowed ({@link Game#isSaveAllowed()})
     * @return the created layout, or {@code null} for the next extension's layout or the native layout
     */
    @Override
    public @Nullable SaveLayout createSaveLayout(@NotNull Game game) {
        if (ExtendedSaveLayout.findStateOwner(game) != null) {
            return new ExtendedSaveLayout();
        }

        ScrTriggerContext triggers = game.getTriggerContext();

        return triggers != null && triggers.getSavedRecordCount() > MAXIMUM_NATIVE_RECORD_COUNT ? new ExtendedSaveLayout() : null;
    }

    /**
     * Finds the layout of the saved-game files whose format mark is not the native mark, when a file is read ({@link SaveGameFile#parse}); the
     * first extension in extension order that finds a layout decides.
     * <p>
     * This extension finds the extended layout ({@link ExtendedSaveLayout}) by its mark {@link ExtendedSaveLayout#FORMAT_MARK}.
     *
     * @param formatMark the plain DWORD after the file's banner
     * @return the layout of the files with the mark, or {@code null} if the extension has none
     */
    @Override
    public @Nullable SaveLayout findSaveLayout(int formatMark) {
        return formatMark == ExtendedSaveLayout.FORMAT_MARK ? new ExtendedSaveLayout() : null;
    }
}
