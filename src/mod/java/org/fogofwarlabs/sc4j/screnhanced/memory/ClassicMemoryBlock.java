package org.fogofwarlabs.sc4j.screnhanced.memory;

import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicStorageChanges;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Writable plain memory of a classic structure: bytes that EUD reads and writes see as they are, with a count of the writes that changed them.
 * <p>
 * The bytes are the block's part of the state snapshot of its address space ({@link ClassicStorageChanges}); the address space hashes them as the
 * bytes of a provided region, so the block adds nothing to the hash itself. A block that follows the machine ({@link #isMachineState()}) enters
 * the machine state hash of the address space instead of its state hash.
 */
public final class ClassicMemoryBlock implements ClassicRegion {
    /**
     * Creates a {@link ClassicMemoryBlock} instance that follows the machine ({@link #isMachineState()}), over initial bytes.
     *
     * @param base    the classic base
     * @param storage the initial bytes, retained (writes change them)
     * @return the created {@link ClassicMemoryBlock} instance
     */
    public static @NotNull ClassicMemoryBlock createMachineBlock(int base, byte @NotNull [] storage) {
        return new ClassicMemoryBlock(base, storage, true);
    }


    private final int base;
    private final byte @NotNull [] storage;
    private final @NotNull ClassicStorageChanges changes;
    private final boolean machineState;

    private long changeCount;

    /**
     * Creates a {@link ClassicMemoryBlock} instance over zeroed bytes.
     *
     * @param base the classic base
     * @param size the size in bytes
     */
    public ClassicMemoryBlock(int base, int size) {
        this(base, new byte[size]);
    }

    /**
     * Creates a {@link ClassicMemoryBlock} instance over initial bytes.
     *
     * @param base    the classic base
     * @param storage the initial bytes, retained (writes change them)
     */
    public ClassicMemoryBlock(int base, byte @NotNull [] storage) {
        this(base, storage, false);
    }

    /**
     * Creates a {@link ClassicMemoryBlock} instance over initial bytes, which follows the machine or not ({@link #isMachineState()}).
     *
     * @param base         the classic base
     * @param storage      the initial bytes, retained (writes change them)
     * @param machineState whether the block follows the machine
     */
    private ClassicMemoryBlock(int base, byte @NotNull [] storage, boolean machineState) {
        this.base         = base;
        this.storage      = storage;
        this.changes      = new ClassicStorageChanges(storage);
        this.machineState = machineState;

        this.changeCount = 0L;
    }

    /**
     * @return the classic base address
     */
    @Override
    public int getBase() {
        return this.base;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return this.storage.length;
    }

    /**
     * Tells whether the region's bytes are plain memory: reading them has no effect, and a DWORD read at any offset and a range read give what the
     * byte reads give.
     *
     * @return {@code true}, as the block's bytes are plain memory
     */
    @Override
    public boolean isPlainMemory() {
        return true;
    }

    /**
     * Tells whether the whole region follows the machine: each machine places it or fills it from its own local player or game information. The
     * state hash of the address space leaves such a region out and its machine state hash holds it
     * ({@link ClassicAddressSpace#computeMachineStateHash}).
     *
     * @return {@code true} if the block was created to follow the machine, {@code false} otherwise
     */
    @Override
    public boolean isMachineState() {
        return this.machineState;
    }

    /**
     * Returns a count that grows with every write that changes the region's bytes, for regions that track their changes so readers can keep what
     * they derived from unchanged bytes ({@link #findChangeSince}).
     * <p>
     * The count also grows with every snapshot read ({@link #readSnapshot}).
     *
     * @return the number of writes that changed a byte and of snapshot reads
     */
    @Override
    public long getChangeCount() {
        return this.changeCount;
    }

    /**
     * Finds the first byte of a range that may have changed after a change count of {@link #getChangeCount()} was observed; a region may answer
     * a byte before the first change, never one after it.
     *
     * @param offset      the first byte offset, with {@code length} bytes inside the region
     * @param length      the number of bytes, at least {@code 1}
     * @param changeCount a change count observed earlier
     * @return {@code -1} if no write changed a byte and no snapshot was read since, {@code 0} otherwise
     */
    @Override
    public int findChangeSince(int offset, int length, long changeCount) {
        return changeCount == this.changeCount ? -1 : 0;
    }

    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        return this.storage[offset] & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the domain state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        if (this.storage[offset] != (byte) value) {
            this.changes.prepareWrite();

            this.storage[offset] = (byte) value;
            this.changeCount++;
        }
    }

    /**
     * Copies a range of bytes, as consecutive {@link #readByte} calls do.
     *
     * @param offset            the first byte offset, with {@code length} bytes inside the region
     * @param destination       the receiving array
     * @param destinationOffset the first index written
     * @param length            the number of bytes
     */
    @Override
    public void read(int offset, byte @NotNull [] destination, int destinationOffset, int length) {
        System.arraycopy(this.storage, offset, destination, destinationOffset, length);
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the block's bytes ({@link ClassicStorageChanges#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.changes.writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The change count grows.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.changes.readSnapshot(reader);
        this.changeCount++;
    }
}
