package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicMemory;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Checks that after a restore and a run with other memory writes, each classic graphics observer of a replay holds the records of a straight run
 * with those writes.
 */
@RequiresInstallation
final class ClassicGraphicsRestoreTest {
    /**
     * The ticks run after the capture.
     */
    private static final int RUN_TICKS = 24;
    /**
     * The image types whose GRP table entries the writes set, the second only in the first run, and the image types whose installed entries they
     * copy into them.
     */
    private static final int IMAGE_TYPE = 3;
    private static final int FIRST_RUN_IMAGE_TYPE = 4;
    private static final int FIRST_COPIED_IMAGE_TYPE = 7;
    private static final int SECOND_COPIED_IMAGE_TYPE = 9;
    /**
     * The offset of the pixel pointer in the header of the game screen.
     */
    private static final int SCREEN_PIXELS_OFFSET = 4;
    /**
     * The DWORDs of each written buffer the writes cycle through, and the offset of the writes that only the first run makes.
     */
    private static final int WRITTEN_DWORDS = 64;
    private static final int FIRST_RUN_OFFSET = WRITTEN_DWORDS * Integer.BYTES;
    /**
     * The graphics observers of a game: the image, terrain, screen and console graphics.
     */
    private static final int OBSERVER_COUNT = 4;

    /**
     * A started replay whose game has a classic address space, and the graphics observers of the game.
     */
    private static final class ObservedGame {
        private final @NotNull ReplayRuntime runtime;
        private final @NotNull ClassicAddressSpace space;
        private final @NotNull List<@NotNull SnapshotContributor> observers;

        private final int minitiles;
        private final int screenPixels;

        private ObservedGame(@NotNull GameData gameData) throws IOException {
            this.runtime = RunningGameScenario.start(gameData);

            Game game = this.runtime.getGame();
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);

            this.space     = ClassicAddressSpace.create(triggers, game);
            this.observers = new ArrayList<>();

            triggers.setExtendedDeathsOperations(this.space);

            for (ScrGamePlugin plugin : game.getGamePlugins().getPlugins()) {
                switch (plugin) {
                    case ClassicImageGraphics observer -> this.observers.add(observer);
                    case ClassicTerrainGraphics observer -> this.observers.add(observer);
                    case ClassicScreenGraphics observer -> this.observers.add(observer);
                    case ClassicConsoleGraphics observer -> this.observers.add(observer);
                    default -> {
                    }
                }
            }

            Assertions.assertEquals(OBSERVER_COUNT, this.observers.size(), "the graphics observers of the game");

            this.minitiles    = this.space.readDword(ClassicTerrainGraphics.MINITILE_POINTER);
            this.screenPixels = this.space.readDword(ClassicScreenGraphics.GAME_SCREEN + SCREEN_PIXELS_OFFSET);

            Assertions.assertNotEquals(0, this.minitiles, "the minitile buffer");
            Assertions.assertNotEquals(0, this.screenPixels, "the game screen pixels");
        }

        /**
         * Runs the next tick without confirming it, then writes the memory the observers watch.
         *
         * @param firstRun whether the run also makes the writes that a run again after the restore does not make
         * @return the snapshots of the observers after the writes
         * @throws IOException if an observer cannot write its snapshot
         */
        private @NotNull List<byte @NotNull []> runTick(boolean firstRun) throws IOException {
            Simulation simulation = this.runtime.getSimulation();
            ReplaySession session = this.runtime.getSession();

            Assertions.assertNotNull(session);

            session.setElapsedHostTicks(GameSpeed.FASTEST_DURATION);
            simulation.tick();
            simulation.getEffects().play();

            int tick = simulation.getTick();

            this.write(tick, IMAGE_TYPE, 0, tick);

            if (firstRun) {
                this.write(tick, FIRST_RUN_IMAGE_TYPE, FIRST_RUN_OFFSET, ~tick);
            }

            return this.readRecords();
        }

        /**
         * Writes the GRP table entry of an image type and a DWORD of each buffer the observers watch.
         *
         * @param tick      the tick that ran, which picks the copied table entry and the written DWORD
         * @param imageType the image type whose table entry is written
         * @param offset    the offset of the written DWORDs in the buffers
         * @param value     the written value
         */
        private void write(int tick, int imageType, int offset, int value) {
            int dword = tick % WRITTEN_DWORDS * Integer.BYTES + offset;
            int copied = tick % 2 == 0 ? FIRST_COPIED_IMAGE_TYPE : SECOND_COPIED_IMAGE_TYPE;

            this.space.writeDword(ClassicImageGraphics.GRP_TABLE + imageType * Integer.BYTES,
                                  this.space.readDword(ClassicImageGraphics.GRP_TABLE + copied * Integer.BYTES));
            this.space.writeDword(this.minitiles + dword, value);
            this.space.writeDword(this.screenPixels + dword, value);
            this.space.writeDword(ClassicMemory.CONSOLE_TRANSPARENCY_DATA + dword, value);
        }

        /**
         * Reads the records of the observers.
         *
         * @return the snapshot of each observer
         * @throws IOException if an observer cannot write its snapshot
         */
        private @NotNull List<byte @NotNull []> readRecords() throws IOException {
            List<byte[]> records = new ArrayList<>();

            for (SnapshotContributor observer : this.observers) {
                records.add(SystemSnapshotScenario.captureSnapshot(observer));
            }

            return records;
        }
    }

    private static void assertSameRecords(@NotNull List<byte @NotNull []> expected, @NotNull List<byte @NotNull []> actual, @NotNull String message) {
        Assertions.assertEquals(expected.size(), actual.size(), message);

        for (int index = 0; index < expected.size(); index++) {
            Assertions.assertArrayEquals(expected.get(index), actual.get(index), message + ", observer " + index);
        }
    }


    @Test
    void graphics_observers_match_the_restored_memory() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            ObservedGame straight = new ObservedGame(gameData);
            ObservedGame restored = new ObservedGame(gameData);
            List<byte[]> start = straight.readRecords();

            assertSameRecords(start, restored.readRecords(), "the records at the start");

            StateSnapshotBuffer capture = new StateSnapshotBuffer();
            Simulation simulation = restored.runtime.getSimulation();

            capture.capture(simulation.getGame(), true);

            for (int tick = 0; tick < RUN_TICKS; tick++) {
                restored.runTick(true);
            }

            simulation.restore(capture, false);
            simulation.getEffects().play();

            assertSameRecords(start, restored.readRecords(), "the records after the restore");

            List<byte[]> records = start;

            for (int tick = 0; tick < RUN_TICKS; tick++) {
                records = straight.runTick(false);

                assertSameRecords(records, restored.runTick(false), "the records of tick " + tick + " after the capture");
            }

            for (int index = 0; index < start.size(); index++) {
                Assertions.assertFalse(Arrays.equals(start.get(index), records.get(index)), "observer " + index + " took the writes");
            }
        }
    }
}
