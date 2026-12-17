package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugins;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives every game its classic image graphics ({@link ClassicImageGraphics}), which also draw the image graphics a simulation plugin of the game
 * replaces ({@link ImageReplacementSource}) and parse their anims in the work scope of the mod's run.
 */
public final class ClassicGraphicsExtension implements ScrGameExtension {
    /**
     * Finds the image graphics a simulation plugin of a game replaces: those of its first plugin that is an {@link ImageReplacementSource}.
     *
     * @param game the game
     * @return the replaced image graphics, or {@code null} if no simulation plugin of the game replaces any
     */
    private static @Nullable ImageReplacements findImageReplacements(@NotNull Game game) {
        ScrSimulationPlugins plugins = game.getSimulationPlugins();

        if (plugins == null) {
            return null;
        }

        for (ScrSimulationPlugin plugin : plugins.getPlugins()) {
            if (plugin instanceof ImageReplacementSource source) {
                return source.getImageReplacements();
            }
        }

        return null;
    }


    /**
     * The work scope of the open run, {@code null} while no run is open.
     */
    private volatile @Nullable WorkScope work;

    /**
     * Creates a {@link ClassicGraphicsExtension} instance without an open run.
     */
    public ClassicGraphicsExtension() {
        this.work = null;
    }

    /**
     * Called once when a run of the mod opens, before the run creates a game. The tasks and threads that the extension and its plugins start
     * for the run belong in the run's work scope, which closes after the run.
     * <p>
     * The classic image graphics of the run's games parse their anims in the scope.
     *
     * @param work the work scope of the run
     */
    @Override
    public void onRunOpened(@NotNull WorkScope work) {
        this.work = work;
    }

    /**
     * Called once when the run of the mod closes, after its games and before its work scope closes.
     */
    @Override
    public void onRunClosed() {
        this.work = null;
    }


    /**
     * Creates the extension's plugin of a game, once, when the game's SC:R system attaches; the plugin lives as long as the game, so every new
     * game, live, replay or loaded saved game, starts with a new plugin.
     *
     * @param game the game, attached and not yet initialized
     * @return the created {@link ClassicImageGraphics} instance
     * @throws IllegalStateException if no run of the mod is open
     */
    @Override
    public @NotNull ScrGamePlugin createPlugin(@NotNull Game game) {
        WorkScope runWork = this.work;

        if (runWork == null) {
            throw Exceptions.newIllegalStateException("The classic image graphics of a game need an open run of the mod.");
        }

        return new ClassicImageGraphics(runWork, game.getSpriteSystem()::getImagePool, () -> findImageReplacements(game));
    }
}
