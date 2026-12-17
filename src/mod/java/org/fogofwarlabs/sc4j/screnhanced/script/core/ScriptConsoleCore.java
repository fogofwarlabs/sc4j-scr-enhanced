package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNull;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsoleArt;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ConsoleSettings;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Defines {@code core.console}: what a map script sets on the console ({@link ConsoleSettings}), which the classic console merges with what EUD
 * memory gives, the script's setting winning for each item it set. The functions run in shared and local code; shared code sets the console of
 * every machine, local code only the local one. They change no game state.
 * <p>
 * {@code setVisible(visible)} (shows or hides every console part) and {@code isVisible()} (any part shown); {@code setMinimapOnly(minimapOnly)}
 * and {@code isMinimapOnly()} (deprecated, removed in 0.4.0: only the minimap, the text box and the message lines shown, or the other parts
 * shown again);
 * {@code setDialogVisible(part, visible)} and {@code isDialogVisible(part)} for the console parts: the dialogs of
 * {@link ScrConsolePlacement.Dialog} in order, then the readouts of {@link ScrConsolePlacement.Readout} in order, then the console art
 * ({@value #ART_PART});
 * {@code setDialogPosition(dialog, x, y)} (the top left in the classic {@code 640} by {@code 480} screen) and
 * {@code setDialogAnchor(dialog, anchor)} (the interface edge the classic screen of the dialog's positions stands at, the order of
 * {@link ScrConsolePlacement.Anchor}: {@code 0} left, {@code 1} centered, {@code 2} right) for the dialogs of {@link ScrConsolePlacement.Dialog}
 * in order; {@code setMinimapSize(size)} and {@code getMinimapSize()} (the side of the drawn minimap area, {@code 1} to
 * {@value #MAXIMUM_MINIMAP_SIZE} interface units, {@value ScrConsolePlacement#MINIMAP_SIZE} installed);
 * {@code setControlVisible(dialog, control, visible)}, {@code setControlPosition(dialog, control, x, y)} (the top left in the classic screen)
 * and {@code restoreControl(dialog, control)} (forgets both; EUD memory drives the control again) for a control of a dialog by its
 * ID in the dialog's definition, a signed WORD; {@code replaceImage(image, imageId)} (the console art files of
 * {@link ScrConsoleArt} in order; {@code -1} for the installed file) and {@code setResourceIcon(icon, imageId)} (the resource icon frames,
 * {@code 0} minerals, {@code 1} to {@code 3} gas and {@code 4} to {@code 6} supply of the Zerg, Terran and Protoss; {@code -1} for the icon of
 * EUD memory or the installed one).
 * <p>
 * Local code only: {@code getDialogRectangle(dialog)}, {@code getControlRectangle(dialog, control)} and {@code getMinimapRectangle()} (the
 * minimap area, control {@value ScrConsolePlacement#MINIMAP_AREA_CONTROL} of the minimap dialog) return the rectangle the client last drew,
 * {@code [x, y, width, height]} in interface units ({@link LocalDisplay#findDialogRectangle}), or {@code null} for a hidden or not yet drawn
 * dialog or control.
 */
final class ScriptConsoleCore {
    private static final @NotNull ScrConsolePlacement.Dialog @NotNull [] DIALOGS = ScrConsolePlacement.Dialog.values();
    private static final @NotNull ScrConsolePlacement.Readout @NotNull [] READOUTS = ScrConsolePlacement.Readout.values();
    private static final @NotNull ScrConsolePlacement.Anchor @NotNull [] ANCHORS = ScrConsolePlacement.Anchor.values();
    private static final @NotNull ScrConsoleArt @NotNull [] ARTS = ScrConsoleArt.values();

    /**
     * The largest side of the minimap area, the interface height.
     */
    private static final int MAXIMUM_MINIMAP_SIZE = LocalDisplay.CLASSIC_HEIGHT;
    private static final int RECTANGLE_VALUES = 4;
    /**
     * The console part ID of the console art, after the dialogs and the readouts.
     */
    private static final int ART_PART = 10;

    private final @NotNull ScriptGame scriptGame;
    private final @NotNull ConsoleSettings settings;
    private final @NotNull ScriptGraphicsCore graphicsCore;

    /**
     * Creates a {@link ScriptConsoleCore} instance.
     *
     * @param scriptGame   the game binding, whose local display gives the drawn rectangles
     * @param settings     the console settings of the script
     * @param graphicsCore the resource functions, which read image handles
     */
    ScriptConsoleCore(@NotNull ScriptGame scriptGame, @NotNull ConsoleSettings settings, @NotNull ScriptGraphicsCore graphicsCore) {
        this.scriptGame   = scriptGame;
        this.settings     = settings;
        this.graphicsCore = graphicsCore;
    }

    /**
     * Defines the functions of {@code core.console}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("setVisible", 1, call -> {
            this.settings.setConsoleVisible(call.getBoolean(0));

            return null;
        });
        namespace.define("isVisible", 0, call -> this.settings.isConsoleVisible());
        namespace.define("setMinimapOnly", 1, call -> {
            this.settings.setMinimapOnly(call.getBoolean(0));

            return null;
        });
        namespace.define("isMinimapOnly", 0, call -> this.settings.isMinimapOnly());
        namespace.define("setDialogVisible", 2, call -> {
            int part = readPart(call);
            boolean visible = call.getBoolean(1);

            if (part < DIALOGS.length) {
                this.settings.setDialogVisible(DIALOGS[part], visible);
            } else if (part < ART_PART) {
                this.settings.setReadoutVisible(READOUTS[part - DIALOGS.length], visible);
            } else {
                this.settings.setArtVisible(visible);
            }

            return null;
        });
        namespace.define("isDialogVisible", 1, call -> {
            int part = readPart(call);

            if (part < DIALOGS.length) {
                return this.settings.isDialogVisible(DIALOGS[part]);
            }

            return part < ART_PART ? this.settings.isReadoutVisible(READOUTS[part - DIALOGS.length]) : this.settings.isArtVisible();
        });
        namespace.define("setDialogPosition", 3, call -> {
            this.settings.setDialogPosition(readDialog(call), call.getInt(1), call.getInt(2));

            return null;
        });
        namespace.define("setDialogAnchor", 2, call -> {
            int anchor = ScriptCoreUtils.requireId("console anchor", call.getInt(1), ANCHORS.length);

            this.settings.setDialogAnchor(readDialog(call), ANCHORS[anchor]);

            return null;
        });
        namespace.define("setMinimapSize", 1, call -> {
            int size = call.getInt(0);

            if (size < 1 || size > MAXIMUM_MINIMAP_SIZE) {
                throw ScriptCoreException.newRangeError("The minimap size {0} is not from 1 to {1}.", size, MAXIMUM_MINIMAP_SIZE);
            }

            this.settings.setMinimapSize(size);

            return null;
        });
        namespace.define("getMinimapSize", 0, call -> (double) this.settings.getMinimapSize());
        namespace.define("getDialogRectangle", 1, call -> {
            this.scriptGame.checkLocal();

            float[] rectangle = new float[RECTANGLE_VALUES];

            if (!this.getLocalDisplay().findDialogRectangle(readDialog(call), rectangle)) {
                return ScriptNull.INSTANCE;
            }

            return createRectangle(rectangle);
        });
        namespace.define("getControlRectangle", 2, call -> {
            this.scriptGame.checkLocal();

            float[] rectangle = new float[RECTANGLE_VALUES];

            if (!this.getLocalDisplay().findControlRectangle(readDialog(call), readControl(call), rectangle)) {
                return ScriptNull.INSTANCE;
            }

            return createRectangle(rectangle);
        });
        namespace.define("getMinimapRectangle", 0, call -> {
            this.scriptGame.checkLocal();

            float[] rectangle = new float[RECTANGLE_VALUES];
            ScrConsolePlacement.Dialog minimap = ScrConsolePlacement.Dialog.MINIMAP;

            if (!this.getLocalDisplay().findControlRectangle(minimap, ScrConsolePlacement.MINIMAP_AREA_CONTROL, rectangle)) {
                return ScriptNull.INSTANCE;
            }

            return createRectangle(rectangle);
        });
        namespace.define("setControlVisible", 3, call -> {
            this.settings.setControlVisible(readDialog(call), readControl(call), call.getBoolean(2));

            return null;
        });
        namespace.define("setControlPosition", 4, call -> {
            this.settings.setControlPosition(readDialog(call), readControl(call), call.getInt(2), call.getInt(3));

            return null;
        });
        namespace.define("restoreControl", 2, call -> {
            this.settings.restoreControl(readDialog(call), readControl(call));

            return null;
        });
        namespace.define("replaceImage", 2, call -> {
            int art = ScriptCoreUtils.requireId("console image", call.getInt(0), ARTS.length);

            this.settings.setArt(ARTS[art], this.graphicsCore.readOptionalPicture(call, 1));

            return null;
        });
        namespace.define("setResourceIcon", 2, call -> {
            int icon = ScriptCoreUtils.requireId("resource icon", call.getInt(0), ConsoleSettings.RESOURCE_ICON_COUNT);

            this.settings.setResourceIcon(icon, this.graphicsCore.readOptionalPicture(call, 1));

            return null;
        });
    }

    private static @NotNull List<Double> createRectangle(float @NotNull [] rectangle) {
        List<Double> values = new ArrayList<>(rectangle.length);

        for (float value : rectangle) {
            values.add((double) value);
        }

        return values;
    }

    private @NotNull LocalDisplay getLocalDisplay() {
        return this.scriptGame.getGame().getInterfaceLink().getLocalDisplay();
    }

    private static ScrConsolePlacement.@NotNull Dialog readDialog(@NotNull ScriptCall call) throws ScriptException {
        return DIALOGS[ScriptCoreUtils.requireId("console dialog", call.getInt(0), DIALOGS.length)];
    }

    /**
     * Reads the console part of the first argument: a dialog of {@link ScrConsolePlacement.Dialog} by its ordinal, a readout of
     * {@link ScrConsolePlacement.Readout} by its ordinal after the dialogs, or the console art ({@value #ART_PART}).
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument names no console part
     */
    private static int readPart(@NotNull ScriptCall call) throws ScriptException {
        return ScriptCoreUtils.requireId("console control", call.getInt(0), ART_PART + 1);
    }

    /**
     * Reads the control ID of the second argument.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is outside the signed WORD of a control ID
     */
    private static int readControl(@NotNull ScriptCall call) throws ScriptException {
        int control = call.getInt(1);

        if (control < Short.MIN_VALUE || control > Short.MAX_VALUE) {
            throw ScriptCoreException.newRangeError("The control identifier {0} is not from {1} to {2}.",
                                                    control, Short.MIN_VALUE, Short.MAX_VALUE);
        }

        return control;
    }
}
