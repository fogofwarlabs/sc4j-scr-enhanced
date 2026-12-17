package org.fogofwarlabs.sc4j.screnhanced.memory;

import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySink;
import org.jetbrains.annotations.NotNull;

/**
 * A classic buffer at a fixed address with its size in the classic layout: a zeroed writable block from that address, over the smaller buffer
 * the SC:R mod serves there and the addresses after it.
 */
public final class ClassicBufferStructure implements ClassicStructure {
    private final int address;
    private final int size;

    /**
     * Creates a {@link ClassicBufferStructure} instance.
     *
     * @param address the classic address of the buffer
     * @param size    the size of the buffer in bytes
     */
    public ClassicBufferStructure(int address, int size) {
        this.address = address;
        this.size    = size;
    }

    /**
     * Adds the structure's regions to a game's address space.
     * <p>
     * Adds the buffer.
     *
     * @param sink the sink that adds the regions
     * @param heap the heap, which the buffer does not use
     */
    @Override
    public void provide(@NotNull ClassicMemorySink sink, @NotNull ClassicHeap heap) {
        sink.add(new ClassicMemoryBlock(this.address, this.size));
    }
}
