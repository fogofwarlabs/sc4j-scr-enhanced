package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrMessagePlugin;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Gives the games of SC:R Enhanced's pause rule ({@link PauseRuleExtension}), the games started from a map file, the game messages of their
 * pauses and resumes in the client's text language ({@link NetworkText}): a pause and a player's resume name the player, and a resume by the
 * rule names nobody. The rule has no count, so no message shows one.
 */
public final class PauseNoticeExtension implements ScrGameExtension {
    /**
     * The plugin of one game.
     */
    static final class Plugin implements ScrMessagePlugin {
        /**
         * Creates a {@link Plugin} instance.
         */
        Plugin() {
        }

        /**
         * Finds the game message an executed pause or resume shows instead of the native one ({@code strPAUSED_sd} or {@code strRESUMED_s}): a
         * pause and resume of a Pause or Resume command, and a resume by the game's pause rule ({@link PauseNotice#isAutomatic()}). The plugins are
         * asked in extension order until one returns a text.
         *
         * @param notice     the executed pause or resume
         * @param playerName the name of the player whose command executed, empty for an observer and a resume by the rule
         * @param target     the text language of the client
         * @return the message in the text language
         */
        @Override
        public @NotNull String findPauseNoticeText(@NotNull PauseNotice notice, @NotNull String playerName, @NotNull Locale target) {
            if (notice.isPaused()) {
                return NetworkText.PAUSED.format(target, playerName);
            }

            return notice.isAutomatic() ? NetworkText.RESUMED_BY_RULE.get(target) : NetworkText.RESUMED.format(target, playerName);
        }
    }

    /**
     * Creates a {@link PauseNoticeExtension} instance.
     */
    public PauseNoticeExtension() {
    }

    /**
     * Creates the extension's plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new game, live,
     * replay or loaded saved game, starts with a new plugin. The simulation plugins of the game exist ({@link Game#findSimulationPlugin}).
     * <p>
     * A game started from a map file gets a plugin.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} for a game not started from a map file
     */
    @Override
    public @Nullable ScrGamePlugin createPlugin(@NotNull Game game) {
        return game.getSetup().getMapArchive() == null ? null : new Plugin();
    }
}
