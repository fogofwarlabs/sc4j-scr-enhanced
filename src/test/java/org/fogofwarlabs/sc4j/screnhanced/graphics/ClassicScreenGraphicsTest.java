package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotSubject;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrScreenOverlay;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the classic game screen: pixels written to the game screen bitmap are shown from then on, a game without the bitmap shows none, a map
 * script's pixels go to the same screen, a restore shows the pixels of the capture, and the pixels of local script code stay out of the shared
 * snapshot and come back from its local section.
 */
final class ClassicScreenGraphicsTest {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 480;
    /**
     * The size of the game screen bitmap header.
     */
    private static final int HEADER_SIZE = 8;
    /**
     * The address of the pixels in the tests.
     */
    private static final int PIXELS = 0x0F04B000;
    /**
     * The first pixel of the first console row the tests write.
     */
    private static final int CONSOLE_ROW_PIXEL = WIDTH * 401;
    /**
     * The four palette indices {@code 1} to {@code 4} of one written DWORD.
     */
    private static final int WRITTEN_PIXELS = 0x04030201;

    /**
     * The snapshot subject of the screen alone, with its local section: no tick, content or players.
     */
    private static final class ScreenSubject implements SnapshotSubject {
        private final @NotNull ClassicScreenGraphics graphics;

        private ScreenSubject(@NotNull ClassicScreenGraphics graphics) {
            this.graphics = graphics;
        }

        @Override
        public int getTick() {
            return 0;
        }

        @Override
        public @NotNull TypeResolver getTypes() {
            return new TypeResolver() {
                @Override
                public <T extends ContentType> @NotNull TypeRegistry<T> getTypes(@NotNull ContentKind<T> kind) {
                    throw Exceptions.newIllegalArgumentException("The screen snapshot has no registry of {0}.", kind);
                }
            };
        }

        @Override
        public int getPlayerCount() {
            return 0;
        }

        @Override
        public @NotNull Player getPlayer(int index) {
            throw Exceptions.newIndexOutOfBoundsException("The screen snapshot has no player {0}.", index);
        }

        @Override
        public long computeStateHash() {
            return 0;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.graphics.writeSnapshot(writer);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.graphics.readSnapshot(reader);
        }

        @Override
        public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
            this.graphics.writeLocalSnapshot(writer);
        }

        @Override
        public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.graphics.readLocalSnapshot(reader);
        }
    }

    private static @NotNull ClassicAddressSpace createSpace(boolean bitmap) {
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicStorageRegion(ClassicScreenGraphics.GAME_SCREEN, HEADER_SIZE));
        space.add(new ClassicStorageRegion(PIXELS, WIDTH * HEIGHT));

        if (bitmap) {
            space.writeDword(ClassicScreenGraphics.GAME_SCREEN, HEIGHT << Short.SIZE | WIDTH);
            space.writeDword(ClassicScreenGraphics.GAME_SCREEN + Integer.BYTES, PIXELS);
        }

        return space;
    }


    @Test
    void written_screen_pixels_are_shown() {
        ClassicAddressSpace space = createSpace(true);
        ClassicScreenGraphics graphics = new ClassicScreenGraphics();

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));

        Assertions.assertNull(graphics.findScreenOverlay());

        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL, WRITTEN_PIXELS);

        ScrScreenOverlay overlay = graphics.findScreenOverlay();

        Assertions.assertNotNull(overlay);
        Assertions.assertEquals(WIDTH, overlay.getWidth());
        Assertions.assertEquals(HEIGHT, overlay.getHeight());
        Assertions.assertEquals(4, overlay.getShownCount());
        Assertions.assertEquals(1, overlay.getPixel(CONSOLE_ROW_PIXEL));
        Assertions.assertEquals(4, overlay.getPixel(CONSOLE_ROW_PIXEL + 3));
        Assertions.assertTrue(overlay.isShown(CONSOLE_ROW_PIXEL + 3));
        Assertions.assertFalse(overlay.isShown(CONSOLE_ROW_PIXEL + 4));

        long changes = overlay.getChangeCount();

        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL, WRITTEN_PIXELS);

        Assertions.assertEquals(changes, overlay.getChangeCount());

        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL, 0);

        Assertions.assertEquals(0, overlay.getPixel(CONSOLE_ROW_PIXEL));
        Assertions.assertTrue(overlay.isShown(CONSOLE_ROW_PIXEL));
        Assertions.assertTrue(overlay.getChangeCount() > changes);
    }

    @Test
    void a_game_without_a_screen_bitmap_shows_no_screen_pixel() {
        ClassicAddressSpace space = createSpace(false);
        ClassicScreenGraphics graphics = new ClassicScreenGraphics();

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));
        space.writeDword(PIXELS, WRITTEN_PIXELS);

        Assertions.assertNull(graphics.findScreenOverlay());
    }

    @Test
    void fill_pixels_should_show_script_pixels_in_the_same_screen_as_eud_writes() {
        ClassicAddressSpace space = createSpace(true);
        ClassicScreenGraphics graphics = new ClassicScreenGraphics();

        graphics.fillPixels(-1, 0, 3, 2, 7, false);
        graphics.fillPixels(WIDTH - 1, HEIGHT - 1, 5, 5, 9, false);

        ScrScreenOverlay overlay = graphics.findScreenOverlay();

        Assertions.assertNotNull(overlay);
        Assertions.assertEquals(WIDTH, overlay.getWidth());
        Assertions.assertEquals(5, overlay.getShownCount(), "the part outside the screen is ignored");
        Assertions.assertEquals(7, overlay.getPixel(WIDTH + 1));
        Assertions.assertEquals(9, overlay.getPixel(WIDTH * HEIGHT - 1));

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));
        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL, WRITTEN_PIXELS);

        Assertions.assertSame(overlay, graphics.findScreenOverlay());
        Assertions.assertEquals(9, overlay.getShownCount());
        Assertions.assertEquals(7, overlay.getPixel(0));
    }

    @Test
    void a_restore_shows_the_pixels_shown_at_the_capture() throws IOException {
        ClassicAddressSpace space = createSpace(true);
        ClassicScreenGraphics graphics = new ClassicScreenGraphics();

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));
        space.writeDword(PIXELS, WRITTEN_PIXELS);
        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL, WRITTEN_PIXELS);

        ScrScreenOverlay overlay = graphics.findScreenOverlay();
        byte[] captured = SystemSnapshotScenario.captureSnapshot(graphics);

        Assertions.assertNotNull(overlay);

        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL, 0);
        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL + Integer.BYTES, WRITTEN_PIXELS);

        long changes = overlay.getChangeCount();

        SystemSnapshotScenario.restoreSnapshot(captured, graphics);

        Assertions.assertSame(overlay, graphics.findScreenOverlay(), "an overlay of the screen's size is kept");
        Assertions.assertTrue(overlay.getChangeCount() > changes);
        Assertions.assertEquals(2 * Integer.BYTES, overlay.getShownCount());
        Assertions.assertEquals(1, overlay.getPixel(CONSOLE_ROW_PIXEL));
        Assertions.assertEquals(4, overlay.getPixel(3));
        Assertions.assertFalse(overlay.isShown(CONSOLE_ROW_PIXEL + Integer.BYTES));
        Assertions.assertArrayEquals(captured, SystemSnapshotScenario.captureSnapshot(graphics));

        SystemSnapshotScenario.restoreSnapshot(SystemSnapshotScenario.captureSnapshot(new ClassicScreenGraphics()), graphics);

        Assertions.assertNull(graphics.findScreenOverlay(), "a capture without an overlay shows no pixel");
    }

    @Test
    void local_script_pixels_stay_out_of_the_shared_snapshot_and_come_back_from_the_local_section() throws IOException {
        ClassicScreenGraphics graphics = new ClassicScreenGraphics();
        ClassicScreenGraphics sharedOnly = new ClassicScreenGraphics();

        graphics.fillPixels(0, 0, 2, 1, 5, false);
        graphics.fillPixels(1, 0, 2, 1, 6, true);
        sharedOnly.fillPixels(0, 0, 2, 1, 5, false);

        ScrScreenOverlay overlay = graphics.findScreenOverlay();

        Assertions.assertNotNull(overlay);
        Assertions.assertEquals(3, overlay.getShownCount());
        Assertions.assertEquals(6, overlay.getPixel(1));
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(sharedOnly), SystemSnapshotScenario.captureSnapshot(graphics));

        StateSnapshot snapshot = StateSnapshot.capture(new ScreenSubject(graphics));

        graphics.fillPixels(0, 0, 3, 1, 7, false);

        Assertions.assertEquals(7, overlay.getPixel(1), "a shared write hides the local pixel");

        snapshot.restore(new ScreenSubject(graphics));

        Assertions.assertEquals(3, overlay.getShownCount());
        Assertions.assertEquals(5, overlay.getPixel(0));
        Assertions.assertEquals(6, overlay.getPixel(1));
        Assertions.assertEquals(6, overlay.getPixel(2));

        graphics.fillPixels(0, 0, 3, 1, 7, false);
        snapshot.restoreShared(new ScreenSubject(graphics));

        Assertions.assertEquals(2, overlay.getShownCount(), "a restore without the local section shows the shared pixels");
        Assertions.assertEquals(5, overlay.getPixel(1));
    }
}
