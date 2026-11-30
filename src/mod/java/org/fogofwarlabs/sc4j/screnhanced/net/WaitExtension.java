package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.fogofwarlabs.sc4j.scr.game.session.WaitRule;
import org.fogofwarlabs.sc4j.scr.game.session.WaitingLink;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Gives every game SC:R Enhanced's handling of its network waiting-for-players dialog: the countdown holds while a connection reopens
 * ({@link ReconnectWaitRule}), the line of an awaited player without a connection shows its state in the client's text language
 * ({@link NetworkText}), and the dialog's Leave button ({@value #LEAVE_CONTROL}, which the mod's own {@code rez/timeout.ui.json} adds) leaves the
 * game as the game menu's Quit Mission does, at any time.
 */
public final class WaitExtension implements ScrGameExtension {
    /**
     * The control identifier of the Leave button of the mod's {@code timeout} dialog.
     */
    public static final int LEAVE_CONTROL = 3;

    /**
     * The plugin of one game.
     */
    static final class Plugin implements ScrGamePlugin {
        private final @NotNull ReconnectWaitRule waitRule;

        /**
         * Creates a {@link Plugin} instance.
         */
        Plugin() {
            this.waitRule = new ReconnectWaitRule();
        }

        /**
         * Finds the rule of the network game's waiting dialog countdown instead of the native rule.
         *
         * @return the rule that holds the countdown while a connection reopens
         */
        @Override
        public @NotNull WaitRule findWaitRule() {
            return this.waitRule;
        }

        /**
         * Finds the line the waiting-for-players dialog shows for an awaited player instead of the native line, the player's name.
         *
         * @param name   the player's name
         * @param link   the state of the connection to the player
         * @param target the text language of the client
         * @return the name with the state while the connection reopens or is not there, or {@code null} for the name while it is there
         */
        @Override
        public @Nullable String findWaitingPlayerText(@NotNull String name, @NotNull WaitingLink link, @NotNull Locale target) {
            return switch (link) {
                case CONNECTING -> NetworkText.RECONNECTING.format(target, name);
                case NO_CONNECTION -> NetworkText.NO_CONNECTION.format(target, name);
                case CONNECTED -> null;
            };
        }

        /**
         * Called when the local player presses a control of the waiting-for-players dialog other than its Drop Players button.
         *
         * @param control   the control identifier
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
     * Creates the plugin of a game.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin
     */
    @Override
    public @NotNull ScrGamePlugin createPlugin(@NotNull Game game) {
        return new Plugin();
    }
}
