package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrScreenOverlay;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * The classic screen pixels that one source shows over the game screen, a map script ({@link ScreenPixelsSource}) or EUD memory
 * ({@link ClassicScreenGraphics}): palette indices, rows from the top. A set pixel stays shown.
 */
public final class ScreenPixels {
    private static final int BYTE_MASK = 0xFF;

    private final @NotNull ScrScreenOverlay overlay;

    /**
     * Creates a {@link ScreenPixels} instance with no shown pixel.
     *
     * @param width  the screen width in pixels
     * @param height the screen height in pixels
     * @throws IllegalArgumentException if a size is not positive
     */
    public ScreenPixels(int width, int height) {
        this.overlay = new ScrScreenOverlay(width, height);
    }

    /**
     * @return the overlay of the shown pixels, the same instance for the life of this object
     */
    public @NotNull ScrScreenOverlay getOverlay() {
        return this.overlay;
    }


    /**
     * Shows a rectangle of pixels in one palette index; the part outside the screen is ignored.
     *
     * @param x      the screen column of the left edge
     * @param y      the screen row of the top edge
     * @param width  the width in pixels
     * @param height the height in pixels
     * @param index  the palette index
     */
    public void fill(int x, int y, int width, int height, int index) {
        int left = Math.max(0, x);
        int top = Math.max(0, y);
        int right = (int) Math.min(this.overlay.getWidth(), (long) x + Math.max(0, width));
        int bottom = (int) Math.min(this.overlay.getHeight(), (long) y + Math.max(0, height));

        for (int row = top; row < bottom; row++) {
            for (int column = left; column < right; column++) {
                this.overlay.setPixel(row * this.overlay.getWidth() + column, index);
            }
        }
    }


    /**
     * Writes the shown pixels into a state snapshot: the number of their runs, then per run its first pixel offset and its palette indices. The
     * screen size and the change count are not written.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        if (this.overlay.getShownCount() == 0) {
            writer.writeInt(0);

            return;
        }

        int size = this.overlay.getWidth() * this.overlay.getHeight();
        int runs = 0;

        for (int offset = 0; offset < size; offset++) {
            if (this.overlay.isShown(offset) && (offset == 0 || !this.overlay.isShown(offset - 1))) {
                runs++;
            }
        }

        writer.writeInt(runs);

        int start = 0;

        while (start < size) {
            if (!this.overlay.isShown(start)) {
                start++;

                continue;
            }

            int end = start;

            while (end < size && this.overlay.isShown(end)) {
                end++;
            }

            byte[] run = new byte[end - start];

            for (int index = 0; index < run.length; index++) {
                run[index] = (byte) this.overlay.getPixel(start + index);
            }

            writer.writeInt(start);
            writer.writeBytes(run);

            start = end;
        }
    }

    /**
     * Reads the shown pixels back from a state snapshot that {@link #writeSnapshot} wrote for a screen of the same size, replacing the current
     * ones.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds a run outside the screen
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int size = this.overlay.getWidth() * this.overlay.getHeight();

        for (int offset = 0; offset < size && this.overlay.getShownCount() > 0; offset++) {
            this.overlay.hidePixel(offset);
        }

        int runs = reader.readCount(Integer.BYTES);

        for (int index = 0; index < runs; index++) {
            int start = reader.readInt();
            byte[] run = reader.readByteArray();

            if (start < 0 || start > size - run.length) {
                throw Exceptions.newIOException("The state snapshot holds {0} shown pixels from offset {1}, outside the game screen.",
                                                run.length, start);
            }

            for (int offset = 0; offset < run.length; offset++) {
                this.overlay.setPixel(start + offset, run[offset] & BYTE_MASK);
            }
        }
    }
}
