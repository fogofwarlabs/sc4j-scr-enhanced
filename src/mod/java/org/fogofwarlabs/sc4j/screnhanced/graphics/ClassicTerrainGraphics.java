package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/**
 * The classic terrain pictures of one game: the minitile pixels ({@code .vr4}) and the megatile minitile references ({@code .vx4}) the classic
 * game kept in memory at the addresses its tileset pointers hold. A write to them changes the picture of every megatile that shows the written
 * minitile or whose references were written; the megatile draws the picture composed from the written and installed data.
 * <p>
 * The terrain pictures a simulation plugin of the game replaces ({@link TerrainReplacements}) win over the written data: the SD graphics
 * draw a replaced megatile's SD pixels where they cover it, over the written or installed picture, and the HD and HD2 graphics draw its
 * picture over the installed HD tile ({@link #findTerrainTilePicture}).
 * <p>
 * The pictures are presentation: the plugin observes the writes through the game's memory view and never changes the game. The installed data is
 * read on the first write or the first drawn replacement. The written minitiles and megatile entries are the plugin's part of the game snapshot
 * ({@link #writeSnapshot}).
 */
public final class ClassicTerrainGraphics implements ScrGamePlugin, SnapshotContributor {
    /**
     * The classic address of the pointer to the minitile pixels: {@value #MINITILE_SIZE} palette indices per minitile, rows from the top.
     */
    public static final int MINITILE_POINTER = 0x628444;
    /**
     * The size of the minitile pixel buffer.
     */
    public static final int MINITILE_BUFFER_SIZE = 0x300000;
    /**
     * The classic address of the pointer to the megatile references: one WORD per minitile of a megatile, rows from the top, the minitile index
     * shifted left by one above the horizontal mirror bit.
     */
    public static final int MEGATILE_POINTER = 0x628458;
    /**
     * The size of the megatile reference buffer.
     */
    public static final int MEGATILE_BUFFER_SIZE = 0x32000;
    /**
     * The bytes of one minitile's pixels.
     */
    public static final int MINITILE_SIZE = TerrainTileset.MINI_TILE_SIZE * TerrainTileset.MINI_TILE_SIZE;
    /**
     * The minitiles of a megatile.
     */
    public static final int MEGATILE_MINITILES = TerrainTileset.MINI_TILES_PER_ROW * TerrainTileset.MINI_TILES_PER_ROW;
    /**
     * The bytes of one classic megatile entry: one WORD reference per minitile.
     */
    public static final int MEGATILE_ENTRY_SIZE = MEGATILE_MINITILES * Short.BYTES;

    /**
     * The extension of the installed minitile pixel file.
     */
    static final @NotNull String MINITILE_EXTENSION = ".vr4";
    /**
     * The extension of the installed megatile reference file.
     */
    static final @NotNull String MEGATILE_EXTENSION = ".vx4ex";

    /**
     * The bytes of one installed {@code .vx4ex} megatile entry: one DWORD reference per minitile.
     */
    private static final int INSTALLED_MEGATILE_ENTRY_SIZE = MEGATILE_MINITILES * Integer.BYTES;

    private static final int MIRRORED = 1;
    private static final int INDEX_SHIFT = 1;

    private static final int WORD_MASK = 0xFFFF;
    private static final int WORD_SHIFT = 16;
    private static final int DWORD_MASK = Integer.BYTES - 1;

    /**
     * Reads the files of the installed tileset.
     */
    @FunctionalInterface
    public interface InstalledTileset {
        /**
         * Reads a file of the game's installed tileset.
         *
         * @param extension the file extension with its dot, {@code .vr4} or {@code .vx4ex}
         * @return the file contents
         * @throws IOException if the file cannot be read
         */
        byte @NotNull [] readFile(@NotNull String extension) throws IOException;
    }

    /**
     * A classic picture of a replaced megatile: the replacement's pixels over the base picture.
     */
    private static final class ReplacedPicture {
        private final byte @Nullable [] base;
        private final byte @NotNull [] pixels;

        private final byte @NotNull [] picture;

        private ReplacedPicture(byte @Nullable [] base, byte @NotNull [] pixels, byte @NotNull [] picture) {
            this.base   = base;
            this.pixels = pixels;

            this.picture = picture;
        }
    }

    private static int readPointer(@NotNull ClassicMemoryView memory, int address) {
        byte[] pointer = new byte[Integer.BYTES];

        return memory.read(address, pointer, 0, pointer.length) == pointer.length ? LittleEndianUtils.readInt32(pointer, 0) : 0;
    }


    private final @NotNull InstalledTileset installed;
    private final @NotNull Supplier<@Nullable TerrainReplacements> replacementSource;

    private int minitileBase;
    private int megatileBase;

    private byte @Nullable [] installedMinitiles;
    private byte @Nullable [] installedMegatiles;
    private boolean installedFailed;

    /**
     * The written minitiles: their pixels, installed pixels with the written bytes.
     */
    private final @NotNull Map<Integer, byte[]> minitiles;
    /**
     * The written megatile entries: their references, installed references with the written WORDs.
     */
    private final @NotNull Map<Integer, int[]> megatiles;

    /**
     * The composed pictures of the changed megatiles, as of the last composition.
     */
    private final @NotNull Map<Integer, byte[]> pictures;
    private boolean changed;

    /**
     * The terrain pictures of the game's simulation plugin, {@code null} until it is found.
     */
    private @Nullable TerrainReplacements replacements;
    /**
     * The classic pictures of the replaced megatiles, as of their last composition.
     */
    private final @NotNull Map<Integer, ReplacedPicture> replacedPictures;

    /**
     * Creates a {@link ClassicTerrainGraphics} instance over a game's installed tileset.
     *
     * @param installed         the installed tileset files
     * @param replacementSource the terrain pictures a simulation plugin of the game replaces, or {@code null} while there are none; asked until it gives them
     */
    public ClassicTerrainGraphics(@NotNull InstalledTileset installed, @NotNull Supplier<@Nullable TerrainReplacements> replacementSource) {
        this.installed         = installed;
        this.replacementSource = replacementSource;

        this.minitileBase = 0;
        this.megatileBase = 0;

        this.installedMinitiles = null;
        this.installedMegatiles = null;
        this.installedFailed    = false;

        this.minitiles = new HashMap<>();
        this.megatiles = new HashMap<>();

        this.pictures = new HashMap<>();
        this.changed  = false;

        this.replacements     = null;
        this.replacedPictures = new HashMap<>();
    }

    /**
     * Called when the game's EUD address space is created, on the first EUD access of the game's triggers, and again when a restore of the game
     * drops the address space and a later access or restore creates a new one; the plugin may observe writes and read memory through the view
     * from then on.
     * <p>
     * Observes the buffers the two tileset pointers name.
     *
     * @param memory the read-only view of the address space
     */
    @Override
    public void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
        this.minitileBase = readPointer(memory, MINITILE_POINTER);
        this.megatileBase = readPointer(memory, MEGATILE_POINTER);

        if (this.minitileBase != 0) {
            memory.observeWrites(this.minitileBase, MINITILE_BUFFER_SIZE, this::onMinitileWrite);
        }

        if (this.megatileBase != 0) {
            memory.observeWrites(this.megatileBase, MEGATILE_BUFFER_SIZE, this::onMegatileWrite);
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
     * Writes the number of written minitiles, then per minitile in index order its index and pixels, then the written megatile entries the same
     * way with their references.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.minitiles.size());

        for (Map.Entry<Integer, byte[]> entry : new TreeMap<>(this.minitiles).entrySet()) {
            writer.writeInt(entry.getKey());
            writer.writeBytes(entry.getValue());
        }

        writer.writeInt(this.megatiles.size());

        for (Map.Entry<Integer, int[]> entry : new TreeMap<>(this.megatiles).entrySet()) {
            writer.writeInt(entry.getKey());
            writer.writeInts(entry.getValue());
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.minitiles.clear();
        this.megatiles.clear();

        int minitileCount = reader.readCount(Integer.BYTES + Integer.BYTES + MINITILE_SIZE);

        for (int index = 0; index < minitileCount; index++) {
            int minitile = reader.readInt();
            byte[] pixels = new byte[MINITILE_SIZE];

            reader.readBytes(pixels);

            if (this.minitiles.put(minitile, pixels) != null) {
                throw Exceptions.newIOException("The state snapshot holds the written minitile {0} twice.", minitile);
            }
        }

        int megatileCount = reader.readCount(Integer.BYTES + Integer.BYTES + MEGATILE_MINITILES * Integer.BYTES);

        for (int index = 0; index < megatileCount; index++) {
            int megatile = reader.readInt();
            int[] references = new int[MEGATILE_MINITILES];

            reader.readInts(references);

            if (this.megatiles.put(megatile, references) != null) {
                throw Exceptions.newIOException("The state snapshot holds the written megatile {0} twice.", megatile);
            }
        }

        this.changed = true;
    }

    /**
     * Finds the picture a terrain megatile draws instead of its installed one: {@value TerrainTileset#TILE_SIZE} by
     * {@value TerrainTileset#TILE_SIZE} palette indices, rows from the top. The same array is returned while the picture is unchanged.
     * <p>
     * The picture is composed from the written data, if the megatile shows a written minitile or its references were written, with the SD pixels
     * of a replaced megatile over it.
     *
     * @param megatile the megatile index of a drawn tile
     * @return the palette indices, or {@code null} for the installed picture
     */
    @Override
    public byte @Nullable [] findTerrainTile(int megatile) {
        if (this.changed) {
            this.changed = false;

            this.compose();
        }

        byte[] written = this.pictures.get(megatile);
        TerrainReplacements replaced = this.findReplacements();

        if (replaced == null || replaced.isEmpty()) {
            return written;
        }

        byte[] pixels = replaced.findPixels(megatile);
        byte[] coverage = replaced.findCoverage(megatile);

        if (pixels == null || coverage == null) {
            return written;
        }

        ReplacedPicture previous = this.replacedPictures.get(megatile);

        if (previous != null && previous.base == written && previous.pixels == pixels) {
            return previous.picture;
        }

        byte[] picture = written != null ? written.clone() : this.composeInstalledMegatile(megatile);

        for (int index = 0; index < picture.length; index++) {
            if (coverage[index] != 0) {
                picture[index] = pixels[index];
            }
        }

        this.replacedPictures.put(megatile, new ReplacedPicture(written, pixels, picture));

        return picture;
    }

    /**
     * Finds the picture a terrain megatile draws instead of its installed one in the HD and HD2 graphics: a picture of any size, stretched over
     * the tile with linear filtering and drawn with its alpha over the installed HD tile, in place of the picture of {@link #findTerrainTile}. The
     * SD graphics keep {@link #findTerrainTile}. The same instance is returned while the picture is unchanged.
     * <p>
     * The picture is that of a replaced megatile.
     *
     * @param megatile the megatile index of a drawn tile
     * @return the picture, or {@code null} if the megatile is not replaced
     */
    @Override
    public @Nullable Picture findTerrainTilePicture(int megatile) {
        TerrainReplacements replaced = this.findReplacements();

        return replaced == null || replaced.isEmpty() ? null : replaced.findPicture(megatile);
    }

    /**
     * @return the terrain pictures of the game's simulation plugin, or {@code null} while there are none
     */
    private @Nullable TerrainReplacements findReplacements() {
        TerrainReplacements replaced = this.replacements;

        if (replaced == null) {
            replaced          = this.replacementSource.get();
            this.replacements = replaced;
        }

        return replaced;
    }

    /**
     * Composes a megatile's installed picture, or a picture of index {@code 0} when the installed data cannot be read.
     */
    private byte @NotNull [] composeInstalledMegatile(int megatile) {
        return this.loadInstalled() ? this.composeMegatile(megatile) : new byte[TerrainTileset.TILE_SIZE * TerrainTileset.TILE_SIZE];
    }

    /**
     * Stores a written DWORD of minitile pixels.
     *
     * @param address the written classic address
     * @param value   the stored DWORD
     */
    private void onMinitileWrite(int address, int value) {
        if (!this.loadInstalled()) {
            return;
        }

        int offset = address - this.minitileBase;
        byte[] pixels = this.minitiles.computeIfAbsent(offset / MINITILE_SIZE, this::copyInstalledMinitile);

        LittleEndianUtils.writeInt32(pixels, offset % MINITILE_SIZE & ~DWORD_MASK, value);

        this.changed = true;
    }

    /**
     * Stores a written DWORD of megatile references: two WORD references.
     *
     * @param address the written classic address
     * @param value   the stored DWORD
     */
    private void onMegatileWrite(int address, int value) {
        if (!this.loadInstalled()) {
            return;
        }

        int offset = address - this.megatileBase;
        int[] references = this.megatiles.computeIfAbsent(offset / MEGATILE_ENTRY_SIZE, this::copyInstalledMegatile);
        int word = (offset % MEGATILE_ENTRY_SIZE & ~DWORD_MASK) / Short.BYTES;

        references[word]     = value & WORD_MASK;
        references[word + 1] = value >>> WORD_SHIFT;

        this.changed = true;
    }

    /**
     * Reads the installed minitile pixels and megatile references once.
     *
     * @return {@code true} if they are loaded, {@code false} if they cannot be read
     */
    private boolean loadInstalled() {
        if (this.installedMinitiles != null) {
            return true;
        }

        if (this.installedFailed) {
            return false;
        }

        try {
            this.installedMegatiles = this.installed.readFile(MEGATILE_EXTENSION);
            this.installedMinitiles = this.installed.readFile(MINITILE_EXTENSION);

            return true;
        } catch (IOException exception) {
            this.installedFailed = true;

            return false;
        }
    }

    private byte @NotNull [] copyInstalledMinitile(int minitile) {
        byte[] pixels = new byte[MINITILE_SIZE];
        byte[] source = this.installedMinitiles;
        long start = (long) minitile * MINITILE_SIZE;

        if (source != null && start + MINITILE_SIZE <= source.length) {
            System.arraycopy(source, (int) start, pixels, 0, MINITILE_SIZE);
        }

        return pixels;
    }

    private int @NotNull [] copyInstalledMegatile(int megatile) {
        int[] references = new int[MEGATILE_MINITILES];
        byte[] source = this.installedMegatiles;
        long start = (long) megatile * INSTALLED_MEGATILE_ENTRY_SIZE;

        if (source != null && start + INSTALLED_MEGATILE_ENTRY_SIZE <= source.length) {
            for (int index = 0; index < MEGATILE_MINITILES; index++) {
                references[index] = LittleEndianUtils.readInt32(source, (int) start + index * Integer.BYTES);
            }
        }

        return references;
    }

    /**
     * Composes the pictures of the megatiles that show a written minitile or whose references were written, and drops the pictures of the other
     * megatiles; a picture equal to the last one keeps its array.
     */
    private void compose() {
        if (!this.minitiles.isEmpty() || !this.megatiles.isEmpty()) {
            this.loadInstalled();
        }

        Set<Integer> changedMegatiles = new HashSet<>(this.megatiles.keySet());
        byte[] source = this.installedMegatiles;

        if (source != null && !this.minitiles.isEmpty()) {
            for (int megatile = 0; megatile < source.length / INSTALLED_MEGATILE_ENTRY_SIZE; megatile++) {
                for (int index = 0; index < MEGATILE_MINITILES; index++) {
                    int reference = LittleEndianUtils.readInt32(source, megatile * INSTALLED_MEGATILE_ENTRY_SIZE + index * Integer.BYTES);

                    if (this.minitiles.containsKey(reference >>> INDEX_SHIFT)) {
                        changedMegatiles.add(megatile);

                        break;
                    }
                }
            }
        }

        this.pictures.keySet().retainAll(changedMegatiles);

        for (int megatile : changedMegatiles) {
            byte[] picture = this.composeMegatile(megatile);
            byte[] previous = this.pictures.get(megatile);

            if (previous == null || !Arrays.equals(previous, picture)) {
                this.pictures.put(megatile, picture);
            }
        }
    }

    /**
     * Composes a megatile's picture from its references and the minitile pixels, mirroring a minitile whose reference has the mirror bit.
     *
     * @param megatile the megatile index
     * @return the {@code 32x32} palette indices
     */
    private byte @NotNull [] composeMegatile(int megatile) {
        int[] references = this.megatiles.get(megatile);

        if (references == null) {
            references = this.copyInstalledMegatile(megatile);
        }

        byte[] picture = new byte[TerrainTileset.TILE_SIZE * TerrainTileset.TILE_SIZE];

        for (int index = 0; index < MEGATILE_MINITILES; index++) {
            int reference = references[index];
            int minitile = reference >>> INDEX_SHIFT;
            byte[] pixels = this.minitiles.get(minitile);

            if (pixels == null) {
                pixels = this.copyInstalledMinitile(minitile);
            }

            int left = index % TerrainTileset.MINI_TILES_PER_ROW * TerrainTileset.MINI_TILE_SIZE;
            int top = index / TerrainTileset.MINI_TILES_PER_ROW * TerrainTileset.MINI_TILE_SIZE;
            boolean mirrored = (reference & MIRRORED) != 0;

            for (int row = 0; row < TerrainTileset.MINI_TILE_SIZE; row++) {
                for (int column = 0; column < TerrainTileset.MINI_TILE_SIZE; column++) {
                    int sourceColumn = mirrored ? TerrainTileset.MINI_TILE_SIZE - 1 - column : column;

                    picture[(top + row) * TerrainTileset.TILE_SIZE + left + column] = pixels[row * TerrainTileset.MINI_TILE_SIZE + sourceColumn];
                }
            }
        }

        return picture;
    }
}
