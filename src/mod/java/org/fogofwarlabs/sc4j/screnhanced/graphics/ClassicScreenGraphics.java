package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrScreenOverlay;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * The classic game screen of one game, as a map changes it: the pixels written to the game screen bitmap.
 * <p>
 * The game screen bitmap is the header at {@link #GAME_SCREEN} (WORD width, WORD height, DWORD pixel address) and its pixels, one palette index
 * per pixel, rows from the top; every written pixel is shown over the game screen from then on, under the console. A map script writes the same
 * pixels ({@link #fillPixels}); before the game's first EUD access the screen is the classic {@value ClassicMemory#SCREEN_WIDTH} by
 * {@value ClassicMemory#SCREEN_HEIGHT} screen.
 * <p>
 * The plugin observes the writes through the game's memory view and never changes the game. The pixels that the game and shared script code
 * wrote are its part of the shared game snapshot ({@link #writeSnapshot}); the pixels that local script code wrote are shown over them until
 * the game or shared code writes the pixel again, and are its part of the snapshot's local section ({@link #writeLocalSnapshot}).
 */
public final class ClassicScreenGraphics implements ScrGamePlugin, SnapshotContributor, LocalSnapshotContributor {
    /**
     * The classic address of the game screen bitmap header.
     */
    public static final int GAME_SCREEN = 0x6CEFF0;

    private static final int HEADER_SIZE = 8;
    private static final int HEIGHT_OFFSET = 2;
    private static final int PIXELS_OFFSET = 4;

    private static final int BYTE_SHIFT = 8;
    private static final int BYTE_MASK = 0xFF;

    /**
     * The overlays of one screen size: the shown pixels, the pixels that the game and shared code wrote, and the pixels that local code wrote,
     * which are shown over them until the game or shared code writes the pixel again.
     */
    private static final class Layers {
        private final @NotNull ScrScreenOverlay shown;
        private final @NotNull ScrScreenOverlay shared;
        private final @NotNull ScrScreenOverlay local;

        private Layers(int width, int height) {
            this.shown  = new ScrScreenOverlay(width, height);
            this.shared = new ScrScreenOverlay(width, height);
            this.local  = new ScrScreenOverlay(width, height);
        }

        private int getWidth() {
            return this.shown.getWidth();
        }

        private int getHeight() {
            return this.shown.getHeight();
        }

        private int getSize() {
            return this.shown.getWidth() * this.shown.getHeight();
        }

        /**
         * Shows a pixel of the game and shared code, or of local code over them.
         */
        private void showPixel(int offset, int value, boolean local) {
            if (local) {
                this.local.setPixel(offset, value);
            } else {
                this.shared.setPixel(offset, value);
                this.local.hidePixel(offset);
            }

            this.shown.setPixel(offset, value);
        }

        /**
         * Shows the pixels of local code over those of the game and shared code, and hides the other pixels.
         */
        private void showLayers() {
            for (int offset = 0; offset < this.getSize(); offset++) {
                if (this.local.isShown(offset)) {
                    this.shown.setPixel(offset, this.local.getPixel(offset));
                } else if (this.shared.isShown(offset)) {
                    this.shown.setPixel(offset, this.shared.getPixel(offset));
                } else {
                    this.shown.hidePixel(offset);
                }
            }
        }
    }

    /**
     * Writes the runs of shown pixels of an overlay: their number, then per run its first pixel offset and its palette indices.
     */
    private static void writeRuns(@NotNull StateSnapshotWriter writer, @NotNull ScrScreenOverlay overlay) {
        int size = overlay.getWidth() * overlay.getHeight();
        int runs = 0;

        for (int offset = 0; offset < size; offset++) {
            if (overlay.isShown(offset) && (offset == 0 || !overlay.isShown(offset - 1))) {
                runs++;
            }
        }

        writer.writeInt(runs);

        int start = 0;

        while (start < size) {
            if (!overlay.isShown(start)) {
                start++;

                continue;
            }

            int end = start;

            while (end < size && overlay.isShown(end)) {
                end++;
            }

            byte[] run = new byte[end - start];

            for (int index = 0; index < run.length; index++) {
                run[index] = (byte) overlay.getPixel(start + index);
            }

            writer.writeInt(start);
            writer.writeBytes(run);

            start = end;
        }
    }

    /**
     * Reads the runs of shown pixels that {@link #writeRuns} wrote into an overlay whose pixels are hidden.
     *
     * @throws IOException if the snapshot ends early or holds a run outside the screen
     */
    private static void readRuns(@NotNull StateSnapshotReader reader, @NotNull ScrScreenOverlay overlay) throws IOException {
        int size = overlay.getWidth() * overlay.getHeight();
        int runs = reader.readCount(Integer.BYTES);

        for (int index = 0; index < runs; index++) {
            int start = reader.readInt();
            byte[] run = reader.readByteArray();

            if (start < 0 || start > size - run.length) {
                throw Exceptions.newIOException("The state snapshot holds {0} shown pixels from offset {1}, outside the game screen.",
                                                run.length, start);
            }

            for (int offset = 0; offset < run.length; offset++) {
                overlay.setPixel(start + offset, run[offset] & BYTE_MASK);
            }
        }
    }

    private static void hidePixels(@NotNull ScrScreenOverlay overlay) {
        for (int offset = 0; offset < overlay.getWidth() * overlay.getHeight(); offset++) {
            overlay.hidePixel(offset);
        }
    }


    private @Nullable Layers layers;
    private int pixelsBase;

    /**
     * Creates a {@link ClassicScreenGraphics} instance with no shown pixel.
     */
    public ClassicScreenGraphics() {
        this.layers     = null;
        this.pixelsBase = 0;
    }

    /**
     * Called when the game's EUD address space is created, on the first EUD access of the game's triggers, and again when a restore of the game
     * drops the address space and a later access or restore creates a new one; the plugin may observe writes and read memory through the view
     * from then on.
     * <p>
     * Observes the game screen pixels.
     *
     * @param memory the read-only view of the address space
     */
    @Override
    public void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
        byte[] header = new byte[HEADER_SIZE];

        if (memory.read(GAME_SCREEN, header, 0, header.length) == header.length) {
            int width = LittleEndianUtils.readUnsigned16(header, 0);
            int height = LittleEndianUtils.readUnsigned16(header, HEIGHT_OFFSET);
            int pixels = LittleEndianUtils.readInt32(header, PIXELS_OFFSET);

            if (width > 0 && height > 0 && pixels != 0) {
                this.requireLayers(width, height);

                this.pixelsBase = pixels;

                memory.observeWrites(pixels, width * height, this::onPixelWrite);
            }
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the screen has an overlay, then its size and the runs of the pixels that the game and shared code wrote: their number, then
     * per run its first pixel offset and its palette indices.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        Layers current = this.layers;

        if (!writer.writePresence(current)) {
            return;
        }

        writer.writeInt(current.getWidth());
        writer.writeInt(current.getHeight());

        writeRuns(writer, current.shared);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The pixels of local code stay shown over the read pixels. An overlay of the read size is reused and its change count grows; another size
     * gets a new overlay without pixels of local code.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (!reader.readBoolean()) {
            this.layers = null;

            return;
        }

        int width = reader.readInt();
        int height = reader.readInt();

        if (width <= 0 || height <= 0) {
            throw Exceptions.newIOException("The state snapshot holds a game screen of {0} by {1} pixels.", width, height);
        }

        Layers current = this.requireLayers(width, height);

        hidePixels(current.shared);
        readRuns(reader, current.shared);
        current.showLayers();
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes whether the screen has an overlay, then the runs of the pixels that local code wrote and that are still shown over the pixels of
     * the game and shared code, as {@link #writeSnapshot} writes its runs.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        Layers current = this.layers;

        if (writer.writePresence(current)) {
            writeRuns(writer, current.local);
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        boolean written = reader.readBoolean();
        Layers current = this.layers;

        if (current == null) {
            if (written) {
                throw Exceptions.newIOException("The state snapshot holds pixels of local code for a game screen without an overlay.");
            }

            return;
        }

        hidePixels(current.local);

        if (written) {
            readRuns(reader, current.local);
        }

        current.showLayers();
    }

    /**
     * Finds the picture the plugin draws over the game screen and its console.
     * <p>
     * The picture holds the written game screen pixels.
     *
     * @return the overlay of the written pixels, or {@code null} before the first write
     */
    @Override
    public @Nullable ScrScreenOverlay findScreenOverlay() {
        Layers current = this.layers;

        return current == null || current.shown.getShownCount() == 0 ? null : current.shown;
    }

    /**
     * Shows a rectangle of pixels in one palette index, as a map script writes them; the part outside the screen is ignored. The pixels of
     * local code are shown over those of the game and shared code until the game or shared code writes the pixel again.
     *
     * @param x      the screen column of the left edge
     * @param y      the screen row of the top edge
     * @param width  the width in pixels
     * @param height the height in pixels
     * @param index  the palette index
     * @param local  {@code true} if local code writes the pixels, {@code false} for shared code
     */
    public void fillPixels(int x, int y, int width, int height, int index, boolean local) {
        Layers current = this.layers;

        if (current == null) {
            current = this.requireLayers(ClassicMemory.SCREEN_WIDTH, ClassicMemory.SCREEN_HEIGHT);
        }

        int left = Math.max(0, x);
        int top = Math.max(0, y);
        int right = (int) Math.min(current.getWidth(), (long) x + Math.max(0, width));
        int bottom = (int) Math.min(current.getHeight(), (long) y + Math.max(0, height));

        for (int row = top; row < bottom; row++) {
            for (int column = left; column < right; column++) {
                current.showPixel(row * current.getWidth() + column, index, local);
            }
        }
    }

    /**
     * Shows the four pixels of a written DWORD.
     *
     * @param address the written classic address
     * @param value   the stored DWORD
     */
    private void onPixelWrite(int address, int value) {
        Layers current = this.layers;

        if (current == null) {
            return;
        }

        int offset = address - this.pixelsBase;

        for (int index = 0; index < Integer.BYTES; index++) {
            if (offset + index < current.getSize()) {
                current.showPixel(offset + index, value >>> index * BYTE_SHIFT & BYTE_MASK, false);
            }
        }
    }

    /**
     * Keeps the overlays of a screen size, or replaces them with overlays of that size without pixels.
     *
     * @return the overlays of the size
     */
    private @NotNull Layers requireLayers(int width, int height) {
        Layers current = this.layers;

        if (current == null || current.getWidth() != width || current.getHeight() != height) {
            current     = new Layers(width, height);
            this.layers = current;
        }

        return current;
    }
}
