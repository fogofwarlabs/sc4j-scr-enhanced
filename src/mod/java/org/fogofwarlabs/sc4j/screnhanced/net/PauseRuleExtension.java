package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the live games started from a map file the pause rule of SC:R Enhanced ({@link CooldownPauseRule}); a replay and a loaded save keep the
 * native rule. The game messages of the rule's pauses come from {@link PauseNoticeExtension}.
 */
public final class PauseRuleExtension implements ScrSimulationExtension {
    /**
     * Creates a {@link PauseRuleExtension} instance.
     */
    public PauseRuleExtension() {
    }

    /**
     * Creates the pause rule of a live game started from a map file.
     *
     * @param setup the creation inputs of the game
     * @return a new pause rule, or {@code null} for a game not started from a map file
     */
    @Override
    public @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        return setup.getMapArchive() == null ? null : new CooldownPauseRule();
    }
}
