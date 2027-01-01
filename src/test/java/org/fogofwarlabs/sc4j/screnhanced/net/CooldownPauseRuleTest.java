package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.session.PauseState;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Checks the cooldown, grace and maximum pause of {@link CooldownPauseRule}, its deterministic decisions, and its state after a restore and in a
 * rollback session game.
 */
final class CooldownPauseRuleTest {
    /**
     * 30 seconds of game time at the 42 milliseconds of a Fastest frame.
     */
    private static final int COOLDOWN_FRAMES = 714;
    private static final int TURN_RATE = 8;
    private static final int FAST_TURN_RATE = 12;
    /**
     * 10 and 60 seconds of turn steps at {@link #TURN_RATE}.
     */
    private static final int GRACE_TURN_STEPS = 80;
    private static final int MAXIMUM_PAUSE_TURN_STEPS = 480;
    /**
     * 10 seconds of turn steps at {@link #FAST_TURN_RATE}.
     */
    private static final int FAST_GRACE_TURN_STEPS = 120;

    private static final int FIRST_PLAYER = 0;
    private static final int SECOND_PLAYER = 1;
    private static final int COMPUTER_PLAYER = 2;
    private static final int OBSERVER = -1;
    private static final int TWO_HUMANS = 0b11;
    private static final int ONE_HUMAN = 0b1;

    private static final int START_FRAME = 1000;
    private static final int LONG_PAUSE_TURN_STEPS = 5000;
    private static final int GAME_COUNT = 2;
    private static final int PLAYED_TURN_STEPS = 2000;
    /**
     * The frames a turn step runs while the game is not paused.
     */
    private static final int FRAMES_PER_TURN_STEP = 2;

    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String GAME_NAME = "cooldown";
    private static final int SEED = 0xC001D;
    /**
     * The network player IDs of the peers: the second peer runs ahead and runs ticks again when the commands of the first peer arrive.
     */
    private static final int @NotNull [] PLAYER_IDS = {0, 1};
    private static final int LEADING_PEER = 1;
    private static final int PAUSING_PEER = 0;
    /**
     * The tick both peers run to, the tick the leading peer then runs to alone before its pause, and the game loops it runs at most for each of
     * its pause and its resume to execute, waiting loops included.
     */
    private static final int PAUSE_TICK = 40;
    private static final int LEADING_PAUSE_TICK = 41;
    private static final int MAXIMUM_LEADING_LOOPS = 12;
    private static final int PAUSED_TICK = 100;
    private static final int RESUMED_TICK = 160;
    private static final int PAUSED_AGAIN_TICK = 220;
    private static final int RESUMED_AGAIN_TICK = 280;
    private static final int LAST_TICK = 340;

    /**
     * A pause view whose values the test sets.
     */
    private static final class TestPauseState implements PauseState {
        private boolean networkGame;

        private int humanSlots;
        private int presentHumanSlots;
        private int pausingSlot;

        private long turnSteps;
        private int frame;
        private int turnRate;

        private TestPauseState(int humanSlots) {
            this.networkGame = true;

            this.humanSlots        = humanSlots;
            this.presentHumanSlots = humanSlots;
            this.pausingSlot       = NO_SLOT;

            this.turnSteps = 0L;
            this.frame     = START_FRAME;
            this.turnRate  = TURN_RATE;
        }

        @Override
        public boolean isNetworkGame() {
            return this.networkGame;
        }

        @Override
        public boolean isHumanSlot(int slot) {
            return slot >= 0 && (this.humanSlots & 1 << slot) != 0;
        }

        @Override
        public boolean isHumanPresent(int slot) {
            return slot >= 0 && (this.presentHumanSlots & 1 << slot) != 0;
        }

        @Override
        public int getPresentHumanCount() {
            return Integer.bitCount(this.presentHumanSlots);
        }

        @Override
        public int getPausingSlot() {
            return this.pausingSlot;
        }

        @Override
        public long getTurnSteps() {
            return this.turnSteps;
        }

        @Override
        public int getFrame() {
            return this.frame;
        }

        @Override
        public int getTurnRate() {
            return this.turnRate;
        }
    }

    /**
     * Runs a Pause command as the live game does: when the rule lets the sender pause, the view names the sender and the rule receives the pause.
     *
     * @return {@code true} if the game paused, {@code false} otherwise
     */
    private static boolean pause(@NotNull CooldownPauseRule rule, @NotNull TestPauseState state, int slot) {
        if (state.pausingSlot != PauseState.NO_SLOT || !rule.mayPause(state, slot)) {
            return false;
        }

        state.pausingSlot = slot;
        rule.onPaused(state, slot);

        return true;
    }

    /**
     * Runs a Resume command, or a resume by the rule for slot {@code -1}, as the live game does: the rule receives the resume before the view clears
     * the pausing slot.
     */
    private static void resume(@NotNull CooldownPauseRule rule, @NotNull TestPauseState state, int slot) {
        rule.onResumed(state, slot);

        state.pausingSlot = PauseState.NO_SLOT;
    }

    /**
     * Runs Resume commands of a player while paused, one per turn step, until the rule allows the player to resume.
     *
     * @return the turn steps the pause lasted
     */
    private static long resumeWhenAllowed(@NotNull CooldownPauseRule rule, @NotNull TestPauseState state, int slot) {
        long start = state.turnSteps;

        while (!rule.mayResume(state, slot)) {
            state.turnSteps++;
        }

        resume(rule, state, slot);

        return state.turnSteps - start;
    }

    /**
     * Runs turn steps while paused, asking the rule after each whether the game resumes by itself.
     *
     * @return the turn steps the pause lasted
     */
    private static long waitForResume(@NotNull CooldownPauseRule rule, @NotNull TestPauseState state) {
        long start = state.turnSteps;

        do {
            state.turnSteps++;
        } while (!rule.shouldResume(state));

        resume(rule, state, OBSERVER);

        return state.turnSteps - start;
    }

    /**
     * Plays turn steps of a two-player game in which both players press Pause and Resume in a fixed pattern, and lists every decision.
     */
    private static @NotNull List<String> playPressingGame() {
        CooldownPauseRule rule = new CooldownPauseRule();
        TestPauseState state = new TestPauseState(TWO_HUMANS);
        List<String> decisions = new ArrayList<>();

        for (int step = 0; step < PLAYED_TURN_STEPS; step++) {
            state.turnSteps++;

            int presser = step % 3 == 0 ? FIRST_PLAYER : SECOND_PLAYER;

            if (step % 7 == 0) {
                decisions.add(step + " pause " + presser + " " + pause(rule, state, presser));
            } else if (step % 5 == 0 && state.pausingSlot != PauseState.NO_SLOT) {
                boolean allowed = rule.mayResume(state, presser);

                if (allowed) {
                    resume(rule, state, presser);
                }

                decisions.add(step + " resume " + presser + " " + allowed);
            }

            if (state.pausingSlot != PauseState.NO_SLOT) {
                if (rule.shouldResume(state)) {
                    resume(rule, state, OBSERVER);
                    decisions.add(step + " resumed");
                }
            } else {
                state.frame += FRAMES_PER_TURN_STEP;
            }
        }

        return decisions;
    }

    /**
     * Runs game loops of the leading peer alone until a condition holds, at most {@value #MAXIMUM_LEADING_LOOPS}.
     */
    private static void stepLeadingUntil(@NotNull SessionMapGameScenario scenario, @NotNull BooleanSupplier condition, @NotNull String message) {
        for (int loop = 0; loop < MAXIMUM_LEADING_LOOPS && !condition.getAsBoolean(); loop++) {
            scenario.step(LEADING_PEER);
        }

        Assertions.assertTrue(condition.getAsBoolean(), message);
    }

    /**
     * Checks that every peer is paused or running as expected, the paused peers at the frame of the first peer.
     */
    private static void assertPaused(@NotNull SessionMapGameScenario scenario, boolean paused, @NotNull String message) {
        for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
            Assertions.assertEquals(paused, scenario.getLiveGame(peer).isPaused(), "peer " + peer + ": " + message);

            if (paused) {
                Assertions.assertEquals(scenario.getGame(0).getCurrentFrame(), scenario.getGame(peer).getCurrentFrame(),
                                        "peer " + peer + ": " + message);
            }
        }
    }


    @Test
    void cooldown_counts_played_frames_and_not_the_time_paused() {
        CooldownPauseRule rule = new CooldownPauseRule();
        TestPauseState state = new TestPauseState(TWO_HUMANS);

        Assertions.assertTrue(pause(rule, state, FIRST_PLAYER));

        // Turn steps run while paused, frames do not.
        state.turnSteps += LONG_PAUSE_TURN_STEPS;
        resume(rule, state, FIRST_PLAYER);

        Assertions.assertFalse(rule.mayPause(state, FIRST_PLAYER), "the long pause does not count toward the cooldown");
        Assertions.assertTrue(rule.mayPause(state, SECOND_PLAYER), "the cooldown is the pausing player's own");

        state.frame = START_FRAME + COOLDOWN_FRAMES - 1;

        Assertions.assertFalse(rule.mayPause(state, FIRST_PLAYER));

        state.frame = START_FRAME + COOLDOWN_FRAMES;

        Assertions.assertTrue(pause(rule, state, FIRST_PLAYER), "30 seconds of played frames after the pause ended");
        Assertions.assertEquals(PauseNotice.UNCOUNTED, rule.getPausesLeft(FIRST_PLAYER));
    }

    @Test
    void network_game_allows_only_human_players_to_pause() {
        CooldownPauseRule rule = new CooldownPauseRule();
        TestPauseState state = new TestPauseState(TWO_HUMANS);

        Assertions.assertFalse(rule.mayPause(state, COMPUTER_PLAYER));
        Assertions.assertFalse(rule.mayPause(state, OBSERVER));

        state.networkGame = false;

        Assertions.assertTrue(rule.mayPause(state, OBSERVER), "outside a network game every player pauses");
    }

    @Test
    void one_human_present_pauses_and_resumes_without_limit() {
        CooldownPauseRule rule = new CooldownPauseRule();
        TestPauseState state = new TestPauseState(TWO_HUMANS);

        // The other human departed.
        state.presentHumanSlots = ONE_HUMAN;

        for (int pause = 0; pause < GAME_COUNT; pause++) {
            Assertions.assertTrue(pause(rule, state, FIRST_PLAYER), "no cooldown");

            state.turnSteps += LONG_PAUSE_TURN_STEPS;

            Assertions.assertFalse(rule.shouldResume(state), "no maximum pause");

            resume(rule, state, FIRST_PLAYER);
        }

        Assertions.assertTrue(pause(rule, state, FIRST_PLAYER));
        Assertions.assertTrue(rule.mayResume(state, OBSERVER), "no resume grace");
    }

    @Test
    void pausing_player_resumes_at_once_and_the_others_after_the_grace() {
        CooldownPauseRule rule = new CooldownPauseRule();
        TestPauseState state = new TestPauseState(TWO_HUMANS);

        Assertions.assertTrue(pause(rule, state, FIRST_PLAYER));
        Assertions.assertTrue(rule.mayResume(state, FIRST_PLAYER));
        Assertions.assertEquals(GRACE_TURN_STEPS, resumeWhenAllowed(rule, state, SECOND_PLAYER));

        // The grace counts at the turns per second in effect.
        state.frame += COOLDOWN_FRAMES;
        state.turnRate = FAST_TURN_RATE;

        Assertions.assertTrue(pause(rule, state, FIRST_PLAYER));
        Assertions.assertEquals(FAST_GRACE_TURN_STEPS, resumeWhenAllowed(rule, state, OBSERVER));
    }

    @Test
    void pause_ends_by_itself_after_the_maximum_pause() {
        CooldownPauseRule rule = new CooldownPauseRule();
        TestPauseState state = new TestPauseState(TWO_HUMANS);

        Assertions.assertFalse(rule.shouldResume(state), "no pause in effect");
        Assertions.assertTrue(pause(rule, state, SECOND_PLAYER));
        Assertions.assertEquals(MAXIMUM_PAUSE_TURN_STEPS, waitForResume(rule, state));
        Assertions.assertFalse(rule.mayPause(state, SECOND_PLAYER), "a pause the rule ended starts the cooldown");
    }

    @Test
    void two_games_fed_the_same_turns_decide_the_same() {
        List<String> first = playPressingGame();
        List<String> second = playPressingGame();

        Assertions.assertTrue(first.contains("0 pause 0 true"));
        Assertions.assertTrue(first.stream().anyMatch(decision -> decision.endsWith("pause 0 false")), "the cooldown refuses pauses");
        Assertions.assertTrue(first.stream().anyMatch(decision -> decision.endsWith("resume 1 false")), "the grace refuses resumes");
        Assertions.assertEquals(first, second);
    }

    @Test
    void a_restore_gives_back_the_state_of_the_capture() throws IOException {
        CooldownPauseRule rule = new CooldownPauseRule();
        TestPauseState state = new TestPauseState(TWO_HUMANS);

        Assertions.assertTrue(pause(rule, state, FIRST_PLAYER));

        resume(rule, state, FIRST_PLAYER);

        byte[] captured = SystemSnapshotScenario.captureSnapshot(rule);

        state.turnSteps++;

        Assertions.assertTrue(pause(rule, state, SECOND_PLAYER));
        Assertions.assertEquals(GRACE_TURN_STEPS, resumeWhenAllowed(rule, state, FIRST_PLAYER));
        Assertions.assertFalse(rule.mayPause(state, SECOND_PLAYER), "the pause after the capture starts the cooldown of the second player");

        SystemSnapshotScenario.restoreSnapshot(captured, rule);

        Assertions.assertArrayEquals(captured, SystemSnapshotScenario.captureSnapshot(rule));
        Assertions.assertTrue(rule.mayPause(state, SECOND_PLAYER), "the restore drops the pause after the capture");
        Assertions.assertFalse(rule.mayPause(state, FIRST_PLAYER), "the restore keeps the cooldown of the capture");
    }

    @Test
    @RequiresInstallation
    void cooldown_pause_rule_state_follows_the_restore() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);
            SessionMapGameScenario scenario = SessionMapGameScenario.startMelee(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, InputMode.ROLLBACK);
            LiveGame pausing = scenario.getLiveGame(PAUSING_PEER);
            LiveGame leading = scenario.getLiveGame(LEADING_PEER);
            Simulation leadingSimulation = scenario.getRuntime(LEADING_PEER).getSimulation();
            int leadingSlot = leading.getLocalPlayer();

            Assertions.assertInstanceOf(CooldownPauseRule.class, leading.getPauseRule());

            scenario.runTicks(PAUSE_TICK);
            stepLeadingUntil(scenario, () -> leadingSimulation.getTick() >= LEADING_PAUSE_TICK, "the leading peer runs ahead");
            leading.requestPause();
            stepLeadingUntil(scenario, leading::isPaused, "the leading peer runs its own pause ahead of the other peer");
            leading.requestResume();
            stepLeadingUntil(scenario, () -> !leading.isPaused(), "the leading peer runs its own resume ahead of the other peer");

            Assertions.assertFalse(leading.canPause(leadingSlot), "the resume ahead starts the cooldown of the leading player");

            long rollbacks = scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount();

            pausing.requestPause();
            scenario.runAhead(PAUSED_TICK, round -> {
            });

            Assertions.assertTrue(scenario.getSession(LEADING_PEER).getStatistics().getRollbackCount() > rollbacks,
                                  "the earlier pause makes the leading peer run ticks again");
            assertPaused(scenario, true, "the earlier pause");

            pausing.requestResume();
            scenario.runAhead(RESUMED_TICK, round -> {
            });
            assertPaused(scenario, false, "the resume of the pausing player");

            byte[] rule = SystemSnapshotScenario.captureSnapshot(pausing.getPauseRule());

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                LiveGame live = scenario.getLiveGame(peer);

                Assertions.assertArrayEquals(rule, SystemSnapshotScenario.captureSnapshot(live.getPauseRule()), "the rule state of peer " + peer);
                Assertions.assertTrue(live.canPause(leadingSlot), "peer " + peer + " counts no cooldown of the pause that did not happen");
            }

            leading.requestPause();
            scenario.runAhead(PAUSED_AGAIN_TICK, round -> {
            });
            assertPaused(scenario, true, "the pause of the leading player");

            leading.requestResume();
            scenario.runAhead(RESUMED_AGAIN_TICK, round -> {
            });
            assertPaused(scenario, false, "the resume of the leading player");

            scenario.runTicks(LAST_TICK);
            scenario.assertSameEnd();
        }
    }
}
