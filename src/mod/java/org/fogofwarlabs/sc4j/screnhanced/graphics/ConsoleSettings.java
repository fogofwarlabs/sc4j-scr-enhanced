package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsoleArt;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a map script sets on the console: the visibility of each console part, the console art, the console dialogs
 * ({@link ScrConsolePlacement.Dialog}) and the console readouts ({@link ScrConsolePlacement.Readout}); the top-left corner of each console dialog
 * and of the controls of a dialog in the classic screen, the interface edge the classic screen of a dialog stands at
 * ({@link ScrConsolePlacement.Anchor}), the size of the minimap area, the pictures drawn instead of the console art files ({@link ScrConsoleArt})
 * and the pictures of the resource icons. The console is shown while any part is shown ({@link #isConsoleVisible}). An item the script never set,
 * or restored, is unset: the classic console ({@link ClassicConsoleGraphics}) shows what EUD memory gives for it. An item the script set wins
 * over EUD memory. The change count grows with every change.
 */
public final class ConsoleSettings {
    /**
     * The number of resource icon frames: minerals, then the gas and the supply of the Zerg, Terran and Protoss.
     */
    public static final int RESOURCE_ICON_COUNT = 7;

    private static final int DIALOG_COUNT = ScrConsolePlacement.Dialog.values().length;
    private static final int READOUT_COUNT = ScrConsolePlacement.Readout.values().length;
    private static final int ART_COUNT = ScrConsoleArt.values().length;

    /**
     * What the script set on one control: its visibility, its top-left corner, or both.
     */
    private static final class ControlSetting {
        private boolean visibilitySet;
        private boolean visible;

        private boolean positionSet;
        private int left;
        private int top;

        /**
         * Creates a {@link ControlSetting} instance with nothing set.
         */
        private ControlSetting() {
            this.visibilitySet = false;
            this.visible       = false;

            this.positionSet = false;
            this.left        = 0;
            this.top         = 0;
        }
    }

    private static boolean isMinimapOnlyPart(ScrConsolePlacement.@NotNull Dialog dialog) {
        return dialog == ScrConsolePlacement.Dialog.MINIMAP || dialog == ScrConsolePlacement.Dialog.TEXT_BOX;
    }

    /**
     * Reads an enum ordinal below a count.
     *
     * @param reader the reader of the snapshot
     * @param count  the number of enum constants
     * @return the ordinal
     * @throws IOException if the snapshot ends early or the ordinal is not below the count
     */
    private static int readOrdinal(@NotNull StateSnapshotReader reader, int count) throws IOException {
        int ordinal = reader.readInt();

        if (ordinal < 0 || ordinal >= count) {
            throw Exceptions.newIOException("The state snapshot holds the console value {0}, out of 0..{1}.", ordinal, count - 1);
        }

        return ordinal;
    }


    private boolean artVisible;

    private final boolean @NotNull [] visibilitySet;
    private final boolean @NotNull [] visible;

    private final boolean @NotNull [] positionSet;
    private final int @NotNull [] lefts;
    private final int @NotNull [] tops;
    private final ScrConsolePlacement.@NotNull Anchor @NotNull [] anchors;

    private final @NotNull Map<ScrConsolePlacement.Dialog, Map<Integer, ControlSetting>> controls;

    private int minimapSize;

    private final boolean @NotNull [] readoutVisibilitySet;
    private final boolean @NotNull [] readoutVisible;

    private final @Nullable Picture @NotNull [] arts;
    private final @Nullable Picture @NotNull [] resourceIcons;

    private long changeCount;

    /**
     * Creates a {@link ConsoleSettings} instance with the console art shown and nothing else set.
     */
    public ConsoleSettings() {
        this.artVisible = true;

        this.visibilitySet = new boolean[DIALOG_COUNT];
        this.visible       = new boolean[DIALOG_COUNT];

        this.positionSet = new boolean[DIALOG_COUNT];
        this.lefts       = new int[DIALOG_COUNT];
        this.tops        = new int[DIALOG_COUNT];
        this.anchors     = new ScrConsolePlacement.Anchor[DIALOG_COUNT];

        this.controls = new EnumMap<>(ScrConsolePlacement.Dialog.class);

        this.minimapSize = ScrConsolePlacement.MINIMAP_SIZE;

        this.readoutVisibilitySet = new boolean[READOUT_COUNT];
        this.readoutVisible       = new boolean[READOUT_COUNT];

        this.arts          = new Picture[ART_COUNT];
        this.resourceIcons = new Picture[RESOURCE_ICON_COUNT];

        this.changeCount = 0;

        Arrays.fill(this.anchors, ScrConsolePlacement.Anchor.CENTER);
    }

    /**
     * @return the number of changes so far
     */
    public long getChangeCount() {
        return this.changeCount;
    }

    /**
     * @return {@code true} if the art, a dialog or a readout is shown ({@link #isDialogVisible}, {@link #isReadoutVisible}), {@code false} otherwise
     */
    public boolean isConsoleVisible() {
        if (this.artVisible) {
            return true;
        }

        for (int index = 0; index < DIALOG_COUNT; index++) {
            if (!this.visibilitySet[index] || this.visible[index]) {
                return true;
            }
        }

        for (int index = 0; index < READOUT_COUNT; index++) {
            if (!this.readoutVisibilitySet[index] || this.readoutVisible[index]) {
                return true;
            }
        }

        return false;
    }

    /**
     * Shows or hides every console part: the art, every dialog and every readout.
     *
     * @param consoleVisible whether every part is shown
     */
    public void setConsoleVisible(boolean consoleVisible) {
        this.setArtVisible(consoleVisible);

        for (ScrConsolePlacement.Dialog dialog : ScrConsolePlacement.Dialog.values()) {
            this.setDialogVisible(dialog, consoleVisible);
        }

        for (ScrConsolePlacement.Readout readout : ScrConsolePlacement.Readout.values()) {
            this.setReadoutVisible(readout, consoleVisible);
        }
    }

    /**
     * Tells whether the console shows only the minimap: the art and every part but the minimap, the text box and the message lines are hidden,
     * and those three are shown. The shorthand of the script's deprecated {@code isMinimapOnly}, removed in 0.4.0.
     *
     * @return {@code true} if the console shows only the minimap, {@code false} otherwise
     */
    public boolean isMinimapOnly() {
        if (this.artVisible) {
            return false;
        }

        for (ScrConsolePlacement.Dialog dialog : ScrConsolePlacement.Dialog.values()) {
            if (this.isDialogVisible(dialog) != isMinimapOnlyPart(dialog)) {
                return false;
            }
        }

        for (ScrConsolePlacement.Readout readout : ScrConsolePlacement.Readout.values()) {
            if (this.isReadoutVisible(readout) != (readout == ScrConsolePlacement.Readout.MESSAGES)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Shows the minimap, the text box and the message lines and hides the art and every other part, or shows those other parts again. The
     * shorthand of the script's deprecated {@code setMinimapOnly}, removed in 0.4.0.
     *
     * @param minimapOnly {@code true} to show only the three parts, {@code false} to show the other parts again
     */
    public void setMinimapOnly(boolean minimapOnly) {
        this.setArtVisible(!minimapOnly);

        for (ScrConsolePlacement.Dialog dialog : ScrConsolePlacement.Dialog.values()) {
            if (!isMinimapOnlyPart(dialog)) {
                this.setDialogVisible(dialog, !minimapOnly);
            } else if (minimapOnly) {
                this.setDialogVisible(dialog, true);
            }
        }

        for (ScrConsolePlacement.Readout readout : ScrConsolePlacement.Readout.values()) {
            if (readout != ScrConsolePlacement.Readout.MESSAGES) {
                this.setReadoutVisible(readout, !minimapOnly);
            } else if (minimapOnly) {
                this.setReadoutVisible(readout, true);
            }
        }
    }

    /**
     * @return {@code true} if the console art is shown, {@code false} if the script hid it
     */
    public boolean isArtVisible() {
        return this.artVisible;
    }

    /**
     * Sets whether the console art is shown: hidden art is neither drawn nor hit, and the play view takes the whole game screen height.
     *
     * @param artVisible whether the console art is shown
     */
    public void setArtVisible(boolean artVisible) {
        if (this.artVisible != artVisible) {
            this.artVisible = artVisible;
            this.changeCount++;
        }
    }

    /**
     * @return {@code true} if the script hid the art or set the minimap size or a dialog, control or readout setting, {@code false} otherwise
     */
    public boolean hasPlacementSettings() {
        if (!this.artVisible || this.minimapSize != ScrConsolePlacement.MINIMAP_SIZE) {
            return true;
        }

        for (int index = 0; index < DIALOG_COUNT; index++) {
            if (this.visibilitySet[index] || this.positionSet[index] || this.anchors[index] != ScrConsolePlacement.Anchor.CENTER) {
                return true;
            }
        }

        for (Map<Integer, ControlSetting> settings : this.controls.values()) {
            if (!settings.isEmpty()) {
                return true;
            }
        }

        for (boolean set : this.readoutVisibilitySet) {
            if (set) {
                return true;
            }
        }

        return false;
    }

    /**
     * @param dialog the dialog
     * @return {@code true} if the script set whether the dialog is shown, {@code false} otherwise
     */
    public boolean isDialogVisibilitySet(ScrConsolePlacement.@NotNull Dialog dialog) {
        return this.visibilitySet[dialog.ordinal()];
    }

    /**
     * @param dialog the dialog
     * @return {@code true} if the script showed the dialog or never set it, {@code false} if it hid it
     */
    public boolean isDialogVisible(ScrConsolePlacement.@NotNull Dialog dialog) {
        return !this.visibilitySet[dialog.ordinal()] || this.visible[dialog.ordinal()];
    }

    /**
     * Sets whether a dialog is shown.
     *
     * @param dialog  the dialog
     * @param visible whether the dialog is shown
     */
    public void setDialogVisible(ScrConsolePlacement.@NotNull Dialog dialog, boolean visible) {
        int index = dialog.ordinal();

        if (!this.visibilitySet[index] || this.visible[index] != visible) {
            this.visibilitySet[index] = true;
            this.visible[index]       = visible;
            this.changeCount++;
        }
    }

    /**
     * @param dialog the dialog
     * @return the interface edge the classic screen of the dialog's positions stands at, {@link ScrConsolePlacement.Anchor#CENTER} by default
     */
    public ScrConsolePlacement.@NotNull Anchor getDialogAnchor(ScrConsolePlacement.@NotNull Dialog dialog) {
        return this.anchors[dialog.ordinal()];
    }

    /**
     * Sets the interface edge the classic screen of a dialog's positions, and those of its controls, stands at.
     *
     * @param dialog the dialog
     * @param anchor the anchor
     */
    public void setDialogAnchor(ScrConsolePlacement.@NotNull Dialog dialog, ScrConsolePlacement.@NotNull Anchor anchor) {
        if (this.anchors[dialog.ordinal()] != anchor) {
            this.anchors[dialog.ordinal()] = anchor;
            this.changeCount++;
        }
    }

    /**
     * @return the side of the drawn minimap area in interface units, {@link ScrConsolePlacement#MINIMAP_SIZE} by default
     */
    public int getMinimapSize() {
        return this.minimapSize;
    }

    /**
     * Sets the side of the drawn minimap area.
     *
     * @param minimapSize the side in interface units, positive
     */
    public void setMinimapSize(int minimapSize) {
        if (this.minimapSize != minimapSize) {
            this.minimapSize = minimapSize;
            this.changeCount++;
        }
    }

    /**
     * @param dialog the dialog
     * @return {@code true} if the script set the dialog's position, {@code false} otherwise
     */
    public boolean isDialogPositionSet(ScrConsolePlacement.@NotNull Dialog dialog) {
        return this.positionSet[dialog.ordinal()];
    }

    /**
     * @param dialog the dialog
     * @return the classic screen column of the dialog's left edge the script set, {@code 0} if it set none
     */
    public int getDialogLeft(ScrConsolePlacement.@NotNull Dialog dialog) {
        return this.lefts[dialog.ordinal()];
    }

    /**
     * @param dialog the dialog
     * @return the classic screen row of the dialog's top edge the script set, {@code 0} if it set none
     */
    public int getDialogTop(ScrConsolePlacement.@NotNull Dialog dialog) {
        return this.tops[dialog.ordinal()];
    }

    /**
     * Sets the top-left corner of a dialog in the classic screen.
     *
     * @param dialog the dialog
     * @param left   the screen column of its left edge
     * @param top    the screen row of its top edge
     */
    public void setDialogPosition(ScrConsolePlacement.@NotNull Dialog dialog, int left, int top) {
        int index = dialog.ordinal();

        if (!this.positionSet[index] || this.lefts[index] != left || this.tops[index] != top) {
            this.positionSet[index] = true;
            this.lefts[index]       = left;
            this.tops[index]        = top;
            this.changeCount++;
        }
    }

    /**
     * @param dialog the dialog
     * @return the IDs of the dialog's controls the script set something on, in the order it first set them
     */
    public int @NotNull [] getControls(ScrConsolePlacement.@NotNull Dialog dialog) {
        return this.controls.getOrDefault(dialog, Map.of()).keySet().stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     * @return {@code true} if the script set whether the control is shown, {@code false} otherwise
     */
    public boolean isControlVisibilitySet(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        ControlSetting setting = this.findControl(dialog, control);

        return setting != null && setting.visibilitySet;
    }

    /**
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     * @return {@code true} if the script showed the control or never set it, {@code false} if it hid it
     */
    public boolean isControlVisible(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        ControlSetting setting = this.findControl(dialog, control);

        return setting == null || !setting.visibilitySet || setting.visible;
    }

    /**
     * Sets whether a control of a dialog is shown.
     *
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     * @param visible whether the control is shown
     */
    public void setControlVisible(ScrConsolePlacement.@NotNull Dialog dialog, int control, boolean visible) {
        ControlSetting setting = this.placeControl(dialog, control);

        if (!setting.visibilitySet || setting.visible != visible) {
            setting.visibilitySet = true;
            setting.visible       = visible;
            this.changeCount++;
        }
    }

    /**
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     * @return {@code true} if the script set the control's position, {@code false} otherwise
     */
    public boolean isControlPositionSet(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        ControlSetting setting = this.findControl(dialog, control);

        return setting != null && setting.positionSet;
    }

    /**
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     * @return the classic screen column of the control's left edge the script set, {@code 0} if it set none
     */
    public int getControlLeft(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        ControlSetting setting = this.findControl(dialog, control);

        return setting == null ? 0 : setting.left;
    }

    /**
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     * @return the classic screen row of the control's top edge the script set, {@code 0} if it set none
     */
    public int getControlTop(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        ControlSetting setting = this.findControl(dialog, control);

        return setting == null ? 0 : setting.top;
    }

    /**
     * Sets the top-left corner of a control of a dialog in the classic screen.
     *
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     * @param left    the screen column of its left edge
     * @param top     the screen row of its top edge
     */
    public void setControlPosition(ScrConsolePlacement.@NotNull Dialog dialog, int control, int left, int top) {
        ControlSetting setting = this.placeControl(dialog, control);

        if (!setting.positionSet || setting.left != left || setting.top != top) {
            setting.positionSet = true;
            setting.left        = left;
            setting.top         = top;
            this.changeCount++;
        }
    }

    /**
     * Forgets what the script set on a control of a dialog: EUD memory drives the control again, or it keeps its place in its dialog.
     *
     * @param dialog  the dialog
     * @param control the control ID in the dialog's definition
     */
    public void restoreControl(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        Map<Integer, ControlSetting> settings = this.controls.get(dialog);

        if (settings != null && settings.remove(control) != null) {
            this.changeCount++;
        }
    }

    private @Nullable ControlSetting findControl(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        return this.controls.getOrDefault(dialog, Map.of()).get(control);
    }

    private @NotNull ControlSetting placeControl(ScrConsolePlacement.@NotNull Dialog dialog, int control) {
        return this.controls.computeIfAbsent(dialog, key -> new LinkedHashMap<>()).computeIfAbsent(control, id -> new ControlSetting());
    }

    /**
     * @param readout the readout
     * @return {@code true} if the script set whether the readout is shown, {@code false} otherwise
     */
    public boolean isReadoutVisibilitySet(ScrConsolePlacement.@NotNull Readout readout) {
        return this.readoutVisibilitySet[readout.ordinal()];
    }

    /**
     * Tells whether the script lets a readout show: a shown readout is drawn as the client shows it, by the user's option where one turns it
     * on, and a hidden one is not drawn.
     *
     * @param readout the readout
     * @return {@code true} if the script showed the readout or never set it, {@code false} if it hid it
     */
    public boolean isReadoutVisible(ScrConsolePlacement.@NotNull Readout readout) {
        return !this.readoutVisibilitySet[readout.ordinal()] || this.readoutVisible[readout.ordinal()];
    }

    /**
     * Sets whether a readout is shown.
     *
     * @param readout the readout
     * @param visible whether the readout is shown
     */
    public void setReadoutVisible(ScrConsolePlacement.@NotNull Readout readout, boolean visible) {
        int index = readout.ordinal();

        if (!this.readoutVisibilitySet[index] || this.readoutVisible[index] != visible) {
            this.readoutVisibilitySet[index] = true;
            this.readoutVisible[index]       = visible;
            this.changeCount++;
        }
    }

    /**
     * @param art the console art file
     * @return the picture drawn instead of the file, or {@code null} for the installed file
     */
    public @Nullable Picture getArt(@NotNull ScrConsoleArt art) {
        return this.arts[art.ordinal()];
    }

    /**
     * Sets the picture drawn instead of a console art file.
     *
     * @param art     the console art file
     * @param picture the picture, or {@code null} for the installed file
     */
    public void setArt(@NotNull ScrConsoleArt art, @Nullable Picture picture) {
        if (this.arts[art.ordinal()] != picture) {
            this.arts[art.ordinal()] = picture;
            this.changeCount++;
        }
    }

    /**
     * @param icon the resource icon frame, below {@link #RESOURCE_ICON_COUNT}
     * @return the picture drawn for the icon, or {@code null} for the icon of EUD memory or the installed icon
     * @throws IndexOutOfBoundsException if the frame is not a resource icon frame
     */
    public @Nullable Picture getResourceIcon(int icon) {
        return this.resourceIcons[icon];
    }

    /**
     * Sets the picture drawn for a resource icon.
     *
     * @param icon    the resource icon frame, below {@link #RESOURCE_ICON_COUNT}
     * @param picture the picture, or {@code null} for the icon of EUD memory or the installed icon
     * @throws IndexOutOfBoundsException if the frame is not a resource icon frame
     */
    public void setResourceIcon(int icon, @Nullable Picture picture) {
        if (this.resourceIcons[icon] != picture) {
            this.resourceIcons[icon] = picture;
            this.changeCount++;
        }
    }


    /**
     * Writes the settings into a state snapshot: the visibility of the art, the visibility, position and anchor of each dialog, the settings of
     * the controls in the order the script first set them, the minimap size, the visibility of each readout, and the art and resource icon
     * pictures as references ({@link ReplacementReferences}). The change count is not written.
     *
     * @param writer     the writer of the snapshot
     * @param references the references of the objects the settings refer to
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer, @NotNull ReplacementReferences references) {
        writer.writeBoolean(this.artVisible);

        writer.writeBooleans(this.visibilitySet);
        writer.writeBooleans(this.visible);

        writer.writeBooleans(this.positionSet);
        writer.writeInts(this.lefts);
        writer.writeInts(this.tops);

        for (ScrConsolePlacement.Anchor anchor : this.anchors) {
            writer.writeInt(anchor.ordinal());
        }

        writer.writeInt(this.controls.size());

        for (Map.Entry<ScrConsolePlacement.Dialog, Map<Integer, ControlSetting>> dialog : this.controls.entrySet()) {
            writer.writeInt(dialog.getKey().ordinal());
            writer.writeInt(dialog.getValue().size());

            for (Map.Entry<Integer, ControlSetting> control : dialog.getValue().entrySet()) {
                ControlSetting setting = control.getValue();

                writer.writeInt(control.getKey());
                writer.writeBoolean(setting.visibilitySet);
                writer.writeBoolean(setting.visible);
                writer.writeBoolean(setting.positionSet);
                writer.writeInt(setting.left);
                writer.writeInt(setting.top);
            }
        }

        writer.writeInt(this.minimapSize);

        writer.writeBooleans(this.readoutVisibilitySet);
        writer.writeBooleans(this.readoutVisible);

        for (Picture art : this.arts) {
            references.write(writer, art);
        }

        for (Picture icon : this.resourceIcons) {
            references.write(writer, icon);
        }
    }

    /**
     * Reads the settings back from a state snapshot that {@link #writeSnapshot} wrote, replacing the current ones; the change count grows.
     *
     * @param reader     the reader of the snapshot
     * @param references the references of the objects the settings refer to, of the kind the writer used
     * @throws IOException if the snapshot ends early or holds values or references that do not fit the settings
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader, @NotNull ReplacementReferences references) throws IOException {
        ScrConsolePlacement.Anchor[] anchorValues = ScrConsolePlacement.Anchor.values();
        ScrConsolePlacement.Dialog[] dialogValues = ScrConsolePlacement.Dialog.values();

        this.artVisible = reader.readBoolean();

        reader.readBooleans(this.visibilitySet);
        reader.readBooleans(this.visible);

        reader.readBooleans(this.positionSet);
        reader.readInts(this.lefts);
        reader.readInts(this.tops);

        for (int index = 0; index < this.anchors.length; index++) {
            this.anchors[index] = anchorValues[readOrdinal(reader, anchorValues.length)];
        }

        this.controls.clear();

        int dialogCount = reader.readCount(Integer.BYTES);

        for (int dialogIndex = 0; dialogIndex < dialogCount; dialogIndex++) {
            Map<Integer, ControlSetting> settings = new LinkedHashMap<>();
            ScrConsolePlacement.Dialog dialog = dialogValues[readOrdinal(reader, dialogValues.length)];
            int controlCount = reader.readCount(Integer.BYTES);

            for (int controlIndex = 0; controlIndex < controlCount; controlIndex++) {
                int control = reader.readInt();
                ControlSetting setting = new ControlSetting();

                setting.visibilitySet = reader.readBoolean();
                setting.visible       = reader.readBoolean();
                setting.positionSet   = reader.readBoolean();
                setting.left          = reader.readInt();
                setting.top           = reader.readInt();

                settings.put(control, setting);
            }

            this.controls.put(dialog, settings);
        }

        this.minimapSize = reader.readInt();

        reader.readBooleans(this.readoutVisibilitySet);
        reader.readBooleans(this.readoutVisible);

        for (int index = 0; index < this.arts.length; index++) {
            this.arts[index] = references.read(reader, Picture.class);
        }

        for (int index = 0; index < this.resourceIcons.length; index++) {
            this.resourceIcons[index] = references.read(reader, Picture.class);
        }

        this.changeCount++;
    }
}
