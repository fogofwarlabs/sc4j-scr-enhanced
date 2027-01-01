package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives every game its classic game screen ({@link ClassicScreenGraphics}), which also shows the screen pixels of a simulation plugin of the game
 * ({@link ScreenPixelsSource}).
 */
public final class ClassicScreenExtension implements ScrGameExtension {
    /**
     * Finds the screen pixels of a simulation plugin of a game: those of its first plugin that is a {@link ScreenPixelsSource}.
     *
     * @param game the game
     * @return the pixels, or {@code null} if no simulation plugin of the game sets screen pixels
     */
    private static @Nullable ScreenPixels findScreenPixels(@NotNull Game game) {
        ScreenPixelsSource source = game.findSimulationPlugin(ScreenPixelsSource.class);

        return source == null ? null : source.getScreenPixels();
    }


    /**
     * Creates a {@link ClassicScreenExtension} instance.
     */
    public ClassicScreenExtension() {
    }

    /**
     * Creates the extension's plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new game, live,
     * replay or loaded saved game, starts with a new plugin. The simulation plugins of the game exist ({@link Game#findSimulationPlugin}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created {@link ClassicScreenGraphics} instance
     */
    @Override
    public @NotNull ScrGamePlugin createPlugin(@NotNull Game game) {
        return new ClassicScreenGraphics(() -> findScreenPixels(game));
    }
}
