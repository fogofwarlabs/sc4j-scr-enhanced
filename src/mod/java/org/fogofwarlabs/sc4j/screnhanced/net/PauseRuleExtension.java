package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.session.NativePauseRule;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the live games started from a map file the pause rule of SC:R Enhanced ({@link CooldownPauseRule}); a replay and a game loaded from a
 * saved game keep the native rule. The game messages of the rule's pauses come from {@link PauseNoticeExtension}.
 */
public final class PauseRuleExtension implements ScrSimulationExtension {
    /**
     * Creates a {@link PauseRuleExtension} instance.
     */
    public PauseRuleExtension() {
    }

    /**
     * Creates the rule that decides the Pause and Resume commands of a live game instead of the native rule
     * ({@link NativePauseRule}), once, when the game's session starts. The rule of a simulation plugin of
     * the game ({@link ScrSimulationPlugin#findPauseRule()}) comes first; otherwise the first extension
     * in extension order that creates a rule decides. The rule's decisions take part in the simulation ({@link PauseRule}).
     * <p>
     * A live game started from a map file gets a {@link CooldownPauseRule}.
     *
     * @param setup the creation inputs of the game: the game data, the map, the players, the game options and, for a game started from a map file, the map's MPQ archive ({@link GameSetup#getMapArchive()})
     * @return the created rule, or {@code null} for a game not started from a map file
     */
    @Override
    public @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        return setup.getMapArchive() == null ? null : new CooldownPauseRule();
    }
}
