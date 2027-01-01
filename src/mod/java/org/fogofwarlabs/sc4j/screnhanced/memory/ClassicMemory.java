package org.fogofwarlabs.sc4j.screnhanced.memory;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySink;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * The classic memory of one game: the classic structures ({@link #createStructures}) that the SC:R mod does not serve in the classic layout,
 * each served in the classic layout with its buffers on a heap of the game ({@link ClassicHeap}). Every other address keeps what the SC:R mod
 * serves.
 */
public final class ClassicMemory implements ClassicMemorySource {
    /**
     * The width of the classic game screen in pixels.
     */
    public static final int SCREEN_WIDTH = 640;
    /**
     * The height of the classic game screen in pixels.
     */
    public static final int SCREEN_HEIGHT = 480;
    /**
     * The classic address of the game screen bitmap: the picture the classic game draws and shows.
     */
    public static final int GAME_SCREEN = 0x6CEFF0;
    /**
     * The classic address of the pointer to the resource icons: the installed {@code game\icons.grp}, a GRP whose frames hold their pixels
     * uncompressed, rows from the top.
     */
    public static final int RESOURCE_ICONS = 0x68C238;
    /**
     * The size of the block of the resource icons: the installed GRP and room after it for a larger one.
     */
    public static final int RESOURCE_ICONS_SIZE = 0x10000;
    /**
     * The classic address of the pointer to the console transparency: a header whose DWORD at {@code +8} is {@link #CONSOLE_TRANSPARENCY_DATA},
     * followed by the picture size and the bounds of its opaque pixels.
     */
    public static final int CONSOLE_TRANSPARENCY = 0x6D5E14;
    /**
     * The classic address of the data of the console transparency: for every screen row, pairs of BYTE counts of skipped and copied pixels, and
     * a zero pair at the row's end.
     */
    public static final int CONSOLE_TRANSPARENCY_DATA = 0xE770B0;
    /**
     * The size of the largest transparency data of one screen: per row, one pair for every two pixels and the end pair.
     */
    public static final int TRANSPARENCY_DATA_SIZE = SCREEN_HEIGHT * (SCREEN_WIDTH + Short.BYTES);

    /**
     * Reads an installed file of the game.
     */
    @FunctionalInterface
    public interface InstalledFile {
        /**
         * Reads the file.
         *
         * @return the file's bytes
         * @throws IOException if the file cannot be read
         */
        byte @NotNull [] read() throws IOException;
    }

    /**
     * Lists the served structures: the buffers, the dialogs ({@link ClassicDialogStructure#DIALOGS}), the image GRP table and the console areas.
     *
     * @param resourceIcons the initial bytes of the resource icons, at most {@link #RESOURCE_ICONS_SIZE}
     * @return the structures
     */
    public static @NotNull List<@NotNull ClassicStructure> createStructures(byte @NotNull [] resourceIcons) {
        return List.of(
                new ClassicPointerStructure(RESOURCE_ICONS, RESOURCE_ICONS_SIZE, resourceIcons),
                new ClassicBitmapStructure(GAME_SCREEN, SCREEN_WIDTH, SCREEN_HEIGHT),
                new ClassicBufferStructure(CONSOLE_TRANSPARENCY_DATA, TRANSPARENCY_DATA_SIZE),
                ClassicDialogStructure.COMMAND_CARD,
                ClassicDialogStructure.SELECTION,
                ClassicDialogStructure.RESOURCES,
                ClassicDialogStructure.PORTRAIT,
                ClassicDialogStructure.MINIMAP,
                ClassicDialogStructure.MENU,
                ClassicDialogStructure.TEXT_BOX,
                new ClassicGrpTableStructure(),
                new ClassicConsoleAreaStructure()
        );
    }

    /**
     * Reads a pointer of the classic memory.
     *
     * @param memory  the memory of the game
     * @param address the classic address of the pointer
     * @return the address the pointer holds, or {@code 0} if the pointer cannot be read
     */
    public static int readPointer(@NotNull ClassicMemoryReader memory, int address) {
        byte[] pointer = new byte[Integer.BYTES];

        return memory.read(address, pointer, 0, pointer.length) == pointer.length ? LittleEndianUtils.readInt32(pointer, 0) : 0;
    }


    private final @Nullable InstalledFile resourceIcons;

    /**
     * Creates a {@link ClassicMemory} instance whose resource icons are zero.
     */
    public ClassicMemory() {
        this(null);
    }

    /**
     * Creates a {@link ClassicMemory} instance.
     *
     * @param resourceIcons reads the installed resource icons when the regions are added, or {@code null} for zero
     */
    public ClassicMemory(@Nullable InstalledFile resourceIcons) {
        this.resourceIcons = resourceIcons;
    }

    /**
     * Adds the source's regions to a game's address space, once, when the address space is created, after the regions of the SC:R mod and before
     * the plugins see the address space.
     * <p>
     * Adds the regions of every served structure in the order of {@link #createStructures}: first the structures that do not follow the machine,
     * then those that do ({@link ClassicStructure#isMachineState()}), so the heap addresses of the first stay the same on every machine. The
     * resource icons are zero when the installed file cannot be read or does not fit.
     *
     * @param sink the sink that adds the regions
     * @throws IllegalArgumentException if a region overlaps memory a source may not serve
     */
    @Override
    public void provideRegions(@NotNull ClassicMemorySink sink) {
        ClassicHeap heap = new ClassicHeap();
        List<ClassicStructure> structures = createStructures(this.readResourceIcons());

        for (ClassicStructure structure : structures) {
            if (!structure.isMachineState()) {
                structure.provide(sink, heap);
            }
        }

        for (ClassicStructure structure : structures) {
            if (structure.isMachineState()) {
                structure.provide(sink, heap);
            }
        }
    }

    private byte @NotNull [] readResourceIcons() {
        InstalledFile file = this.resourceIcons;

        if (file == null) {
            return new byte[0];
        }

        try {
            byte[] bytes = file.read();

            return bytes.length <= RESOURCE_ICONS_SIZE ? bytes : new byte[0];
        } catch (IOException exception) {
            return new byte[0];
        }
    }
}
