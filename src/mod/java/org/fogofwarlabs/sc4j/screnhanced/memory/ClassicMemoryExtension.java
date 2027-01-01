package org.fogofwarlabs.sc4j.screnhanced.memory;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.jetbrains.annotations.NotNull;

/**
 * Gives every game its classic memory ({@link ClassicMemory}).
 */
public final class ClassicMemoryExtension implements ScrSimulationExtension {
    /**
     * The installed resource icons.
     */
    private static final @NotNull String RESOURCE_ICONS_FILE = "game/icons.grp";

    /**
     * Creates a {@link ClassicMemoryExtension} instance.
     */
    public ClassicMemoryExtension() {
    }

    /**
     * Creates the extension's memory source of a game, once, when the game is created, before the simulation plugins. The source provides its
     * regions when the game's EUD address space is created.
     * <p>
     * The source is the game's classic memory, with the resource icons of the game's installation.
     *
     * @param game the game, attached and not yet initialized
     * @return the created {@link ClassicMemory} instance
     */
    @Override
    public @NotNull ClassicMemorySource createMemorySource(@NotNull Game game) {
        return new ClassicMemory(() -> {
            GameData data = game.getGameData();

            if (data == null) {
                throw Exceptions.newIOException("The game has no game data.");
            }

            return data.readInstalledFile(RESOURCE_ICONS_FILE);
        });
    }
}
