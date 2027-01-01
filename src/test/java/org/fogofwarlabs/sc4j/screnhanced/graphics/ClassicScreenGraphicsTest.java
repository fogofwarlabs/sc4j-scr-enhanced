package org.fogofwarlabs.sc4j.screnhanced.graphics;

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
 * Checks the classic game screen: pixels written to the game screen bitmap are shown from then on, a game without the bitmap shows none, the pixels
 * of a map script are shown over them, and a restore shows the written pixels of the capture.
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
        ClassicScreenGraphics graphics = new ClassicScreenGraphics(() -> null);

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
        ClassicScreenGraphics graphics = new ClassicScreenGraphics(() -> null);

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));
        space.writeDword(PIXELS, WRITTEN_PIXELS);

        Assertions.assertNull(graphics.findScreenOverlay());
    }

    @Test
    void find_screen_overlay_should_show_script_pixels_over_the_written_pixels() {
        ClassicAddressSpace space = createSpace(true);
        ScreenPixels script = new ScreenPixels(WIDTH, HEIGHT);
        ClassicScreenGraphics graphics = new ClassicScreenGraphics(() -> script);

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));

        Assertions.assertNull(graphics.findScreenOverlay());

        script.fill(-1, 0, 3, 2, 7);
        script.fill(WIDTH - 1, HEIGHT - 1, 5, 5, 9);

        ScrScreenOverlay scriptOnly = graphics.findScreenOverlay();

        Assertions.assertNotNull(scriptOnly);
        Assertions.assertEquals(5, scriptOnly.getShownCount(), "the part outside the screen is ignored");
        Assertions.assertEquals(7, scriptOnly.getPixel(WIDTH + 1));
        Assertions.assertEquals(9, scriptOnly.getPixel(WIDTH * HEIGHT - 1));

        space.writeDword(PIXELS, WRITTEN_PIXELS);

        ScrScreenOverlay both = graphics.findScreenOverlay();

        Assertions.assertNotNull(both);
        Assertions.assertEquals(7, both.getShownCount());
        Assertions.assertEquals(7, both.getPixel(1), "a script pixel wins over a later write");
        Assertions.assertEquals(3, both.getPixel(2));
        Assertions.assertEquals(9, both.getPixel(WIDTH * HEIGHT - 1));

        long changes = both.getChangeCount();

        Assertions.assertSame(both, graphics.findScreenOverlay());
        Assertions.assertEquals(changes, both.getChangeCount());

        script.fill(2, 0, 1, 1, 8);
        space.writeDword(PIXELS + CONSOLE_ROW_PIXEL, WRITTEN_PIXELS);

        Assertions.assertSame(both, graphics.findScreenOverlay());
        Assertions.assertEquals(8, both.getPixel(2));
        Assertions.assertEquals(4, both.getPixel(CONSOLE_ROW_PIXEL + 3));
    }

    @Test
    void a_restore_brings_back_the_written_pixels_under_the_script_pixels() throws IOException {
        ClassicAddressSpace space = createSpace(true);
        ScreenPixels script = new ScreenPixels(WIDTH, HEIGHT);
        ClassicScreenGraphics graphics = new ClassicScreenGraphics(() -> script);

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));

        byte[] empty = SystemSnapshotScenario.captureSnapshot(graphics);

        space.writeDword(PIXELS, WRITTEN_PIXELS);

        byte[] written = SystemSnapshotScenario.captureSnapshot(graphics);

        script.fill(0, 0, 1, 1, 7);

        Assertions.assertArrayEquals(written, SystemSnapshotScenario.captureSnapshot(graphics), "the script pixels are not in the snapshot");

        SystemSnapshotScenario.restoreSnapshot(empty, graphics);

        ScrScreenOverlay overlay = graphics.findScreenOverlay();

        Assertions.assertNotNull(overlay);
        Assertions.assertEquals(1, overlay.getShownCount());
        Assertions.assertEquals(7, overlay.getPixel(0));

        SystemSnapshotScenario.restoreSnapshot(written, graphics);

        overlay = graphics.findScreenOverlay();

        Assertions.assertNotNull(overlay);
        Assertions.assertEquals(4, overlay.getShownCount());
        Assertions.assertEquals(7, overlay.getPixel(0));
        Assertions.assertEquals(2, overlay.getPixel(1));
    }

    @Test
    void a_restore_shows_the_pixels_shown_at_the_capture() throws IOException {
        ClassicAddressSpace space = createSpace(true);
        ClassicScreenGraphics graphics = new ClassicScreenGraphics(() -> null);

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

        SystemSnapshotScenario.restoreSnapshot(SystemSnapshotScenario.captureSnapshot(new ClassicScreenGraphics(() -> null)), graphics);

        Assertions.assertNull(graphics.findScreenOverlay(), "a capture without an overlay shows no pixel");
    }
}
