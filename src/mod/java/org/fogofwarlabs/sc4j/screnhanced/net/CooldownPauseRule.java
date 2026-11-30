package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.session.PauseState;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * The pause rule of SC:R Enhanced. In a network game with more than one human present a human player pauses any number of times, but again only
 * 30 seconds of game time after the end of the player's own last pause, counted in played frames; frames do not run while the game is paused,
 * so the wait is played time. The player who paused resumes at any time, the others after 10 seconds of executed turn steps, and the game
 * resumes by itself after 60 seconds of executed turn steps; the turn steps continue while the game is paused and count in seconds at the turn
 * rate in effect. Outside a network game, and with one human present (the other players computers or departed), a player pauses and resumes
 * with no limit, as in single player.
 * <p>
 * The rule's state changes only when a pause or resume executes, so every peer decides the same; it is not part of the game's saved or hashed
 * state.
 */
public final class CooldownPauseRule implements PauseRule {
    /**
     * The game time after the end of a player's own pause before the player pauses again, in milliseconds.
     */
    private static final int PAUSE_COOLDOWN_MILLISECONDS = 30_000;
    /**
     * The played frames after the end of a player's own pause before the player pauses again: the game clock counts every frame as a frame of
     * the Fastest speed.
     */
    private static final int PAUSE_COOLDOWN_FRAMES = PAUSE_COOLDOWN_MILLISECONDS / GameSpeed.FASTEST_DURATION;
    /**
     * The seconds of executed turn steps after a pause before a player other than the pausing one resumes.
     */
    private static final int RESUME_GRACE_SECONDS = 10;
    /**
     * The seconds of executed turn steps after which a pause ends by itself.
     */
    private static final int MAXIMUM_PAUSE_SECONDS = 60;
    /**
     * The end frame of a player that has not paused yet.
     */
    private static final int NO_FRAME = -1;

    /**
     * Tests whether the game counts its pauses: a network game with more than one human present.
     *
     * @param state the game's pause view
     * @return {@code true} if the cooldown, the resume grace and the maximum pause apply, {@code false} otherwise
     */
    private static boolean isLimited(@NotNull PauseState state) {
        return state.isNetworkGame() && state.getPresentHumanCount() > 1;
    }

    /**
     * The frame at which each player slot's own last pause ended, {@link #NO_FRAME} for none.
     */
    private final int @NotNull [] pauseEndFrames;
    /**
     * The executed turn steps at the start of the pause in effect.
     */
    private long pauseStartTurnSteps;

    /**
     * Creates a {@link CooldownPauseRule} instance in which no player has paused yet.
     */
    public CooldownPauseRule() {
        this.pauseEndFrames      = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.pauseStartTurnSteps = 0L;

        Arrays.fill(this.pauseEndFrames, NO_FRAME);
    }

    /**
     * Tells whether a player's Pause command pauses the running game.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender, {@code -1} for an observer
     * @return {@code true} outside a network game, and in one for a human slot with one human present or whose cooldown has passed;
     *         {@code false} otherwise
     */
    @Override
    public boolean mayPause(@NotNull PauseState state, int slot) {
        if (!state.isNetworkGame()) {
            return true;
        }

        if (!state.isHumanSlot(slot)) {
            return false;
        }

        if (!isLimited(state)) {
            return true;
        }

        int endFrame = this.pauseEndFrames[slot];

        return endFrame == NO_FRAME || state.getFrame() - endFrame >= PAUSE_COOLDOWN_FRAMES;
    }

    /**
     * Tells whether a player's Resume command resumes the paused game.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender, {@code -1} for an observer
     * @return {@code true} for the pausing player, for a pause no player's command made, without a limit and once the resume grace has passed;
     *         {@code false} otherwise
     */
    @Override
    public boolean mayResume(@NotNull PauseState state, int slot) {
        int pausingSlot = state.getPausingSlot();

        if (!isLimited(state) || pausingSlot == PauseState.NO_SLOT || slot == pausingSlot) {
            return true;
        }

        return this.hasPausedFor(state, RESUME_GRACE_SECONDS);
    }

    /**
     * Called when a player's Pause command paused the game; the view names the player as the pausing slot. The pause starts at the view's turn
     * steps.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the sender
     */
    @Override
    public void onPaused(@NotNull PauseState state, int slot) {
        this.pauseStartTurnSteps = state.getTurnSteps();
    }

    /**
     * Called when the game resumed, before the view clears the pausing slot. The pausing player's cooldown starts at the view's frame.
     *
     * @param state the game's pause view
     * @param slot  the command slot of the player whose Resume command resumed the game, {@code -1} for an observer or a resume by the rule
     *              ({@link #shouldResume})
     */
    @Override
    public void onResumed(@NotNull PauseState state, int slot) {
        int pausingSlot = state.getPausingSlot();

        if (pausingSlot >= 0 && pausingSlot < this.pauseEndFrames.length) {
            this.pauseEndFrames[pausingSlot] = state.getFrame();
        }
    }

    /**
     * Tells whether the game resumes by itself, asked once per executed turn step while a Pause command's pause is in effect, after the step's
     * commands.
     *
     * @param state the game's pause view, counting the step
     * @return {@code true} if the pause is limited and lasted the maximum pause, {@code false} otherwise
     */
    @Override
    public boolean shouldResume(@NotNull PauseState state) {
        return isLimited(state) && state.getPausingSlot() != PauseState.NO_SLOT && this.hasPausedFor(state, MAXIMUM_PAUSE_SECONDS);
    }

    /**
     * @param slot the player slot
     * @return {@link PauseNotice#UNCOUNTED}: the rule has no count
     */
    @Override
    public int getPausesLeft(int slot) {
        return PauseNotice.UNCOUNTED;
    }

    /**
     * Tests whether the turn steps since the start of the pause in effect reach a number of seconds at the turn rate in effect.
     *
     * @param state   the game's pause view
     * @param seconds the seconds
     * @return {@code true} if the pause lasted the seconds, {@code false} otherwise
     */
    private boolean hasPausedFor(@NotNull PauseState state, int seconds) {
        return state.getTurnSteps() - this.pauseStartTurnSteps >= (long) seconds * state.getTurnRate();
    }
}
