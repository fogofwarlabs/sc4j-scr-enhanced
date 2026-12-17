package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsoleArt;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrScreenOverlay;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicStorageChanges;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicConsoleAreaStructure;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicDialogStructure;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/**
 * The classic console of one game, as a map changes it: the console dialogs and the text box moved through their rectangles, their controls moved
 * through their own rectangles or hidden through their flags, the dialog pictures a map draws, and the console transparency that decides where the
 * console and its dialogs are shown over the game screen.
 * <p>
 * The dialogs are the dialog files of {@link ClassicDialogStructure#DIALOGS} at the addresses their pointers hold. A dialog whose rectangle was
 * written is moved to its left and top; a dialog whose picture size was written shows that picture, one palette index per pixel, rows from the
 * top, at its rectangle instead of its controls: the dialog is covered ({@link ScrConsolePlacement#coverDialog}), not drawn but still hit and
 * still taking its hotkeys, and stands centered at that rectangle, where its picture is. A control whose rectangle differs from its loaded one is
 * moved to its left and top in its dialog; a control without {@link ClassicDialogStructure#VISIBLE_FLAG} is hidden. The owners of the console
 * areas ({@link ClassicConsoleAreaStructure}) show their pictures the same way once their picture sizes were written. The console transparency
 * ({@link ClassicMemory#CONSOLE_TRANSPARENCY_DATA}) holds, for every screen row, pairs of BYTE counts of skipped and shown pixels and a zero pair at
 * the row's end; once written, the console, its dialogs and the pictures are shown only at its shown pixels.
 * <p>
 * The resource icons are the GRP at the address {@link ClassicMemory#RESOURCE_ICONS} holds ({@link ClassicResourceIcons}); once written, the
 * console draws its frames instead of the installed icons.
 * <p>
 * The console settings of the game's map script ({@link ConsoleSettings}) are merged item by item: what the script set for an item wins over
 * EUD memory, and EUD memory still drives every item the script never set. The items are each dialog's visibility (a script setting wins over a
 * dialog that EUD memory covers by its picture size), each dialog's position and anchor (win over the dialog's written rectangle, except for a
 * covered dialog, which stays at its picture), each control's visibility and position (win over the control's flags and rectangle), each console
 * art file ({@link ScrConsoleArt}; a script picture is drawn over the installed file's place, and a replaced frame file of the shown graphics
 * shows the whole frame instead of the transparency-masked art, the transparency still masking the dialogs) and each resource icon (a script
 * picture wins over the frame of the GRP in memory). The dialog pictures and the transparency come from EUD memory alone; the visibility of the
 * console art and of the readouts ({@link ScrConsolePlacement.Readout}) comes from the script alone. The console is hidden while the script hides
 * every part.
 * <p>
 * The plugin observes the writes through the game's memory view and never changes the game. The observed bytes and what the map wrote are its
 * part of the game snapshot ({@link #writeSnapshot}).
 */
public final class ClassicConsoleGraphics implements ScrGamePlugin, SnapshotContributor {
    /**
     * The placement names of the dialogs of {@link ClassicDialogStructure#DIALOGS}, in their order.
     */
    public static final ScrConsolePlacement.Dialog @NotNull [] PLACED_DIALOGS = {
            ScrConsolePlacement.Dialog.COMMAND_CARD, ScrConsolePlacement.Dialog.SELECTION, ScrConsolePlacement.Dialog.RESOURCES,
            ScrConsolePlacement.Dialog.PORTRAIT, ScrConsolePlacement.Dialog.MINIMAP, ScrConsolePlacement.Dialog.MENU,
            ScrConsolePlacement.Dialog.TEXT_BOX
    };
    /**
     * The size of the picture buffer of a dialog.
     */
    public static final int PICTURE_BUFFER_SIZE = ClassicConsoleAreaStructure.PICTURE_BUFFER_SIZE;

    private static final int TOP_OFFSET = ClassicDialogStructure.RECTANGLE_OFFSET + Short.BYTES;
    private static final int HEIGHT_OFFSET = ClassicDialogStructure.PICTURE_SIZE_OFFSET + Short.BYTES;

    private static final int BYTE_SHIFT = 8;
    private static final int BYTE_MASK = 0xFF;

    private static final int TRANSPARENCY_PAIR_SIZE = 2;

    /**
     * One observed dialog or console area owner: its loaded and current bytes, the bytes of its picture buffer and what the map wrote.
     */
    private static final class ObservedDialog {
        private final ScrConsolePlacement.@Nullable Dialog dialog;
        private final @Nullable ClassicDialogStructure structure;

        private final int base;
        private final byte @NotNull [] loaded;
        private final byte @NotNull [] image;
        private final @NotNull ClassicStorageChanges imageChanges;

        private final int pictureBase;
        private final byte @NotNull [] picture;
        private final @NotNull ClassicStorageChanges pictureChanges;

        private boolean rectangleWritten;
        private boolean pictureWritten;
        private boolean controlWritten;

        ObservedDialog(ScrConsolePlacement.@Nullable Dialog dialog, @Nullable ClassicDialogStructure structure, int base, byte @NotNull [] image) {
            this.dialog    = dialog;
            this.structure = structure;

            this.base         = base;
            this.loaded       = image.clone();
            this.image        = image;
            this.imageChanges = new ClassicStorageChanges(image);

            this.pictureBase    = LittleEndianUtils.readInt32(image, ClassicDialogStructure.PICTURE_OFFSET);
            this.picture        = new byte[PICTURE_BUFFER_SIZE];
            this.pictureChanges = new ClassicStorageChanges(this.picture);

            this.rectangleWritten = false;
            this.pictureWritten   = false;
            this.controlWritten   = false;
        }

        /**
         * @return the screen column of the dialog's left edge
         */
        int getLeft() {
            return (short) LittleEndianUtils.readUnsigned16(this.image, ClassicDialogStructure.RECTANGLE_OFFSET);
        }

        /**
         * @return the screen row of the dialog's top edge
         */
        int getTop() {
            return (short) LittleEndianUtils.readUnsigned16(this.image, TOP_OFFSET);
        }
    }

    /**
     * Decodes a console transparency into a mask of the shown pixels.
     *
     * @param data  the transparency data
     * @param width the screen width in pixels
     * @param mask  the mask of one screen, rows from the top, set to the shown pixels
     */
    static void decodeTransparency(byte @NotNull [] data, int width, boolean @NotNull [] mask) {
        Arrays.fill(mask, false);

        int index = 0;

        for (int row = 0; row < mask.length / width; row++) {
            int column = 0;

            while (index + 1 < data.length) {
                int skipped = data[index] & BYTE_MASK;
                int copied = data[index + 1] & BYTE_MASK;

                index += TRANSPARENCY_PAIR_SIZE;

                if (skipped == 0 && copied == 0) {
                    break;
                }

                column += skipped;

                for (int pixel = 0; pixel < copied; pixel++, column++) {
                    if (column < width) {
                        mask[row * width + column] = true;
                    }
                }
            }
        }
    }


    private final @NotNull Supplier<@Nullable ConsoleSettings> settingsSource;
    private @Nullable ConsoleSettings settings;
    private long settingsChange;

    /**
     * Whether the game's EUD address space exists and the plugin observes it.
     */
    private boolean attached;

    private final @NotNull List<ObservedDialog> dialogs;
    private final @NotNull ScrConsolePlacement placement;

    private final byte @NotNull [] transparency;
    private @NotNull ClassicStorageChanges transparencyChanges;
    private final boolean @NotNull [] mask;

    private final byte @NotNull [] pixels;
    private final boolean @NotNull [] shown;

    private boolean written;
    private boolean transparencyWritten;
    private boolean changed;

    private final byte @NotNull [] icons;
    private @NotNull ClassicStorageChanges iconChanges;
    private int iconsBase;

    private boolean iconsWritten;
    private boolean iconsChanged;
    private @Nullable SpriteSheet iconSheet;

    /**
     * Creates a {@link ClassicConsoleGraphics} instance with the installed console.
     *
     * @param settingsSource finds the console settings of the game's map script, {@code null} while the game has none
     */
    public ClassicConsoleGraphics(@NotNull Supplier<@Nullable ConsoleSettings> settingsSource) {
        int screenPixels = ClassicMemory.SCREEN_WIDTH * ClassicMemory.SCREEN_HEIGHT;

        this.settingsSource = settingsSource;
        this.settings       = null;
        this.settingsChange = -1;

        this.attached = false;

        this.dialogs   = new ArrayList<>();
        this.placement = new ScrConsolePlacement(ClassicMemory.SCREEN_WIDTH, ClassicMemory.SCREEN_HEIGHT);

        this.transparency        = new byte[ClassicMemory.TRANSPARENCY_DATA_SIZE];
        this.transparencyChanges = new ClassicStorageChanges(this.transparency);
        this.mask                = new boolean[screenPixels];

        this.pixels = new byte[screenPixels];
        this.shown  = new boolean[screenPixels];

        this.written             = false;
        this.transparencyWritten = false;
        this.changed             = false;

        this.icons       = new byte[ClassicMemory.RESOURCE_ICONS_SIZE];
        this.iconChanges = new ClassicStorageChanges(this.icons);
        this.iconsBase   = 0;

        this.iconsWritten = false;
        this.iconsChanged = false;
        this.iconSheet    = null;
    }

    /**
     * Called when the game's EUD address space is created, on the first EUD access of the game's triggers, and again when a restore of the game
     * drops the address space and a later access or restore creates a new one; the plugin may observe writes and read memory through the view
     * from then on.
     * <p>
     * Forgets what the plugin observed of an earlier address space, then observes the dialogs, their picture buffers, the console transparency
     * and the resource icons.
     *
     * @param memory the read-only view of the address space
     */
    @Override
    public void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
        this.reset();

        this.attached = true;

        byte[] pointer = new byte[Integer.BYTES];

        for (int index = 0; index < ClassicDialogStructure.DIALOGS.size(); index++) {
            ClassicDialogStructure structure = ClassicDialogStructure.DIALOGS.get(index);

            if (memory.read(structure.getPointer(), pointer, 0, pointer.length) != pointer.length) {
                continue;
            }

            int base = LittleEndianUtils.readInt32(pointer, 0);
            byte[] image = new byte[structure.getSize()];

            if (base == 0 || memory.read(base, image, 0, image.length) != image.length) {
                continue;
            }

            this.observe(memory, new ObservedDialog(PLACED_DIALOGS[index], structure, base, image));
        }

        this.observeConsoleAreas(memory);

        memory.observeWrites(ClassicMemory.CONSOLE_TRANSPARENCY_DATA, ClassicMemory.TRANSPARENCY_DATA_SIZE, this::onTransparencyWrite);

        if (memory.read(ClassicMemory.RESOURCE_ICONS, pointer, 0, pointer.length) == pointer.length) {
            int base = LittleEndianUtils.readInt32(pointer, 0);

            if (base != 0 && memory.read(base, this.icons, 0, this.icons.length) == this.icons.length) {
                this.iconChanges = new ClassicStorageChanges(this.icons);
                this.iconsBase   = base;

                memory.observeWrites(base, this.icons.length, this::onIconWrite);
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
     * Writing reads only this part's own state and changes only the kept digests of its observed bytes ({@link ClassicStorageChanges}).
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
     * Writes whether the game's address space exists; with it, the number of observed dialogs, then per dialog its address, what the map wrote
     * of its rectangle, picture size and controls, its bytes and the bytes of its picture buffer, then whether the map wrote a dialog or the
     * transparency, whether it wrote the transparency, the transparency, whether it wrote the resource icons and the icons. Bytes that hold what
     * they held when they were first observed are written as a digest ({@link ClassicStorageChanges#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.attached);

        if (!this.attached) {
            return;
        }

        writer.writeInt(this.dialogs.size());

        for (ObservedDialog observed : this.dialogs) {
            writer.writeInt(observed.base);
            writer.writeBoolean(observed.rectangleWritten);
            writer.writeBoolean(observed.pictureWritten);
            writer.writeBoolean(observed.controlWritten);

            observed.imageChanges.writeSnapshot(writer);
            observed.pictureChanges.writeSnapshot(writer);
        }

        writer.writeBoolean(this.written);
        writer.writeBoolean(this.transparencyWritten);

        this.transparencyChanges.writeSnapshot(writer);

        writer.writeBoolean(this.iconsWritten);

        this.iconChanges.writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The game's address space must be restored first. A snapshot without an address space clears the observed dialogs.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (!reader.readBoolean()) {
            this.reset();

            return;
        }

        if (!this.attached) {
            throw Exceptions.newIOException("The state snapshot holds the console of an EUD address space the game does not have.");
        }

        reader.readLength(this.dialogs.size());

        for (ObservedDialog observed : this.dialogs) {
            int base = reader.readInt();

            if (base != observed.base) {
                throw Exceptions.newIOException("The state snapshot holds the console dialog at 0x{0} where the game has one at 0x{1}.",
                                                Integer.toHexString(base), Integer.toHexString(observed.base));
            }

            observed.rectangleWritten = reader.readBoolean();
            observed.pictureWritten   = reader.readBoolean();
            observed.controlWritten   = reader.readBoolean();

            observed.imageChanges.readSnapshot(reader);
            observed.pictureChanges.readSnapshot(reader);
        }

        this.written             = reader.readBoolean();
        this.transparencyWritten = reader.readBoolean();

        this.transparencyChanges.readSnapshot(reader);

        this.iconsWritten = reader.readBoolean();

        this.iconChanges.readSnapshot(reader);

        this.changed      = true;
        this.iconsChanged = true;
        this.iconSheet    = null;
    }

    /**
     * Forgets the observed address space: no observed dialog, transparency or resource icons and nothing the map wrote, as before the address space
     * was created.
     */
    private void reset() {
        this.attached = false;

        this.dialogs.clear();

        Arrays.fill(this.transparency, (byte) 0);

        this.transparencyChanges = new ClassicStorageChanges(this.transparency);

        this.written             = false;
        this.transparencyWritten = false;
        this.changed             = true;

        Arrays.fill(this.icons, (byte) 0);

        this.iconChanges = new ClassicStorageChanges(this.icons);
        this.iconsBase   = 0;

        this.iconsWritten = false;
        this.iconsChanged = false;
        this.iconSheet    = null;
    }

    /**
     * Observes the owners of the console areas that no observed dialog is.
     *
     * @param memory the read-only view of the address space
     */
    private void observeConsoleAreas(@NotNull ClassicMemoryView memory) {
        for (ClassicConsoleAreaStructure.Table area : ClassicConsoleAreaStructure.TABLES) {
            byte[] table = new byte[area.getSize()];

            if (memory.read(area.getAddress(), table, 0, table.length) != table.length) {
                continue;
            }

            for (int offset = 0; offset + ClassicConsoleAreaStructure.ENTRY_SIZE <= table.length; offset += ClassicConsoleAreaStructure.ENTRY_SIZE) {
                int owner = LittleEndianUtils.readInt32(table, offset + ClassicConsoleAreaStructure.OWNER_OFFSET);
                byte[] image = new byte[ClassicDialogStructure.ENTRY_SIZE];

                if (owner != 0 && !this.isObserved(owner) && memory.read(owner, image, 0, image.length) == image.length) {
                    this.observe(memory, new ObservedDialog(null, null, owner, image));
                }
            }
        }
    }

    /**
     * Finds the observed console dialog of a placement name.
     *
     * @param dialog the placement name of the dialog
     * @return the dialog, or {@code null} if it is not observed
     */
    private @Nullable ObservedDialog findObserved(ScrConsolePlacement.@NotNull Dialog dialog) {
        for (ObservedDialog observed : this.dialogs) {
            if (observed.dialog == dialog) {
                return observed;
            }
        }

        return null;
    }

    private boolean isObserved(int base) {
        for (ObservedDialog observed : this.dialogs) {
            if (observed.base == base) {
                return true;
            }
        }

        return false;
    }

    private void observe(@NotNull ClassicMemoryView memory, @NotNull ObservedDialog observed) {
        this.dialogs.add(observed);
        memory.observeWrites(observed.base, observed.image.length, (address, value) -> this.onDialogWrite(observed, address, value));

        if (observed.pictureBase != 0) {
            memory.observeWrites(observed.pictureBase, PICTURE_BUFFER_SIZE, (address, value) -> this.onPictureWrite(observed, address, value));
        }
    }

    /**
     * Finds the console settings of the game's map script, once they exist.
     *
     * @return the settings, or {@code null} while the game has no map script
     */
    private @Nullable ConsoleSettings findSettings() {
        if (this.settings == null) {
            this.settings = this.settingsSource.get();
        }

        return this.settings;
    }

    /**
     * @return {@code true} if the map script hid every console part ({@link ConsoleSettings#isConsoleVisible}), {@code false} otherwise
     */
    @Override
    public boolean isConsoleHidden() {
        ConsoleSettings current = this.findSettings();

        return current != null && !current.isConsoleVisible();
    }

    /**
     * Finds the picture the console draws instead of an installed art file of the shown race console: stretched over the installed file's place
     * and size. The console is hit where a drawn frame picture ({@link ScrConsoleArt#CONSOLE} with the SD graphics, the three pieces with the HD
     * and HD2 graphics) is not transparent. A replaced frame picture of the shown graphics is drawn whole even when a placement shows only some
     * console pixels ({@link ScrConsolePlacement#isMasked}); the placement still limits the dialogs. The same picture is returned while the art
     * is unchanged.
     * <p>
     * The picture is the one the map script set for the file.
     *
     * @param art the art file
     * @return the picture, or {@code null} for the installed file
     */
    @Override
    public @Nullable Picture findConsoleArt(@NotNull ScrConsoleArt art) {
        ConsoleSettings current = this.findSettings();

        return current == null ? null : current.getArt(art);
    }

    /**
     * Finds the picture the console draws for a resource icon instead of its installed icon and of the frame of {@link #findResourceIcons}: fitted
     * into the installed icon's box. The same picture is returned while the icon is unchanged. The icon frames are {@code 0} minerals,
     * {@code 1} to {@code 3} gas and {@code 4} to {@code 6} supply of the Zerg, Terran and Protoss.
     * <p>
     * The picture is the one the map script set for the icon.
     *
     * @param icon the resource icon frame
     * @return the picture, or {@code null} for the other icons
     */
    @Override
    public @Nullable Picture findResourceIconPicture(int icon) {
        ConsoleSettings current = this.findSettings();

        return current == null || icon < 0 || icon >= ConsoleSettings.RESOURCE_ICON_COUNT ? null : current.getResourceIcon(icon);
    }

    /**
     * Finds the resource icons the console draws instead of its installed ones: an indexed sheet whose frames the resource icon frames select,
     * {@code 0} minerals, {@code 1} to {@code 3} gas and {@code 4} to {@code 6} supply of the Zerg, Terran and Protoss. Each frame is drawn at
     * its offset in the frame box from the icon's place. The same sheet is returned while the icons are unchanged.
     * <p>
     * The sheet holds the resource icons the map wrote.
     *
     * @return the indexed sheet of the written icons, or {@code null} before the map wrote them or while they are not a GRP
     */
    @Override
    public @Nullable SpriteSheet findResourceIcons() {
        if (!this.iconsWritten) {
            return null;
        }

        if (this.iconsChanged) {
            this.iconsChanged = false;
            this.iconSheet    = ClassicResourceIcons.parse(this.icons);
        }

        return this.iconSheet;
    }

    /**
     * Finds how the plugin places the console: moved dialogs, the shown console pixels and the dialog pictures.
     * <p>
     * The placement is the map's, with the art, dialog and readout settings of its map script merged in.
     *
     * @return the placement, or {@code null} while the map wrote no dialog and no transparency and its script set no placement setting ({@link ConsoleSettings#hasPlacementSettings})
     */
    @Override
    public @Nullable ScrConsolePlacement findConsolePlacement() {
        ConsoleSettings current = this.findSettings();
        boolean scripted = current != null && current.hasPlacementSettings();

        if (!this.written && !scripted) {
            return null;
        }

        long change = current == null ? -1 : current.getChangeCount();

        if (this.changed || change != this.settingsChange) {
            this.changed        = false;
            this.settingsChange = change;

            this.update(current);
        }

        return this.placement;
    }

    /**
     * Brings the placement to the written dialogs, controls, transparency and pictures and to the script's art, dialog and readout settings:
     * the minimap size is the script's; a dialog is covered when the script did not set its visibility and EUD memory gave it a picture, and then
     * is moved to its rectangle in the centered classic screen, written or loaded, where its picture is drawn; any other dialog takes the script's
     * anchor, is hidden when the script hid it, and is else moved to the script's position, else to its written rectangle, else restored to its
     * installed place; the controls are placed the same way ({@link #placeControls}). The art is hidden while the script hides it
     * ({@link ConsoleSettings#isArtVisible}), and a readout while the script does not let it show ({@link ConsoleSettings#isReadoutVisible}).
     *
     * @param current the console settings of the map script, or {@code null} without a script
     */
    private void update(@Nullable ConsoleSettings current) {
        this.placement.setMinimapSize(current == null ? ScrConsolePlacement.MINIMAP_SIZE : current.getMinimapSize());

        for (ScrConsolePlacement.Dialog dialog : PLACED_DIALOGS) {
            ObservedDialog observed = this.findObserved(dialog);
            boolean visibilitySet = current != null && current.isDialogVisibilitySet(dialog);
            boolean covered = !visibilitySet && observed != null && observed.pictureWritten;

            // A covered dialog stands where its picture is drawn: at its rectangle in the centered classic screen.
            this.placement.setDialogAnchor(dialog, current == null || covered ? ScrConsolePlacement.Anchor.CENTER : current.getDialogAnchor(dialog));

            if (visibilitySet && !current.isDialogVisible(dialog)) {
                this.placement.hideDialog(dialog);
            } else if (!covered && current != null && current.isDialogPositionSet(dialog)) {
                this.placement.moveDialog(dialog, current.getDialogLeft(dialog), current.getDialogTop(dialog));
            } else if (observed != null && (covered || observed.rectangleWritten)) {
                this.placement.moveDialog(dialog, observed.getLeft(), observed.getTop());
            } else {
                this.placement.restoreDialog(dialog);
            }

            if (covered) {
                this.placement.coverDialog(dialog);
            } else {
                this.placement.uncoverDialog(dialog);
            }

            this.placeControls(dialog, observed, current);
        }

        if (current != null && !current.isArtVisible()) {
            this.placement.hideArt();
        } else {
            this.placement.restoreArt();
        }

        for (ScrConsolePlacement.Readout readout : ScrConsolePlacement.Readout.values()) {
            if (current != null && !current.isReadoutVisible(readout)) {
                this.placement.hideReadout(readout);
            } else {
                this.placement.restoreReadout(readout);
            }
        }

        if (this.transparencyWritten) {
            decodeTransparency(this.transparency, ClassicMemory.SCREEN_WIDTH, this.mask);

            for (int offset = 0; offset < this.mask.length; offset++) {
                this.placement.setMaskPixel(offset, this.mask[offset]);
            }
        } else {
            this.placement.restoreMask();
        }

        Arrays.fill(this.shown, false);

        for (ObservedDialog observed : this.dialogs) {
            if (observed.pictureWritten) {
                this.drawPicture(observed);
            }
        }

        ScrScreenOverlay surfaces = this.placement.getSurfaces();

        for (int offset = 0; offset < this.shown.length; offset++) {
            if (this.shown[offset]) {
                surfaces.setPixel(offset, this.pixels[offset]);
            } else {
                surfaces.hidePixel(offset);
            }
        }
    }

    /**
     * Places the controls of a dialog, the script's setting winning for each item it set. A control of written control entries without the visible
     * flag is hidden, and one whose rectangle differs from its loaded one is moved to its left and top in the dialog's written rectangle; a control
     * the script hid is hidden, and one the script placed is moved to its position; any other control keeps, or is restored to, its place in its
     * dialog.
     *
     * @param dialog   the placement name of the dialog
     * @param observed the observed dialog, or {@code null} if it is not observed
     * @param current  the console settings of the map script, or {@code null} without a script
     */
    private void placeControls(ScrConsolePlacement.@NotNull Dialog dialog, @Nullable ObservedDialog observed, @Nullable ConsoleSettings current) {
        ClassicDialogStructure structure = observed == null || !observed.controlWritten ? null : observed.structure;
        Set<Integer> placed = new HashSet<>();

        if (structure != null) {
            for (int control = 0; control < structure.getControlCount(); control++) {
                int offset = ClassicDialogStructure.getControlOffset(control);
                int id = structure.getControlId(control);
                int flags = LittleEndianUtils.readInt32(observed.image, offset + ClassicDialogStructure.FLAGS_OFFSET);
                int left = (short) LittleEndianUtils.readUnsigned16(observed.image, offset + ClassicDialogStructure.RECTANGLE_OFFSET);
                int top = (short) LittleEndianUtils.readUnsigned16(observed.image, offset + TOP_OFFSET);
                boolean moved = left != (short) LittleEndianUtils.readUnsigned16(observed.loaded, offset + ClassicDialogStructure.RECTANGLE_OFFSET) ||
                                top != (short) LittleEndianUtils.readUnsigned16(observed.loaded, offset + TOP_OFFSET);
                boolean hidden = current != null && current.isControlVisibilitySet(dialog, id)
                                 ? !current.isControlVisible(dialog, id)
                                 : (flags & ClassicDialogStructure.VISIBLE_FLAG) == 0;

                placed.add(id);

                if (hidden) {
                    this.placement.hideControl(dialog, id);
                } else if (current != null && current.isControlPositionSet(dialog, id)) {
                    this.placement.moveControl(dialog, id, current.getControlLeft(dialog, id), current.getControlTop(dialog, id));
                } else if (moved) {
                    this.placement.moveControl(dialog, id, observed.getLeft() + left, observed.getTop() + top);
                } else {
                    this.placement.restoreControl(dialog, id);
                }
            }
        }

        for (int id : current == null ? new int[0] : current.getControls(dialog)) {
            if (!placed.add(id)) {
                continue;
            }

            if (!current.isControlVisible(dialog, id)) {
                this.placement.hideControl(dialog, id);
            } else if (current.isControlPositionSet(dialog, id)) {
                this.placement.moveControl(dialog, id, current.getControlLeft(dialog, id), current.getControlTop(dialog, id));
            } else {
                this.placement.restoreControl(dialog, id);
            }
        }

        for (int id : this.placement.getPlacedControls(dialog)) {
            if (!placed.contains(id)) {
                this.placement.restoreControl(dialog, id);
            }
        }
    }

    /**
     * Draws the picture of a dialog at its rectangle into the composed pixels, where the console is shown and the pixel is not {@code 0}.
     *
     * @param observed the dialog
     */
    private void drawPicture(@NotNull ObservedDialog observed) {
        int left = observed.getLeft();
        int top = observed.getTop();
        int width = LittleEndianUtils.readUnsigned16(observed.image, ClassicDialogStructure.PICTURE_SIZE_OFFSET);
        int height = LittleEndianUtils.readUnsigned16(observed.image, HEIGHT_OFFSET);

        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                int source = row * width + column;
                int x = left + column;
                int y = top + row;

                if (source >= observed.picture.length) {
                    return;
                }

                if (observed.picture[source] != 0 && this.placement.isShown(x, y)) {
                    int offset = y * ClassicMemory.SCREEN_WIDTH + x;

                    this.pixels[offset] = observed.picture[source];
                    this.shown[offset]  = true;
                }
            }
        }
    }

    private void onDialogWrite(@NotNull ObservedDialog observed, int address, int value) {
        int offset = address - observed.base;

        observed.imageChanges.prepareWrite();

        for (int index = 0; index < Integer.BYTES; index++) {
            int byteOffset = offset + index;

            if (byteOffset < 0 || byteOffset >= observed.image.length) {
                continue;
            }

            observed.image[byteOffset] = (byte) (value >>> index * BYTE_SHIFT & BYTE_MASK);

            if (byteOffset >= ClassicDialogStructure.ENTRY_SIZE) {
                observed.controlWritten = true;
            } else if (byteOffset >= ClassicDialogStructure.RECTANGLE_OFFSET && byteOffset < ClassicDialogStructure.PICTURE_SIZE_OFFSET) {
                observed.rectangleWritten = true;
            } else if (byteOffset >= ClassicDialogStructure.PICTURE_SIZE_OFFSET && byteOffset < ClassicDialogStructure.PICTURE_OFFSET) {
                observed.pictureWritten = true;
            }
        }

        this.written = true;
        this.changed = true;
    }

    private void onPictureWrite(@NotNull ObservedDialog observed, int address, int value) {
        int offset = address - observed.pictureBase;

        observed.pictureChanges.prepareWrite();

        for (int index = 0; index < Integer.BYTES; index++) {
            if (offset + index >= 0 && offset + index < observed.picture.length) {
                observed.picture[offset + index] = (byte) (value >>> index * BYTE_SHIFT & BYTE_MASK);
            }
        }

        this.changed |= observed.pictureWritten;
    }

    private void onIconWrite(int address, int value) {
        int offset = address - this.iconsBase;

        this.iconChanges.prepareWrite();

        for (int index = 0; index < Integer.BYTES; index++) {
            if (offset + index >= 0 && offset + index < this.icons.length) {
                this.icons[offset + index] = (byte) (value >>> index * BYTE_SHIFT & BYTE_MASK);
            }
        }

        this.iconsWritten = true;
        this.iconsChanged = true;
    }

    private void onTransparencyWrite(int address, int value) {
        int offset = address - ClassicMemory.CONSOLE_TRANSPARENCY_DATA;

        this.transparencyChanges.prepareWrite();

        for (int index = 0; index < Integer.BYTES; index++) {
            if (offset + index >= 0 && offset + index < this.transparency.length) {
                this.transparency[offset + index] = (byte) (value >>> index * BYTE_SHIFT & BYTE_MASK);
            }
        }

        this.transparencyWritten = true;
        this.written             = true;
        this.changed             = true;
    }
}
