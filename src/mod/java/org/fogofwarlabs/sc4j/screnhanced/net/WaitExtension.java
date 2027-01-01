package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrWaitDialogPlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Gives every game SC:R Enhanced's handling of its network waiting-for-players dialog: the line of an awaited player without a connection
 * shows its state in the client's text language ({@link NetworkText}), and the dialog's Leave button ({@value #LEAVE_CONTROL}, which the mod's
 * own {@code rez/timeout.ui.json} adds) leaves the game as the game menu's Quit Mission does, at any time.
 */
public final class WaitExtension implements ScrGameExtension {
    /**
     * The control ID of the Leave button of the mod's {@code timeout} dialog.
     */
    public static final int LEAVE_CONTROL = 3;

    /**
     * The plugin of one game.
     */
    static final class Plugin implements ScrWaitDialogPlugin {
        /**
         * Creates a {@link Plugin} instance.
         */
        Plugin() {
        }

        /**
         * Finds the line the waiting-for-players dialog shows for an awaited player instead of the native line, the player's name. The client
         * asks for every shown line while the dialog is open; the plugins are asked in extension order until one returns a text.
         *
         * @param name            the player's name
         * @param connectionState the state of the connection to the player
         * @param target          the text language of the client
         * @return the name with the state while the connection reopens or is not there, or {@code null} for the name while it is there
         */
        @Override
        public @Nullable String findWaitingPlayerText(@NotNull String name, @NotNull ConnectionState connectionState, @NotNull Locale target) {
            return switch (connectionState) {
                case CONNECTING -> NetworkText.RECONNECTING.format(target, name);
                case DISCONNECTED -> NetworkText.NO_CONNECTION.format(target, name);
                case CONNECTED -> null;
            };
        }

        /**
         * Called when the local player presses a control of the waiting-for-players dialog ({@code timeout}) other than its Drop Players button,
         * for example a button a mod adds to the dialog through its resources. The plugins see a press in extension order until one consumes it.
         *
         * @param control   the control ID
         * @param requester the network actions of the local player
         * @return {@code true} for the Leave button, which leaves the game, {@code false} otherwise
         */
        @Override
        public boolean onWaitDialogPress(int control, @NotNull ScrNetworkRequester requester) {
            if (control != LEAVE_CONTROL) {
                return false;
            }

            requester.leaveGame();

            return true;
        }
    }

    /**
     * Creates a {@link WaitExtension} instance.
     */
    public WaitExtension() {
    }

    /**
     * Creates the extension's plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new game, live,
     * replay or loaded saved game, starts with a new plugin. The simulation plugins of the game exist ({@link Game#findSimulationPlugin}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin
     */
    @Override
    public @NotNull ScrGamePlugin createPlugin(@NotNull Game game) {
        return new Plugin();
    }
}
