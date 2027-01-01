package org.fogofwarlabs.sc4j.screnhanced.memory;

import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySink;
import org.jetbrains.annotations.NotNull;

/**
 * One structure of the classic memory layout that the SC:R mod does not serve: the regions that hold it, laid out, sized and writable as in
 * the classic layout.
 */
public interface ClassicStructure {
    /**
     * Checks whether the structure's regions follow the machine: their bytes, and so the heap addresses of the structure's buffers, depend on
     * the machine. The classic memory places such structures on the heap after every other structure ({@link ClassicMemory#provideRegions}),
     * so the other structures get the same heap addresses on every machine.
     *
     * @return {@code true} if the structure's regions follow the machine, {@code false} otherwise
     */
    default boolean isMachineState() {
        return false;
    }

    /**
     * Adds the structure's regions to a game's address space.
     *
     * @param sink the sink that adds the regions
     * @param heap the heap that places the structure's buffers
     */
    void provide(@NotNull ClassicMemorySink sink, @NotNull ClassicHeap heap);
}
