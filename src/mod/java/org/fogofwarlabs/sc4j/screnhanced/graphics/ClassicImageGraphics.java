package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageAnimation;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageSheet;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrImagePlugin;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImagePool;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicGrpTableStructure;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The classic image graphics of one game: which GRP in game memory each image draws, by the rule of the classic game. A write to the image GRP
 * table names the GRP of the images created after it; a write to the GRP pointer of an image array entry names the GRP of the image that holds the
 * entry at that time. An image draws its entry's pointer if the image existed at that write, else the table pointer of its image type written last
 * before the image was created; pointer {@code 0} draws the installed graphics.
 * <p>
 * Writes to the frame and the render function of an image array entry apply to the image that holds the entry, as long as the image's own frame,
 * or its own draw function, is the one it had at the write: the next change of the image's own state replaces the written value. A written frame
 * selects the frame index, unless the image's GRP in memory cannot be read; a written render function selects the draw function it renders
 * ({@link #RENDER_FUNCTIONS}), an unknown render function keeps the image's own.
 * <p>
 * A pointer names the graphics of {@link EmbeddedGraphics}: a GRP for the SD graphics, which may link an HD and an HD2 anim, or an anim for the
 * HD graphics. A pointer the GRP table held when the game's memory was created names the installed graphics of that entry's image, so a copied
 * table entry draws another image's graphics in every graphics.
 * <p>
 * A script's replacement of an image's graphics ({@link ImageReplacements}, found through {@link ImageReplacementSource}) wins over every EUD
 * GRP and anim pointer of the image: the image draws the replacement's GRP and anims, the installed graphics where the replacement has none, and
 * never the graphics its pointer names or another image's installed graphics. Written frames and render functions still apply to it, and a
 * frame or draw function a script set for the image wins over them.
 * <p>
 * The plugin observes the writes through the game's memory view and never changes the game: the simulation keeps the installed GRP's dimensions.
 * A GRP in memory is read at its pointer when it is first drawn and its frames are decoded when they are drawn ({@link EmbeddedGrp}); an anim is
 * read when it is first drawn and parsed off the drawing thread ({@link EmbeddedAnim}), the parsed anims of a game kept within
 * {@code 256} MiB. Graphics that cannot be read draw the installed graphics.
 * <p>
 * The observed writes are the plugin's part of the game snapshot ({@link #writeSnapshot}); the graphics in memory are read again after a
 * restore.
 */
public final class ClassicImageGraphics implements ScrImagePlugin, SnapshotContributor {
    /**
     * The classic address of the image GRP table: one GRP pointer per {@code images.dat} entry.
     */
    public static final int GRP_TABLE = ClassicGrpTableStructure.GRP_TABLE;
    /**
     * The number of entries of the image GRP table, the {@code images.dat} entries.
     */
    public static final int GRP_TABLE_ENTRIES = ClassicGrpTableStructure.GRP_TABLE_ENTRIES;
    /**
     * The classic address of the image array: one entry per image slot.
     */
    public static final int IMAGE_ARRAY = 0x52F568;
    /**
     * The size of an image array entry.
     */
    public static final int IMAGE_ENTRY_SIZE = 0x40;
    /**
     * The number of image array entries.
     */
    public static final int IMAGE_ENTRIES = 5000;
    /**
     * The offset of the GRP pointer in an image array entry.
     */
    public static final int IMAGE_GRP_OFFSET = 0x2C;
    /**
     * The offset of the frame DWORD in an image array entry: the frame set in the low WORD, the drawn frame index in the high WORD.
     */
    public static final int IMAGE_FRAME_OFFSET = 0x18;
    /**
     * The offset of the render function pointer in an image array entry.
     */
    public static final int IMAGE_RENDER_OFFSET = 0x34;
    /**
     * The unflipped classic render function of the normal draw function.
     */
    public static final int NORMAL_RENDER_FUNCTION = 0x0040ABBE;
    /**
     * The classic render functions with a known draw function: {render function, draw function} rows.
     */
    public static final int @NotNull [] RENDER_FUNCTIONS = {NORMAL_RENDER_FUNCTION, SpriteImage.MODIFIER_NORMAL};

    /**
     * The number of values of one row of {@link #RENDER_FUNCTIONS}.
     */
    private static final int RENDER_ROW_SIZE = 2;
    /**
     * The shift of the drawn frame index in the frame DWORD.
     */
    private static final int FRAME_INDEX_SHIFT = 16;

    /**
     * The shift that converts mebibytes to bytes.
     */
    private static final int MEBIBYTE_SHIFT = 20;
    /**
     * The bytes of parsed anims a game keeps.
     */
    static final long ANIMATION_BUDGET = 256L << MEBIBYTE_SHIFT;

    /**
     * The name of the work scope of a game's anims.
     */
    private static final @NotNull String WORK_NAME = "classic-image-graphics";

    /**
     * The table writes kept per image type before the history grows.
     */
    private static final int INITIAL_HISTORY = 4;
    /**
     * The factor the table write history of an image type grows by.
     */
    private static final int HISTORY_GROWTH = 2;

    /**
     * The number of values a slot record of the snapshot holds besides its values: the slot and its generation.
     */
    private static final int SLOT_RECORD_HEAD = 2;

    /**
     * The frames of a replacement that draws nothing: a sheet without frames.
     */
    private static final @NotNull ScrImageSheet NO_FRAMES = new NoFrames();

    /**
     * A sheet without frames.
     */
    private static final class NoFrames implements ScrImageSheet {
        /**
         * @return the number of frames
         */
        @Override
        public int getFrameCount() {
            return 0;
        }

        /**
         * Returns one frame as a one-frame indexed sheet. The same instance is returned while the frame's pixels are unchanged.
         *
         * @param frameIndex the frame index, {@code 0} up to {@link #getFrameCount()} minus one
         * @return the one-frame sheet
         * @throws IOException if the index names no frame or the frame cannot be decoded
         */
        @Override
        public @NotNull SpriteSheet getFrame(int frameIndex) throws IOException {
            throw Exceptions.newIOException("The sheet has no frame {0}.", frameIndex);
        }
    }

    /**
     * Writes the image slots with a written value: their number, then per slot the slot, its generation at the write and the written values.
     *
     * @param writer      the writer of the snapshot
     * @param generations the generations per slot, {@code -1} for a slot without a write
     * @param values      the written values per slot
     */
    private static void writeSlots(@NotNull StateSnapshotWriter writer, int @NotNull [] generations, int @NotNull [] @NotNull ... values) {
        int count = 0;

        for (int generation : generations) {
            if (generation != -1) {
                count++;
            }
        }

        writer.writeInt(count);

        for (int slot = 0; slot < generations.length; slot++) {
            if (generations[slot] != -1) {
                writer.writeInt(slot);
                writer.writeInt(generations[slot]);

                for (int[] slotValues : values) {
                    writer.writeInt(slotValues[slot]);
                }
            }
        }
    }

    /**
     * Reads the image slots written by {@link #writeSlots}; the other slots get no write.
     *
     * @param reader      the reader of the snapshot
     * @param generations receives the generations per slot
     * @param values      receive the written values per slot
     * @throws IOException if the snapshot ends early or holds a slot out of range
     */
    private static void readSlots(@NotNull StateSnapshotReader reader, int @NotNull [] generations, int @NotNull [] @NotNull ... values) throws IOException {
        Arrays.fill(generations, -1);

        for (int[] slotValues : values) {
            Arrays.fill(slotValues, 0);
        }

        int count = reader.readCount(Integer.BYTES * (SLOT_RECORD_HEAD + values.length));

        for (int index = 0; index < count; index++) {
            int slot = reader.readInt();

            if (slot < 0 || slot >= generations.length) {
                throw Exceptions.newIOException("The state snapshot holds the writes of image slot {0}, out of 0..{1}.",
                                                slot, generations.length - 1);
            }

            generations[slot] = reader.readInt();

            for (int[] slotValues : values) {
                slotValues[slot] = reader.readInt();
            }
        }
    }

    private static int findDrawFunction(int renderFunction) {
        for (int index = 0; index < RENDER_FUNCTIONS.length; index += RENDER_ROW_SIZE) {
            if (RENDER_FUNCTIONS[index] == renderFunction) {
                return RENDER_FUNCTIONS[index + 1];
            }
        }

        return -1;
    }


    private final @NotNull Supplier<@Nullable SpriteImagePool> images;
    private final @NotNull Supplier<@Nullable ImageReplacements> replacements;

    private @Nullable EmbeddedMemory memory;

    /**
     * Per image type, the numbers of the kept table writes ({@link #tableWriteCount} after each), in write order; a write of the pointer already
     * in effect is not kept.
     */
    private final int @Nullable [] @NotNull [] tableWrites;
    /**
     * Per image type, the pointers of the table writes, in write order.
     */
    private final int @Nullable [] @NotNull [] tablePointers;
    /**
     * Per image type, the number of kept table writes.
     */
    private final int @NotNull [] tableCounts;
    /**
     * The number of kept table writes of every image type.
     */
    private int tableWriteCount;

    /**
     * Per slot of the game's image pool, the slot's generation ({@link SpriteImagePool#getGeneration(int)}) that the last kept table write found.
     */
    private int @NotNull [] allocationGenerations;
    /**
     * Per slot of the game's image pool, the number of kept table writes before the allocation of the generation in
     * {@link #allocationGenerations}.
     */
    private int @NotNull [] allocationWrites;

    /**
     * Per image slot, the slot's generation at the last write to the entry's GRP pointer; {@code -1} before the first.
     */
    private final int @NotNull [] slotGenerations;
    /**
     * Per image slot, the GRP pointer written last.
     */
    private final int @NotNull [] slotPointers;

    /**
     * Per image slot, the slot's generation at the last frame write; {@code -1} before the first.
     */
    private final int @NotNull [] frameGenerations;
    /**
     * Per image slot, the frame index written last.
     */
    private final int @NotNull [] frames;
    /**
     * Per image slot, the image's own drawn frame at the last frame write.
     */
    private final int @NotNull [] ownFrames;

    /**
     * Per image slot, the slot's generation at the last write of a known render function; {@code -1} before the first.
     */
    private final int @NotNull [] drawGenerations;
    /**
     * Per image slot, the draw function of the render function written last.
     */
    private final int @NotNull [] drawFunctions;
    /**
     * Per image slot, the image's own draw function at the last render function write.
     */
    private final int @NotNull [] ownDrawFunctions;

    /**
     * The image a pointer of the GRP table names the installed graphics of: the table's values when the game's memory was created.
     */
    private final @NotNull Map<Integer, Integer> installedPointers;
    /**
     * The graphics in memory by pointer.
     */
    private final @NotNull Map<Integer, EmbeddedGraphics> graphics;
    /**
     * The work scope of the game's anims, a child of the given scope.
     */
    private final @NotNull WorkScope work;
    /**
     * The serial lane that parses the anims of the game's sheet caches.
     */
    private final @NotNull WorkLane parser;
    /**
     * The parsed anim sheets of the game.
     */
    private EmbeddedAnim.@NotNull Cache animations;

    /**
     * Creates a {@link ClassicImageGraphics} instance over a game's images, which opens a child work scope for the anims of the game.
     *
     * @param work         the work scope that holds the child scope
     * @param images       the game's image pool, {@code null} before the game has one
     * @param replacements the image graphics a script of the game replaces, {@code null} for a game without
     */
    public ClassicImageGraphics(@NotNull WorkScope work,
                                @NotNull Supplier<@Nullable SpriteImagePool> images, @NotNull Supplier<@Nullable ImageReplacements> replacements) {
        this.images       = images;
        this.replacements = replacements;

        this.memory = null;

        this.tableWrites     = new int[GRP_TABLE_ENTRIES][];
        this.tablePointers   = new int[GRP_TABLE_ENTRIES][];
        this.tableCounts     = new int[GRP_TABLE_ENTRIES];
        this.tableWriteCount = 0;

        this.allocationGenerations = new int[IMAGE_ENTRIES];
        this.allocationWrites      = new int[IMAGE_ENTRIES];

        this.slotGenerations = new int[IMAGE_ENTRIES];
        this.slotPointers    = new int[IMAGE_ENTRIES];

        this.frameGenerations = new int[IMAGE_ENTRIES];
        this.frames           = new int[IMAGE_ENTRIES];
        this.ownFrames        = new int[IMAGE_ENTRIES];

        this.drawGenerations  = new int[IMAGE_ENTRIES];
        this.drawFunctions    = new int[IMAGE_ENTRIES];
        this.ownDrawFunctions = new int[IMAGE_ENTRIES];

        this.installedPointers = new HashMap<>();
        this.graphics          = new HashMap<>();
        this.work              = work.openChild(WORK_NAME);
        this.parser            = EmbeddedAnim.createParser(this.work);
        this.animations        = new EmbeddedAnim.Cache(this.parser, ANIMATION_BUDGET);

        Arrays.fill(this.slotGenerations, -1);
        Arrays.fill(this.frameGenerations, -1);
        Arrays.fill(this.drawGenerations, -1);
    }

    /**
     * Called when the game's EUD address space is created, on the first EUD access of the game's triggers, and again when a restore of the game
     * drops the address space and a later access or restore creates a new one; the plugin may observe writes and read memory through the view
     * from then on.
     * <p>
     * Reads the installed graphics pointers of the image GRP table, observes the table and the image array through the view, and reads the
     * graphics in memory through it from then on.
     *
     * @param memory the read-only view of the address space
     */
    @Override
    public void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
        this.memory = EmbeddedMemory.of(memory);

        this.installedPointers.clear();
        this.graphics.clear();

        this.animations = new EmbeddedAnim.Cache(this.parser, ANIMATION_BUDGET);

        byte[] table = new byte[GRP_TABLE_ENTRIES * Integer.BYTES];
        int count = memory.read(GRP_TABLE, table, 0, table.length) / Integer.BYTES;

        for (int type = 0; type < count; type++) {
            int pointer = LittleEndianUtils.readInt32(table, type * Integer.BYTES);

            if (pointer != 0) {
                this.installedPointers.putIfAbsent(pointer, type);
            }
        }

        memory.observeWrites(GRP_TABLE, GRP_TABLE_ENTRIES * Integer.BYTES, this::onTableWrite);
        memory.observeWrites(IMAGE_ARRAY, IMAGE_ENTRIES * IMAGE_ENTRY_SIZE, this::onImageWrite);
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
     * Writes whether the game's address space exists, the number of kept table writes, the image types with kept table writes and their writes,
     * the allocations the table writes found if any were kept, then the image slots with a written GRP pointer, frame and render function and the
     * written values. The graphics in memory are not written.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.memory != null);
        writer.writeInt(this.tableWriteCount);

        int types = 0;

        for (int count : this.tableCounts) {
            if (count != 0) {
                types++;
            }
        }

        writer.writeInt(types);

        for (int type = 0; type < GRP_TABLE_ENTRIES; type++) {
            int count = this.tableCounts[type];
            int[] writes = this.tableWrites[type];
            int[] pointers = this.tablePointers[type];

            if (count != 0 && writes != null && pointers != null) {
                writer.writeInt(type);
                writer.writeInts(Arrays.copyOf(writes, count));
                writer.writeInts(Arrays.copyOf(pointers, count));
            }
        }

        if (this.tableWriteCount != 0) {
            writer.writeInts(this.allocationGenerations);
            writer.writeInts(this.allocationWrites);
        }

        writeSlots(writer, this.slotGenerations, this.slotPointers);
        writeSlots(writer, this.frameGenerations, this.frames, this.ownFrames);
        writeSlots(writer, this.drawGenerations, this.drawFunctions, this.ownDrawFunctions);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The graphics in memory are read again at their next use; a snapshot of a game without an address space drops them and the memory view, and
     * the next address space of the game brings a new one ({@link #onAddressSpaceCreated}).
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds the writes of an address space the game does not have, an image type or slot out of range, or table writes without pointers
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        boolean attached = reader.readBoolean();

        if (attached && this.memory == null) {
            throw Exceptions.newIOException("The state snapshot holds the image writes of an EUD address space the game does not have.");
        }

        this.tableWriteCount = reader.readInt();

        Arrays.fill(this.tableWrites, null);
        Arrays.fill(this.tablePointers, null);
        Arrays.fill(this.tableCounts, 0);

        int types = reader.readCount(Integer.BYTES);

        for (int index = 0; index < types; index++) {
            int type = reader.readInt();

            if (type < 0 || type >= GRP_TABLE_ENTRIES || this.tableCounts[type] != 0) {
                throw Exceptions.newIOException("The state snapshot holds the table writes of image {0} twice or out of 0..{1}.",
                                                type, GRP_TABLE_ENTRIES - 1);
            }

            int[] writes = reader.readIntArray();
            int[] pointers = reader.readIntArray();

            if (writes.length == 0 || writes.length != pointers.length) {
                throw Exceptions.newIOException("The state snapshot holds {0} table writes of image {1} with {2} pointers.",
                                                writes.length, type, pointers.length);
            }

            this.tableWrites[type]   = writes;
            this.tablePointers[type] = pointers;
            this.tableCounts[type]   = writes.length;
        }

        if (this.tableWriteCount != 0) {
            this.allocationGenerations = reader.readIntArray();
            this.allocationWrites      = reader.readIntArray();

            if (this.allocationGenerations.length != this.allocationWrites.length) {
                throw Exceptions.newIOException("The state snapshot holds {0} image allocations with {1} write counts.",
                                                this.allocationGenerations.length, this.allocationWrites.length);
            }
        } else {
            this.allocationGenerations = new int[IMAGE_ENTRIES];
            this.allocationWrites      = new int[IMAGE_ENTRIES];
        }

        readSlots(reader, this.slotGenerations, this.slotPointers);
        readSlots(reader, this.frameGenerations, this.frames, this.ownFrames);
        readSlots(reader, this.drawGenerations, this.drawFunctions, this.ownDrawFunctions);

        if (attached) {
            for (EmbeddedGraphics found : this.graphics.values()) {
                found.invalidate();
            }
        } else {
            this.memory = null;

            this.installedPointers.clear();
            this.graphics.clear();

            this.animations = new EmbeddedAnim.Cache(this.parser, ANIMATION_BUDGET);
        }
    }

    /**
     * Finds the graphics a sprite image draws instead of its installed GRP: indexed frames that the image's frame index selects, decoded when drawn.
     * Selection circles, health bars and the selection tests keep the installed graphics.
     * <p>
     * The graphics are the GRP of the image's script replacement, no frame for a replacement that draws nothing ({@link ImageGraphics#HIDDEN}),
     * else the sheet of the GRP its pointer names.
     *
     * @param image an image of a drawn sprite
     * @return the frames of the GRP the image draws, or {@code null} for its installed graphics
     */
    @Override
    public @Nullable ScrImageSheet findImageSheet(@NotNull SpriteImage image) {
        ImageGraphics replaced = this.findReplacement(image);

        if (replaced != null) {
            return replaced.isHidden() ? NO_FRAMES : replaced.getGrp();
        }

        EmbeddedGraphics found = this.findGraphics(this.findPointer(image));

        return found == null ? null : found.findGrp();
    }

    /**
     * Finds the HD graphics a sprite image draws instead of its installed anim, in the HD and HD2 graphics; the SD graphics keep
     * {@link #findImageSheet}. Selection circles, health bars and the selection tests keep the installed graphics.
     * <p>
     * The graphics are the anims of the image's script replacement, else the anims its pointer names or links.
     *
     * @param image an image of a drawn sprite
     * @return the anims the image draws, or {@code null} for its installed anim
     */
    @Override
    public @Nullable ScrImageAnimation findImageAnimation(@NotNull SpriteImage image) {
        ImageGraphics replaced = this.findReplacement(image);

        if (replaced != null) {
            return replaced.hasAnimation() ? replaced : null;
        }

        EmbeddedGraphics found = this.findGraphics(this.findPointer(image));

        return found != null && found.hasAnimation() ? found : null;
    }

    /**
     * Finds the image type whose installed graphics a sprite image draws instead of its own, in every graphics: its GRP, its anims, their frame
     * placement and lights. A sheet or anim of the image itself ({@link #findImageSheet}, {@link #findImageAnimation}) is drawn instead.
     * <p>
     * The image type is the one whose GRP table entry held the image's pointer when the game's memory was created; an image with a script
     * replacement keeps its own.
     *
     * @param image an image of a drawn sprite
     * @return the image type, or {@code -1} for the image's own
     */
    @Override
    public int findImageTypeId(@NotNull SpriteImage image) {
        if (this.findReplacement(image) != null) {
            return -1;
        }

        Integer type = this.installedPointers.get(this.findPointer(image));

        return type == null ? -1 : type;
    }

    /**
     * Finds the frame a sprite image draws instead of its own drawn frame, in its installed graphics or in its sheet ({@link #findImageSheet}).
     * <p>
     * The frame is the frame index written to the image's image array entry while it held the entry, until its own frame changes, in the graphics
     * the image draws; an image whose graphics in memory cannot be read draws its own frame, and an image with a script replacement draws the
     * written frame in the replacement. A frame a script set for the image ({@link ImageReplacements#findImageFrame}) wins over the written one.
     *
     * @param image an image of a drawn sprite
     * @return the frame index, or {@code -1} for the image's own frame
     */
    @Override
    public int findImageFrame(@NotNull SpriteImage image) {
        ImageReplacements current = this.replacements.get();
        int scriptFrame = current == null ? -1 : current.findImageFrame(image);

        if (scriptFrame >= 0) {
            return scriptFrame;
        }

        int slot = image.getIndex();

        if (!this.isTracked(image) || slot >= IMAGE_ENTRIES || this.frameGenerations[slot] != image.getPool().getGeneration(slot) ||
            this.ownFrames[slot] != image.getDrawnFrameIndex()) {
            return -1;
        }

        int pointer = this.findPointer(image);

        if (pointer != 0 && !this.installedPointers.containsKey(pointer) && this.findReplacement(image) == null) {
            EmbeddedGraphics found = this.findGraphics(pointer);

            if (found == null || !found.isReadable()) {
                return -1;
            }
        }

        return this.frames[slot];
    }

    /**
     * Finds the draw function a sprite image draws with instead of its own ({@link SpriteImage#getModifier()}).
     * <p>
     * The draw function is that of the render function written to the image's image array entry while it held the entry, until its own draw
     * function changes. A draw function a script set for the image ({@link ImageReplacements#findImageDrawFunction}) wins over the written one.
     *
     * @param image an image of a drawn sprite
     * @return the draw function, or {@code -1} for the image's own
     */
    @Override
    public int findImageDrawFunction(@NotNull SpriteImage image) {
        ImageReplacements current = this.replacements.get();
        int scriptDrawFunction = current == null ? -1 : current.findImageDrawFunction(image);

        if (scriptDrawFunction >= 0) {
            return scriptDrawFunction;
        }

        int slot = image.getIndex();

        if (!this.isTracked(image) || slot >= IMAGE_ENTRIES || this.drawGenerations[slot] != image.getPool().getGeneration(slot) ||
            this.ownDrawFunctions[slot] != image.getModifier()) {
            return -1;
        }

        return this.drawFunctions[slot];
    }

    /**
     * Finds the script replacement of an image's graphics.
     *
     * @param image an image
     * @return the replacement, or {@code null} if the game has no script replacements or none for the image
     */
    private @Nullable ImageGraphics findReplacement(@NotNull SpriteImage image) {
        ImageReplacements current = this.replacements.get();

        return current == null ? null : current.findGraphics(image);
    }

    /**
     * Finds the graphics in memory a pointer names.
     *
     * @param pointer the pointer
     * @return the graphics, or {@code null} for pointer {@code 0}, an installed graphics pointer or before the address space exists
     */
    private @Nullable EmbeddedGraphics findGraphics(int pointer) {
        EmbeddedMemory view = this.memory;

        if (view == null || pointer == 0 || this.installedPointers.containsKey(pointer)) {
            return null;
        }

        return this.graphics.computeIfAbsent(pointer, key -> new EmbeddedGraphics(view, key, this.animations));
    }

    /**
     * Finds the GRP pointer of an image by the classic rule.
     *
     * @param image an image
     * @return the pointer, {@code 0} for the installed graphics
     */
    private int findPointer(@NotNull SpriteImage image) {
        int slot = image.getIndex();
        int generation = image.getPool().getGeneration(slot);
        boolean tracked = this.isTracked(image);

        if (tracked && slot < IMAGE_ENTRIES && this.slotGenerations[slot] == generation) {
            return this.slotPointers[slot];
        }

        int type = image.getImageTypeId();

        if (type < 0 || type >= GRP_TABLE_ENTRIES) {
            return 0;
        }

        int[] writes = this.tableWrites[type];
        int[] pointers = this.tablePointers[type];

        if (writes == null || pointers == null) {
            return 0;
        }

        int writesBefore = this.findWritesBefore(slot, generation, tracked);

        for (int index = this.tableCounts[type] - 1; index >= 0; index--) {
            if (writes[index] <= writesBefore) {
                return pointers[index];
            }
        }

        return 0;
    }

    /**
     * Finds the number of kept table writes before an image was allocated: those before the table write that first found the image's generation
     * in its slot, else every kept write, as the image was allocated after the last one. An image outside the game's image pool holds no image
     * array entry and draws the installed graphics.
     *
     * @param slot       the image's slot
     * @param generation the slot's generation
     * @param tracked    whether the image is of the game's image pool
     * @return the number of kept table writes before the image was allocated
     */
    private int findWritesBefore(int slot, int generation, boolean tracked) {
        if (!tracked) {
            return 0;
        }

        return slot < this.allocationGenerations.length && this.allocationGenerations[slot] == generation ? this.allocationWrites[slot]
                                                                                                          : this.tableWriteCount;
    }

    /**
     * Checks whether an image is of the game's image pool, whose slots are the entries of the image array.
     *
     * @param image an image
     * @return {@code true} if the image is of the game's image pool, {@code false} otherwise
     */
    private boolean isTracked(@NotNull SpriteImage image) {
        return image.getIndex() >= 0 && image.getPool() == this.images.get();
    }

    /**
     * Returns the generation of a slot of the game's image pool.
     *
     * @param slot the slot
     * @return the slot's generation, {@code 0} before the game has an image pool or for a slot outside it
     */
    private int getGeneration(int slot) {
        SpriteImagePool pool = this.images.get();

        return pool == null || slot >= pool.getCapacity() ? 0 : pool.getGeneration(slot);
    }

    /**
     * Records, before a kept table write, the slots of the game's image pool allocated since the previous one: each takes the number of kept
     * table writes so far as the writes before its allocation.
     */
    private void recordAllocations() {
        SpriteImagePool pool = this.images.get();

        if (pool == null) {
            return;
        }

        int capacity = pool.getCapacity();

        if (capacity > this.allocationGenerations.length) {
            this.allocationGenerations = Arrays.copyOf(this.allocationGenerations, capacity);
            this.allocationWrites      = Arrays.copyOf(this.allocationWrites, capacity);
        }

        for (int slot = 0; slot < capacity; slot++) {
            int generation = pool.getGeneration(slot);

            if (generation != this.allocationGenerations[slot]) {
                this.allocationGenerations[slot] = generation;
                this.allocationWrites[slot]      = this.tableWriteCount;
            }
        }
    }

    private void onTableWrite(int address, int value) {
        int type = (address - GRP_TABLE) / Integer.BYTES;
        int count = this.tableCounts[type];
        int[] writes = this.tableWrites[type];
        int[] pointers = this.tablePointers[type];

        if (writes == null || pointers == null) {
            writes   = new int[INITIAL_HISTORY];
            pointers = new int[INITIAL_HISTORY];
        } else if (pointers[count - 1] == value) {
            return;
        } else if (count == pointers.length) {
            writes   = Arrays.copyOf(writes, count * HISTORY_GROWTH);
            pointers = Arrays.copyOf(pointers, count * HISTORY_GROWTH);
        }

        this.recordAllocations();
        this.tableWriteCount++;

        writes[count]   = this.tableWriteCount;
        pointers[count] = value;

        this.tableWrites[type]   = writes;
        this.tablePointers[type] = pointers;
        this.tableCounts[type]   = count + 1;
    }

    private void onImageWrite(int address, int value) {
        int offset = address - IMAGE_ARRAY;
        int slot = offset / IMAGE_ENTRY_SIZE;

        switch (offset % IMAGE_ENTRY_SIZE) {
            case IMAGE_GRP_OFFSET -> {
                this.slotGenerations[slot] = this.getGeneration(slot);
                this.slotPointers[slot]    = value;
            }
            case IMAGE_FRAME_OFFSET -> {
                SpriteImage image = this.findImage(slot);

                if (image != null) {
                    this.frameGenerations[slot] = this.getGeneration(slot);
                    this.frames[slot]           = value >>> FRAME_INDEX_SHIFT;
                    this.ownFrames[slot]        = image.getDrawnFrameIndex();
                }
            }
            case IMAGE_RENDER_OFFSET -> {
                SpriteImage image = this.findImage(slot);
                int drawFunction = findDrawFunction(value);

                if (image != null && drawFunction >= 0) {
                    this.drawGenerations[slot]  = this.getGeneration(slot);
                    this.drawFunctions[slot]    = drawFunction;
                    this.ownDrawFunctions[slot] = image.getModifier();
                }
            }
            default -> {
            }
        }
    }

    private @Nullable SpriteImage findImage(int slot) {
        SpriteImagePool pool = this.images.get();

        return pool == null || slot >= pool.getCapacity() || !pool.isAllocated(slot) ? null : pool.getImage(slot);
    }

    /**
     * Called at most once, when the owner of the game closes the engine game ({@link org.fogofwarlabs.sc4j.engine.game.Game#close()}): the client
     * replaced the game with another one, dropped it or closed; an engine replay player replaced the game by a restart or was closed
     * ({@link ReplayPlayer#close()}); or the creation of the game failed after the plugin was created. The plugin releases what it holds; no other
     * method is called afterwards. An owner that never closes the game, such as an engine replay player that is never closed, never calls it.
     * <p>
     * The game plugins close before the simulation plugins of the game.
     * <p>
     * Closes the work scope of the game's anims, which drops the parses that have not started and waits for a running one.
     */
    @Override
    public void close() {
        this.work.close();
    }
}
