package org.fogofwarlabs.sc4j.screnhanced.translation;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrKeyInput;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Gives every game the plugin that hands the presses and releases of the key that shows the original texts to the key of the run
 * ({@link OriginalTextKey#getShared()}). The plugin consumes no key, so the game and the later plugins still see it.
 */
public final class OriginalTextKeyExtension implements ScrGameExtension {
    /**
     * The plugin of one game.
     */
    static final class Plugin implements ScrGamePlugin {
        private final @NotNull OriginalTextKey key;
        private final @NotNull LocalInterfaceState localInterface;
        private final @NotNull BooleanSupplier gameEnded;

        /**
         * Creates a {@link Plugin} instance.
         *
         * @param key            the key that shows the original texts
         * @param localInterface the local interface state of the game
         * @param gameEnded      tells whether the game has ended
         */
        Plugin(@NotNull OriginalTextKey key, @NotNull LocalInterfaceState localInterface, @NotNull BooleanSupplier gameEnded) {
            this.key            = key;
            this.localInterface = localInterface;
            this.gameEnded      = gameEnded;
        }

        /**
         * Holds or releases the key that shows the original texts.
         *
         * @param input the key input
         * @return {@code false}, so the key reaches the later plugins and the game
         */
        @Override
        public boolean onKeyInput(@NotNull ScrKeyInput input) {
            if (input.getVirtualKey() != OriginalTextKey.VIRTUAL_KEY) {
                return false;
            }

            if (input.isPressed()) {
                this.key.press(this.localInterface, this.gameEnded);
            } else {
                this.key.release();
            }

            return false;
        }
    }

    /**
     * Creates the extension's plugin of a game, once, when the game's SC:R system attaches; the plugin lives as long as the game, so every new
     * game, live, replay or loaded saved game, starts with a new plugin.
     * <p>
     * Releases the key of the run, so the key starts released in every new game.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin
     */
    @Override
    public @NotNull ScrGamePlugin createPlugin(@NotNull Game game) {
        OriginalTextKey key = OriginalTextKey.getShared();

        key.release();

        return new Plugin(key, game.getInterfaceLink().getLocalInterface(), () -> game.getEnd() != null);
    }
}
