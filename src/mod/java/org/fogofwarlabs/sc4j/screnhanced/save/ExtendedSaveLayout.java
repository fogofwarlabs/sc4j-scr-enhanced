package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugins;
import org.fogofwarlabs.sc4j.scr.game.save.*;
import org.fogofwarlabs.sc4j.scr.game.save.section.TrailerSection;
import org.fogofwarlabs.sc4j.scr.game.save.section.TriggerSection;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The saved-game layout of SC:R Enhanced: the native layout with the format mark {@link #FORMAT_MARK} and the trigger part
 * {@link ExtendedTriggerSection}, which counts the running trigger records in DWORDs.
 * <p>
 * The simulation plugin of a game that saves its state ({@link ExtendedSaveState}) adds the parts {@value #SOURCE_PART} (the script source)
 * and {@value #STATE_PART} (the script state) after the trailer's own parts and reads them back when the game is loaded.
 */
public final class ExtendedSaveLayout implements SaveLayout {
    /**
     * The plain DWORD after the banner of a saved game in this layout, {@code "SCEX"}.
     */
    public static final int FORMAT_MARK = 'S' | 'C' << Byte.SIZE | 'E' << Short.SIZE | 'X' << (Integer.SIZE - Byte.SIZE);

    /**
     * The tag of the trailer part that holds the source of a game's script.
     */
    public static final @NotNull String SOURCE_PART = "SCES";
    /**
     * The tag of the trailer part that holds the state of a game's script.
     */
    public static final @NotNull String STATE_PART = "SCST";

    /**
     * Finds the simulation plugin of a game that saves its state.
     *
     * @param game the game
     * @return the plugin, or {@code null} if no plugin of the game saves its state
     */
    static @Nullable ExtendedSaveState findStateOwner(@NotNull Game game) {
        ScrSimulationPlugins plugins = game.getSimulationPlugins();

        if (plugins == null) {
            return null;
        }

        for (ScrSimulationPlugin plugin : plugins.getPlugins()) {
            if (plugin instanceof ExtendedSaveState owner) {
                return owner;
            }
        }

        return null;
    }


    /**
     * Creates an {@link ExtendedSaveLayout} instance.
     */
    public ExtendedSaveLayout() {
    }

    /**
     * @return the plain DWORD after the banner that marks the files of this layout, {@link #FORMAT_MARK}
     */
    @Override
    public int getFormatMark() {
        return FORMAT_MARK;
    }

    /**
     * Creates the parts between the pool parts and the trailer, in file order.
     * <p>
     * The parts are the native parts ({@link NativeSaveLayout#createWorldParts()}) with {@link ExtendedTriggerSection} in place of
     * {@link TriggerSection}.
     *
     * @return the created game parts
     */
    @Override
    public @NotNull List<@NotNull SaveSection> createWorldParts() {
        List<SaveSection> parts = new ArrayList<>(new NativeSaveLayout().createWorldParts());

        parts.replaceAll(part -> part instanceof TriggerSection ? new ExtendedTriggerSection() : part);

        return parts;
    }

    /**
     * Creates the tagged parts the layout adds after the trailer's own parts ({@link TrailerSection#isModPartTag}). {@link SaveGameUtils#write}
     * calls it before it writes or changes anything. When it throws, the file is written without the parts and the save then fails, so the game
     * changes as on every save.
     * <p>
     * Returns the parts of the game's plugin that saves its state ({@link ExtendedSaveState#createSaveParts}), none without such a plugin.
     *
     * @param context the running game
     * @return the parts by tag, in file order
     * @throws IllegalStateException if the game cannot be saved in the layout: the plugin's state cannot be saved now
     */
    @Override
    public @NotNull Map<@NotNull String, byte @NotNull []> createModParts(@NotNull SaveGameContext context) {
        ExtendedSaveState owner = findStateOwner(context.getGame());

        return owner == null ? Map.of() : owner.createSaveParts(context);
    }

    /**
     * Reads the tagged parts of the layout into a game started from a saved game ({@link SaveGameUtils#read}), after the game structure, the
     * random state and the local relations, before the pool parts.
     * <p>
     * The parts {@value #SOURCE_PART} and {@value #STATE_PART} and a plugin that saves its state must be all present or all absent; the plugin
     * reads the parts the pool parts depend on ({@link ExtendedSaveState#readSavedTables}).
     *
     * @param context the started game
     * @param file    the saved game, whose parts {@link SaveGameFile#readModSection} reads
     * @throws UncheckedIOException if a part is malformed or does not fit the started game
     */
    @Override
    public void readLeadingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
        ExtendedSaveState owner = findStateOwner(context.getGame());

        try {
            boolean source = file.readModSection(SOURCE_PART) != null;
            byte[] state = file.readModSection(STATE_PART);

            if (owner == null && !source && state == null) {
                return;
            }

            if (owner == null || !source || state == null) {
                throw SaveFileReader.createFailure("The saved game's script does not fit the started game.");
            }

            owner.readSavedTables(context, state);
        } catch (IOException exception) {
            throw SaveFileReader.createFailure("The saved game's script cannot be loaded: {0}", exception.getMessage());
        }
    }

    /**
     * Reads the tagged parts of the layout into a game started from a saved game ({@link SaveGameUtils#read}), after the trailer, before the
     * completed Pylons join the provider list.
     * <p>
     * The game's plugin that saves its state reads the rest of its state ({@link ExtendedSaveState#readSavedState}).
     *
     * @param context the started game
     * @param file    the saved game, whose parts {@link SaveGameFile#readModSection} reads
     * @throws UncheckedIOException if a part is malformed or does not fit the started game
     */
    @Override
    public void readTrailingModParts(@NotNull SaveGameContext context, @NotNull SaveGameFile file) {
        ExtendedSaveState owner = findStateOwner(context.getGame());

        if (owner == null) {
            return;
        }

        try {
            owner.readSavedState(context);
        } catch (IOException exception) {
            throw SaveFileReader.createFailure("The saved game's script cannot be loaded: {0}", exception.getMessage());
        }
    }
}
