package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrOverlayPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrScreenOverlay;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * The classic game screen of one game, as a map changes it: the pixels written to the game screen bitmap and the pixels of the game's map script.
 * <p>
 * The game screen bitmap is the header at {@link #GAME_SCREEN} (WORD width, WORD height, DWORD pixel address) and its pixels, one palette index
 * per pixel, rows from the top; every written pixel is shown over the game screen from then on, under the console.
 * <p>
 * The pixels of the game's map script ({@link ScreenPixels}) are shown over those of EUD memory: a pixel the script set is shown instead of the one
 * EUD memory gives, and the pixels it never set follow EUD memory.
 * <p>
 * The plugin observes the writes through the game's memory view and never changes the game. The pixels written to EUD memory are its part of the
 * game snapshot ({@link #writeSnapshot}).
 */
public final class ClassicScreenGraphics implements ScrOverlayPlugin, SnapshotContributor {
    /**
     * The classic address of the game screen bitmap header.
     */
    public static final int GAME_SCREEN = ClassicMemory.GAME_SCREEN;

    private static final int HEADER_SIZE = 8;
    private static final int HEIGHT_OFFSET = 2;
    private static final int PIXELS_OFFSET = 4;

    private static final int BYTE_SHIFT = 8;
    private static final int BYTE_MASK = 0xFF;

    private final @NotNull Supplier<@Nullable ScreenPixels> scriptSource;
    private @Nullable ScreenPixels scriptPixels;

    private @Nullable ScreenPixels memoryPixels;
    private int pixelsBase;

    /**
     * The pixels of EUD memory with those of the map script over them, once both show pixels, and the change counts they were merged at.
     */
    private @Nullable ScrScreenOverlay merged;
    private long mergedMemoryChange;
    private long mergedScriptChange;

    /**
     * Creates a {@link ClassicScreenGraphics} instance without pixels of EUD memory.
     *
     * @param scriptSource finds the screen pixels of the game's map script, {@code null} while the game has none
     */
    public ClassicScreenGraphics(@NotNull Supplier<@Nullable ScreenPixels> scriptSource) {
        this.scriptSource = scriptSource;
        this.scriptPixels = null;

        this.memoryPixels = null;
        this.pixelsBase   = 0;

        this.merged             = null;
        this.mergedMemoryChange = 0L;
        this.mergedScriptChange = 0L;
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
                this.requireMemoryPixels(width, height);

                this.pixelsBase = pixels;

                memory.observeWrites(pixels, width * height, this::onPixelWrite);
            }
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It
     * never runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors
     * answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after
     * every part before it and before every part after it, as a single writer writes it.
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
     * Writes whether EUD memory has a screen, then its size and its written pixels ({@link ScreenPixels#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ScreenPixels current = this.memoryPixels;

        if (!writer.writePresence(current)) {
            return;
        }

        writer.writeInt(current.getOverlay().getWidth());
        writer.writeInt(current.getOverlay().getHeight());

        current.writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The pixels of a screen of the read size are reused and their change count grows; another size gets new pixels.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (!reader.readBoolean()) {
            this.memoryPixels = null;
            this.merged       = null;

            return;
        }

        int width = reader.readInt();
        int height = reader.readInt();

        if (width <= 0 || height <= 0) {
            throw Exceptions.newIOException("The state snapshot holds a game screen of {0} by {1} pixels.", width, height);
        }

        this.requireMemoryPixels(width, height).readSnapshot(reader);
    }

    /**
     * Finds the picture the plugin draws over the game screen and its console.
     * <p>
     * The picture holds the written game screen pixels and the pixels of the map script over them.
     *
     * @return the overlay of the shown pixels, or {@code null} while no pixel is shown
     */
    @Override
    public @Nullable ScrScreenOverlay findScreenOverlay() {
        if (this.scriptPixels == null) {
            this.scriptPixels = this.scriptSource.get();
        }

        ScrScreenOverlay memory = this.memoryPixels == null ? null : this.memoryPixels.getOverlay();
        ScrScreenOverlay script = this.scriptPixels == null ? null : this.scriptPixels.getOverlay();

        if (script == null || script.getShownCount() == 0) {
            return memory == null || memory.getShownCount() == 0 ? null : memory;
        }

        return memory == null || memory.getShownCount() == 0 ? script : this.merge(memory, script);
    }

    /**
     * Shows the pixels of the map script over those of EUD memory in an overlay of the size of the EUD memory screen, and updates it when either
     * changed.
     *
     * @param memory the overlay of the pixels of EUD memory
     * @param script the overlay of the pixels of the map script
     * @return the merged overlay
     */
    private @NotNull ScrScreenOverlay merge(@NotNull ScrScreenOverlay memory, @NotNull ScrScreenOverlay script) {
        ScrScreenOverlay current = this.merged;

        if (current == null) {
            current     = new ScrScreenOverlay(memory.getWidth(), memory.getHeight());
            this.merged = current;
        } else if (this.mergedMemoryChange == memory.getChangeCount() && this.mergedScriptChange == script.getChangeCount()) {
            return current;
        }

        for (int row = 0; row < memory.getHeight(); row++) {
            for (int column = 0; column < memory.getWidth(); column++) {
                int offset = row * memory.getWidth() + column;
                int scriptOffset = row * script.getWidth() + column;

                if (row < script.getHeight() && column < script.getWidth() && script.isShown(scriptOffset)) {
                    current.setPixel(offset, script.getPixel(scriptOffset));
                } else if (memory.isShown(offset)) {
                    current.setPixel(offset, memory.getPixel(offset));
                } else {
                    current.hidePixel(offset);
                }
            }
        }

        this.mergedMemoryChange = memory.getChangeCount();
        this.mergedScriptChange = script.getChangeCount();

        return current;
    }

    /**
     * Shows the pixels of a written DWORD that belong to the screen; the first and the last DWORD can hold bytes outside it.
     *
     * @param address the aligned classic address
     * @param value   the stored DWORD
     */
    private void onPixelWrite(int address, int value) {
        ScreenPixels current = this.memoryPixels;

        if (current == null) {
            return;
        }

        ScrScreenOverlay overlay = current.getOverlay();
        int offset = address - this.pixelsBase;

        for (int index = 0; index < Integer.BYTES; index++) {
            if (offset + index >= 0 && offset + index < overlay.getWidth() * overlay.getHeight()) {
                overlay.setPixel(offset + index, value >>> index * BYTE_SHIFT & BYTE_MASK);
            }
        }
    }

    /**
     * Keeps the pixels of EUD memory of a screen size, or replaces them with a screen of that size without shown pixels.
     *
     * @param width  the screen width in pixels
     * @param height the screen height in pixels
     * @return the pixels of the size
     */
    private @NotNull ScreenPixels requireMemoryPixels(int width, int height) {
        ScreenPixels current = this.memoryPixels;

        if (current == null || current.getOverlay().getWidth() != width || current.getOverlay().getHeight() != height) {
            current           = new ScreenPixels(width, height);
            this.memoryPixels = current;
            this.merged       = null;
        }

        return current;
    }
}
