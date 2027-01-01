package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.type.constant.ButtonSetIds;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraZoom;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrLocalClient;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrPauseRequester;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostButtonSets;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.presentation.ScrButtonStates;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptButtonPress;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptInputKind;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptLocalInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines {@code core.local}: what only the local machine knows, which differs from machine to machine. Every function throws a {@code TypeError}
 * outside local code ({@link ScriptGame#checkLocal()}).
 * <p>
 * {@code getPlayer()} (the slot id of the local player, {@code -1} in a replay and for an observer), {@code isReplay()}, {@code isChatOpen()}
 * (the chat box is open), {@code isViewKnown()} (the client supplied the screen and pointer positions), {@code getScreenX()} and
 * {@code getScreenY()} (the map position of the screen's top left), {@code getMouseX()} and {@code getMouseY()} (the map position under the
 * pointer: the screen position plus the pointer's screen position), {@code isPointerKnown()}, {@code getPointerX()} and {@code getPointerY()}
 * (the pointer in interface units, the units of {@code core.screen}, at any interface size and camera zoom; {@code 0} while unknown,
 * {@link LocalDisplay#setPointer}), and {@code getSelection()} (the ids of the live units of the local interface's selection, up to its first
 * empty slot). {@code setScreenPosition(x, y)} moves the local screen's top left at once, as the camera move of Center View does
 * ({@link LocalView#moveScreen}), and returns {@code false} while the view or its display geometry is unknown; it changes no game state. While
 * the local code's effects are held back ({@link ScriptGame#isEffectsHeldBack()}) it moves nothing and returns whether the view is known.
 * <p>
 * The camera zoom of the client that shows the game ({@link ScrCameraZoom}), relative to the native scale: {@code isZoomKnown()} (the client
 * shows the game in a game view that has a size), {@code getZoom()}, {@code getMinimumZoom()} and {@code getMaximumZoom()} ({@code 0} while
 * unknown), and {@code setZoom(zoom, duration)}, which zooms about the middle of the game screen within the limits, at once for a duration
 * of {@code 0} and eased over the duration in milliseconds otherwise, and returns {@code false} while the zoom is unknown; it changes no
 * game state. A zoom that is not positive or a negative duration throws a {@code RangeError}. The camera lock of the zoom does not block it,
 * and the player's own zoom stops an eased zoom. While the local code's effects are held back it zooms nothing and returns whether the zoom
 * is known.
 * <p>
 * The camera lock: {@code setCameraInputEnabled(input, enabled)} lets a kind of the local player's camera input move the camera or blocks it,
 * and {@code isCameraInputEnabled(input)} returns whether it may, by the ids of {@link ScrCameraInput} ({@code 0} the edge scroll, {@code 1} the key
 * scroll, {@code 2} the minimap, {@code 3} the camera hotkeys, {@code 4} the zoom). Every input starts enabled, and a blocked input stays
 * blocked after the script stops ({@link ScriptGame#isCameraInputBlocked}).
 * <p>
 * The pause switches: {@code setKeyInputWhilePaused(enabled)} lets key presses reach the local input hooks while the triggers pause the game
 * (the Pause Game action), {@code false} at the start ({@link ScriptGame#isKeyInputWhilePaused}); {@code setPointerRecentredAtResume(enabled)}
 * lets the pointer move to the middle of the game screen when the triggers resume the game or keeps it where it is, {@code true} at the start
 * ({@link ScriptGame#isPointerRecentredAtResume}). {@code isKeyInputWhilePaused()} and {@code isPointerRecentredAtResume()} read them; both stay
 * as last set after the script stops.
 * <p>
 * {@code getInputEvents()} returns a new array of the records of the local inputs that reached the {@code localInput} entry point before the
 * current local frame ({@link #startLocalFrame()}), read-only after that call ({@link #createInputRecord}).
 * <p>
 * The local command card: {@code getButtonState(conditionValue)} and {@code setButtonState(conditionValue, state)} (the state the {@code Script}
 * button condition gives for its condition value, the native condition results {@code 1} enabled, {@code 0} hidden and {@code -1} disabled; every
 * state starts hidden, the native zero value), {@code getDisplayedButtonSet()} (the set the card shows, {@code 0xE4} for none) and
 * {@code changeButtons(set)} (the card shows the set at its next refresh, as the Change Buttons action does, until the selection changes; nothing
 * while the local code's effects are held back).
 * <p>
 * The pause of the game menu: {@code requestPause()} and {@code requestResume()} send the local player's Pause and Resume commands
 * ({@link ScrPauseRequester}), which run in a later turn on every machine; a network pause takes one of the player's pauses left. They do nothing in
 * a replay and while the local code's effects are held back; the pause does nothing while the game is paused, the resume nothing while it runs.
 */
final class ScriptLocalCore {
    /**
     * The kinds of the local player's camera input by their ids.
     */
    private static final @NotNull ScrCameraInput @NotNull [] CAMERA_INPUTS = ScrCameraInput.values();

    /**
     * Creates the record of a local input: its {@code kind} (the ordinal of {@link ScriptInputKind}); for a key {@code key}, for a mouse
     * button {@code button}, for the mouse wheel {@code delta}, and for all three {@code modifiers} and {@code positioned} with the map position
     * {@code x} and {@code y}; for a chat line {@code text}; for a command card button {@code set}, {@code button} (its index in the set,
     * {@code -1} for none), {@code position}, {@code condition}, {@code conditionValue}, {@code action}, {@code actionValue}, {@code queued} and
     * {@code hotkey}, and for its target also {@code x}, {@code y}, {@code target} and {@code targetGeneration} ({@code -1} for the ground); and
     * {@code consumed}, {@code false} until a hook consumes the input.
     *
     * @param input the local input
     * @return the record
     */
    static @NotNull Map<String, Object> createInputRecord(@NotNull ScriptLocalInput input) {
        Map<String, Object> record = new LinkedHashMap<>();
        ScriptInputKind kind = input.getKind();

        record.put("kind", kind.ordinal());

        ScriptButtonPress button = input.getButton();

        if (kind == ScriptInputKind.CHAT) {
            record.put("text", input.getText());
        } else if (button != null) {
            record.put("set", button.getSet());
            record.put("button", button.getButton());
            record.put("position", button.getPosition());
            record.put("condition", button.getCondition());
            record.put("conditionValue", button.getConditionValue());
            record.put("action", button.getAction());
            record.put("actionValue", button.getActionValue());
            record.put("queued", button.isQueued());
            record.put("hotkey", button.isHotkey());

            if (kind == ScriptInputKind.BUTTON_TARGETED) {
                record.put("x", button.getX());
                record.put("y", button.getY());
                record.put("target", button.getTarget());
                record.put("targetGeneration", button.getTargetGeneration());
            }
        } else {
            if (kind == ScriptInputKind.MOUSE_WHEEL) {
                record.put("delta", input.getDelta());
            } else {
                boolean mouse = kind == ScriptInputKind.MOUSE_DOWN || kind == ScriptInputKind.MOUSE_UP;

                record.put(mouse ? "button" : "key", input.getCode());
            }

            record.put("modifiers", input.getModifiers());
            record.put("positioned", input.isPositioned());
            record.put("x", input.getX());
            record.put("y", input.getY());
        }

        record.put("consumed", false);

        return record;
    }

    /**
     * Reads the kind of camera input whose id the first argument holds.
     */
    private static @NotNull ScrCameraInput readCameraInput(@NotNull ScriptCall call) throws ScriptException {
        return CAMERA_INPUTS[ScriptCoreUtils.requireId("camera input", call.getInt(0), CAMERA_INPUTS.length)];
    }


    private final @NotNull ScriptGame scriptGame;

    private @NotNull List<Map<String, Object>> waitingInputs;
    private @NotNull List<Map<String, Object>> frameInputs;

    /**
     * Creates a {@link ScriptLocalCore} instance without inputs.
     *
     * @param scriptGame the game binding
     */
    ScriptLocalCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;

        this.waitingInputs = new ArrayList<>();
        this.frameInputs   = new ArrayList<>();
    }

    /**
     * Adds the record of a local input that went through the {@code localInput} entry point; it becomes read-only.
     *
     * @param record the record
     * @return the read-only record, which the inputs hold
     */
    @NotNull Map<String, Object> addInput(@NotNull Map<String, Object> record) {
        Map<String, Object> input = ScriptCoreUtils.freeze(record);

        this.waitingInputs.add(input);

        return input;
    }

    /**
     * Makes the inputs that went through the {@code localInput} entry point since the previous local frame the current local frame's inputs.
     */
    void startLocalFrame() {
        List<Map<String, Object>> inputs = this.frameInputs;

        inputs.clear();

        this.frameInputs   = this.waitingInputs;
        this.waitingInputs = inputs;
    }

    /**
     * Removes every input.
     */
    void clear() {
        this.waitingInputs.clear();
        this.frameInputs.clear();
    }

    /**
     * Writes the waiting inputs and the current local frame's inputs into a state snapshot as their encoded records
     * ({@link ScriptPlainValueUtils#encode}).
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (List<Map<String, Object>> inputs : List.of(this.waitingInputs, this.frameInputs)) {
            writer.writeInt(inputs.size());

            for (Map<String, Object> input : inputs) {
                writer.writeBytes(ScriptPlainValueUtils.encode(input));
            }
        }
    }

    /**
     * Reads the waiting inputs and the current local frame's inputs back from a state snapshot, replacing the current ones; they are read-only.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds a record that does not decode
     */
    @SuppressWarnings("unchecked")
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (List<Map<String, Object>> inputs : List.of(this.waitingInputs, this.frameInputs)) {
            inputs.clear();

            int count = reader.readCount(Integer.BYTES);

            for (int index = 0; index < count; index++) {
                Object record;

                try {
                    record = ScriptPlainValueUtils.decode(reader.readByteArray());
                } catch (IllegalStateException exception) {
                    throw Exceptions.newIOException(exception, "The state snapshot holds a local input record that does not decode.");
                }

                if (!(record instanceof Map)) {
                    throw Exceptions.newIOException("The state snapshot holds a local input that is no record.");
                }

                inputs.add(ScriptCoreUtils.freeze((Map<String, Object>) record));
            }
        }
    }

    /**
     * Defines the functions of {@code core.local}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getPlayer", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.scriptGame.findLocalPlayer();
        });
        namespace.defineFunction("isReplay", 0, call -> {
            this.scriptGame.checkLocal();

            return this.scriptGame.getGame().isReplayPlayback();
        });
        namespace.defineFunction("isChatOpen", 0, call -> {
            this.scriptGame.checkLocal();

            return this.getLocalClient().getLocalInterface().isChatOpen();
        });
        namespace.defineFunction("isViewKnown", 0, call -> {
            this.scriptGame.checkLocal();

            return this.getLocalClient().getLocalView().isKnown();
        });
        namespace.defineFunction("getScreenX", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.getLocalClient().getLocalView().getScreenX();
        });
        namespace.defineFunction("getScreenY", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.getLocalClient().getLocalView().getScreenY();
        });
        namespace.defineFunction("getMouseX", 0, call -> {
            this.scriptGame.checkLocal();

            LocalView view = this.getLocalClient().getLocalView();

            return (double) (view.getScreenX() + view.getMouseX());
        });
        namespace.defineFunction("getMouseY", 0, call -> {
            this.scriptGame.checkLocal();

            LocalView view = this.getLocalClient().getLocalView();

            return (double) (view.getScreenY() + view.getMouseY());
        });
        namespace.defineFunction("isPointerKnown", 0, call -> {
            this.scriptGame.checkLocal();

            return this.getLocalClient().getLocalDisplay().isPointerKnown();
        });
        namespace.defineFunction("getPointerX", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.getLocalClient().getLocalDisplay().getPointerX();
        });
        namespace.defineFunction("getPointerY", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.getLocalClient().getLocalDisplay().getPointerY();
        });
        namespace.defineFunction("setScreenPosition", 2, call -> {
            this.scriptGame.checkLocal();

            int x = call.getInt(0);
            int y = call.getInt(1);
            LocalView view = this.getLocalClient().getLocalView();

            return this.scriptGame.isEffectsHeldBack() ? view.isKnown() : view.moveScreen(x, y);
        });

        this.defineZoomFunctions(namespace);

        namespace.defineFunction("isCameraInputEnabled", 1, call -> {
            this.scriptGame.checkLocal();

            return !this.scriptGame.isCameraInputBlocked(readCameraInput(call));
        });
        namespace.defineFunction("setCameraInputEnabled", 2, call -> {
            this.scriptGame.checkLocal();

            ScrCameraInput input = readCameraInput(call);
            boolean enabled = call.getBoolean(1);

            this.scriptGame.setCameraInputBlocked(input, !enabled);

            return null;
        });
        namespace.defineFunction("isKeyInputWhilePaused", 0, call -> {
            this.scriptGame.checkLocal();

            return this.scriptGame.isKeyInputWhilePaused();
        });
        namespace.defineFunction("setKeyInputWhilePaused", 1, call -> {
            this.scriptGame.checkLocal();

            this.scriptGame.setKeyInputWhilePaused(call.getBoolean(0));

            return null;
        });
        namespace.defineFunction("isPointerRecentredAtResume", 0, call -> {
            this.scriptGame.checkLocal();

            return this.scriptGame.isPointerRecentredAtResume();
        });
        namespace.defineFunction("setPointerRecentredAtResume", 1, call -> {
            this.scriptGame.checkLocal();

            this.scriptGame.setPointerRecentredAtResume(call.getBoolean(0));

            return null;
        });
        namespace.defineFunction("getSelection", 0, call -> {
            this.scriptGame.checkLocal();

            LocalSelection selection = this.getLocalClient().getLocalSelection();

            return ScriptUnitCore.createSelectionIds(this.scriptGame.getGame().getUnitSystem().requireUnitPool(), selection::getSelectedPoolIndex);
        });
        namespace.defineFunction("getInputEvents", 0, call -> {
            this.scriptGame.checkLocal();

            return new ArrayList<>(this.frameInputs);
        });

        this.defineCommandCardFunctions(namespace);

        namespace.defineFunction("requestPause", 0, call -> {
            this.scriptGame.checkLocal();

            ScrPauseRequester requester = this.getLocalClient().getPauseRequester();

            if (requester != null && !this.scriptGame.isEffectsHeldBack()) {
                requester.requestPause();
            }

            return null;
        });
        namespace.defineFunction("requestResume", 0, call -> {
            this.scriptGame.checkLocal();

            ScrPauseRequester requester = this.getLocalClient().getPauseRequester();

            if (requester != null && !this.scriptGame.isEffectsHeldBack()) {
                requester.requestResume();
            }

            return null;
        });
    }

    /**
     * Defines the functions of {@code core.local} over the camera zoom.
     */
    private void defineZoomFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("isZoomKnown", 0, call -> {
            this.scriptGame.checkLocal();

            return this.findKnownZoom() != null;
        });
        namespace.defineFunction("getZoom", 0, call -> {
            this.scriptGame.checkLocal();

            ScrCameraZoom zoom = this.findKnownZoom();

            return zoom == null ? 0.0 : (double) zoom.getZoom();
        });
        namespace.defineFunction("getMinimumZoom", 0, call -> {
            this.scriptGame.checkLocal();

            ScrCameraZoom zoom = this.findKnownZoom();

            return zoom == null ? 0.0 : (double) zoom.getMinimumZoom();
        });
        namespace.defineFunction("getMaximumZoom", 0, call -> {
            this.scriptGame.checkLocal();

            ScrCameraZoom zoom = this.findKnownZoom();

            return zoom == null ? 0.0 : (double) zoom.getMaximumZoom();
        });
        namespace.defineFunction("setZoom", 2, call -> {
            this.scriptGame.checkLocal();

            double value = ScriptCoreUtils.readDouble(call, 0);
            double duration = ScriptCoreUtils.readDouble(call, 1);

            if (value <= 0) {
                throw ScriptRefusalException.newRangeError("The zoom {0} is not positive.", value);
            }

            if (duration < 0) {
                throw ScriptRefusalException.newRangeError("The zoom duration {0} is negative.", duration);
            }

            ScrCameraZoom zoom = this.findKnownZoom();

            if (zoom != null && !this.scriptGame.isEffectsHeldBack()) {
                zoom.setZoom((float) Math.clamp(value, zoom.getMinimumZoom(), zoom.getMaximumZoom()), Math.round(duration));
            }

            return zoom != null;
        });
    }

    /**
     * Finds the camera zoom of the client while it is known.
     *
     * @return the camera zoom, or {@code null} while the client has none or it is unknown
     */
    private @Nullable ScrCameraZoom findKnownZoom() {
        ScrCameraZoom zoom = this.getLocalClient().getCameraZoom();

        return zoom != null && zoom.isKnown() ? zoom : null;
    }

    /**
     * Defines the functions of {@code core.local} over the local command card.
     */
    private void defineCommandCardFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getButtonState", 1, call -> {
            this.scriptGame.checkLocal();

            int value = ScriptCoreUtils.requireId("condition value", call.getInt(0), ScrButtonStates.COUNT);

            return (double) this.getLocalClient().getButtonStates().getState(value);
        });
        namespace.defineFunction("setButtonState", 2, call -> {
            this.scriptGame.checkLocal();

            int value = ScriptCoreUtils.requireId("condition value", call.getInt(0), ScrButtonStates.COUNT);
            int state = call.getInt(1);

            if (state != ScrButtonStates.ENABLED && state != ScrButtonStates.HIDDEN && state != ScrButtonStates.DISABLED) {
                throw ScriptRefusalException.newRangeError("The button state {0} is not 1, 0 or -1.", state);
            }

            this.getLocalClient().getButtonStates().setState(value, state);

            return null;
        });
        namespace.defineFunction("getDisplayedButtonSet", 0, call -> {
            this.scriptGame.checkLocal();

            try {
                return (double) this.getLocalClient().getLocalInterface().getDisplayedButtonSet();
            } catch (UnsupportedOperationException exception) {
                return (double) ButtonSetIds.EMPTY;
            }
        });
        namespace.defineFunction("changeButtons", 1, call -> {
            this.scriptGame.checkLocal();

            int set = ScriptCoreUtils.requireId("button set", call.getInt(0), HostButtonSets.SET_COUNT);

            if (!this.scriptGame.isEffectsHeldBack()) {
                this.getLocalClient().getButtonStates().requestButtonSet(set);
            }

            return null;
        });
    }

    private @NotNull ScrLocalClient getLocalClient() {
        return this.scriptGame.getGame().getLocalClient();
    }
}
