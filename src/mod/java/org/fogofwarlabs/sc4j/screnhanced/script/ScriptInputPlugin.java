package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.presentation.UnitSounds;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptGame;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptLocalInput;
import org.fogofwarlabs.sc4j.screnhanced.script.inspector.ScriptGameInspector;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Passes the local player's keys, mouse buttons, mouse wheel, chat lines and command card buttons to the local input hooks of the game's script
 * ({@link MapScript#callLocalInput}), and each frame the local machine plays to {@code onLocalFrame} ({@link MapScript#callLocalFrame})
 * and {@code onRender} ({@link MapScript#callRender}), then the script commands that wait to the local player's outgoing turn
 * ({@link MapScript#submitCommands}). The client draws what {@code onRender} drew last ({@link #findDrawList()}) and the explored tiles at
 * the script's explored brightness ({@link #findExploredFogLevel()}), blocks the camera input that the script locks
 * ({@link #isCameraInputBlocked}), and follows the script's pause switches ({@link #isKeyInputTakenWhileTriggerPaused},
 * {@link #isPointerRecentredAtUnpause}).
 * <p>
 * A key event has the map position under the pointer while the local view is known; a mouse button or wheel event has the map position
 * under the pointer. An input that a hook consumes reaches neither the later plugins nor the game; the consumption of a release has no effect.
 * <p>
 * A game without a submitter (a replay, or a local observer) calls no input hook and consumes nothing, but calls {@code onLocalFrame} and
 * {@code onRender}, whose script commands are dropped. A game without a script calls no local hook and draws nothing.
 * <p>
 * The input hooks and {@code onLocalFrame} run as actions of the game's local action journal ({@link MapScript#callLocalInput}): after a
 * restore of the game they run again at their place between the frames, with their effects held back, and the consumption of an input stays
 * that of its first run. {@code onRender} runs only for the frame the client plays.
 */
public final class ScriptInputPlugin implements ScrInputPlugin, ScrTerrainPlugin, ScrOverlayPlugin, ScrSoundPlugin {
    private final @NotNull Supplier<@Nullable MapScript> script;
    private final @NotNull Supplier<@Nullable ScrModCommandSubmitter> submitter;
    private final @NotNull LocalView localView;

    /**
     * Creates a {@link ScriptInputPlugin} instance.
     *
     * @param script    the map script of the game, {@code null} while the game has no script
     * @param submitter the mod command submitter of the game, {@code null} while the game has none
     * @param localView the local view of the game, whose screen and mouse positions give the map position under the pointer
     */
    public ScriptInputPlugin(@NotNull Supplier<@Nullable MapScript> script, @NotNull Supplier<@Nullable ScrModCommandSubmitter> submitter,
                             @NotNull LocalView localView) {
        this.script    = script;
        this.submitter = submitter;
        this.localView = localView;
    }


    /**
     * Called when the local player presses or releases a key in a running game, live or replayed, before the game's own keys see the press: the
     * command card hotkeys, the control group and screen position keys, the speed keys and Escape. The plugins see an input in extension order
     * until one consumes it. The client delivers a press only while the game takes play keys: not while the chat box is open, a game menu or
     * dialog is open, or the triggers pause the game; while the triggers pause the game it delivers to the plugins that take keys then
     * ({@link #isKeyInputTakenWhileTriggerPaused}). It does not deliver the keys that open the chat box (Enter) and the game menu (F10), the
     * presses that run an interface accelerator (the menus and their dialogs, the sound, music and graphics toggles, the chat history), nor the
     * repeats of a held key.
     * <p>
     * A release is delivered when its press was, also if the chat box opened in between; a release reaches no game key, so its consumption has no
     * effect.
     * <p>
     * The key goes to {@code onLocalKeyDown} or {@code onLocalKeyUp}, with the map position under the pointer while the local view is known.
     *
     * @param input the key input
     * @return {@code true} if a local hook consumed the key, {@code false} otherwise
     */
    @Override
    public boolean onKeyInput(@NotNull ScrKeyInput input) {
        boolean positioned = this.localView.isKnown();
        int x = positioned ? this.localView.getScreenX() + this.localView.getMouseX() : 0;
        int y = positioned ? this.localView.getScreenY() + this.localView.getMouseY() : 0;

        return this.callLocalInput(ScriptLocalInput.ofKey(input.getVirtualKey(), input.isPressed(), input.getModifiers(), positioned, x, y));
    }

    /**
     * Called when the local player presses or releases a mouse button over the map of a running game, live or replayed, before the game's own
     * handling: selection, orders, targeting and placement. The plugins see an input in extension order until one consumes it. The client delivers
     * a press over the map view only: not over the console, its minimap and dialogs, the replay controls or a game menu. A release is delivered when
     * its press was, wherever the pointer is; it reaches the game when its press did, whatever the plugin returns for it.
     * <p>
     * The button goes to {@code onLocalMouseDown} or {@code onLocalMouseUp} with the map position under the pointer.
     *
     * @param input the mouse input
     * @return {@code true} if a local hook consumed the button, {@code false} otherwise
     */
    @Override
    public boolean onMouseInput(@NotNull ScrMouseInput input) {
        return this.callLocalInput(ScriptLocalInput.ofMouse(input.getButton().ordinal(), input.isPressed(), input.getModifiers(), input.getMapX(),
                                                            input.getMapY()));
    }

    /**
     * Called when the local player turns the mouse wheel over the map of a running game, live or replayed, before the client's own wheel zoom. The
     * plugins see an input in extension order until one consumes it. The client delivers a movement over the map view only: not over the console,
     * its minimap and dialogs or the replay side bar, nor while a game menu or dialog is open; the open message history takes the wheel first.
     * <p>
     * The turn goes to {@code onLocalMouseWheel} with the map position under the pointer.
     *
     * @param input the wheel input
     * @return {@code true} if a local hook consumed the turn, {@code false} otherwise
     */
    @Override
    public boolean onMouseWheelInput(@NotNull ScrMouseWheelInput input) {
        return this.callLocalInput(ScriptLocalInput.ofMouseWheel(input.getDelta(), input.getModifiers(), input.getMapX(), input.getMapY()));
    }

    /**
     * Called when the local player submits a chat line in a running live game, before the game's own handling of the line: the cheat codes, then
     * the chat to the chosen recipients. The plugins see a line in extension order until one consumes it. The client does not deliver the empty
     * lines nor the lines of its own commands ({@code /} lines).
     * <p>
     * The line goes to {@code onLocalChat}.
     *
     * @param text the typed line
     * @return {@code true} if a local hook consumed the line, which is then neither sent nor shown, {@code false} otherwise
     */
    @Override
    public boolean onChatInput(@NotNull String text) {
        return this.callLocalInput(ScriptLocalInput.ofChat(text));
    }

    /**
     * Called when the local player presses an enabled command card button in a running live game, by a mouse click or a hotkey, before the
     * button's action runs; and when the local player targets a map point or unit with a plugin target button, instead of an order. The plugins
     * see an input in extension order until one consumes it.
     * <p>
     * A consumed press runs no action: no command, no targeting or placement mode, no card change. A consumed target leaves the targeting mode
     * waiting for another target, as a refused target of an order does. A press of a plugin button runs nothing itself, and the targeting mode
     * of a plugin target button ends at a target that no plugin consumed.
     * <p>
     * The press goes to {@code onLocalButtonPressed}, the target to {@code onLocalButtonTargeted}, and the script buttons of
     * {@code display.commandCard.createButton} see them there.
     *
     * @param input the button input
     * @return {@code true} if a local hook consumed the input, {@code false} otherwise
     */
    @Override
    public boolean onButtonInput(@NotNull ScrButtonInput input) {
        MapScript script = this.script.get();

        return script != null && this.callLocalInput(script.getGame().createButtonInput(input));
    }

    /**
     * Called on the local machine after each game frame the client plays, live or replayed, at every playback speed and for a single step of a
     * paused replay; not for the frames a replay seek runs. The local view and interface state are those the client supplied for the frame, and
     * the client applies a camera move of the plugin ({@link LocalView#moveScreen}) before it draws the frame.
     * <p>
     * The frame number goes to {@code onLocalFrame}, then {@code onRender} draws, when the game has a script, also in a replay and for an
     * observer; the script commands that wait then go to the submitter, or are dropped without one, and the client's DevTools console shows its
     * address in the message area once per game ({@link ScriptGameInspector#onFramePlayed}).
     *
     * @param frame the number of the frame that ran, the game's current frame
     */
    @Override
    public void onFramePlayed(int frame) {
        MapScript script = this.script.get();

        if (script == null) {
            return;
        }

        script.callLocalFrame(frame);
        script.callRender();
        script.submitCommands(this.submitter.get());
        script.getHost().getInspector().onFramePlayed(script);
    }

    /**
     * Finds the shapes, texts and pictures the plugin draws over the game in the frame being drawn. The client draws the list of every plugin, in
     * extension order, at the real resolution: the {@link ScrDrawList.Space#WORLD} commands above the units and below the console, the
     * {@link ScrDrawList.Space#MINIMAP} commands above the minimap, and the {@link ScrDrawList.Space#SCREEN} commands above the console, below
     * the game menus; the {@link ScrDrawList.Space#GROUND} commands above the terrain and below the units, at the resolution of the world view.
     * The client reads the list while it draws and keeps nothing of it but the uploaded pictures, so the plugin may refill the same list for
     * the next frame.
     * <p>
     * The list is what the script's last completed {@code onRender} drew.
     *
     * @return the list, or {@code null} for none
     */
    @Override
    public @Nullable ScrDrawList findDrawList() {
        MapScript script = this.script.get();

        return script == null ? null : script.getGame().findDrawList();
    }

    /**
     * Finds the fog level the world view draws explored tiles that are not visible at, in place of the native level, half of the visible level
     * ({@link GameContext#getVisibleFogLevel()}): {@code 0} draws them black as unexplored tiles, and the visible level draws them as
     * visible tiles. Only the world view changes: the tile flags, the vision, the minimap and the game state stay the same. The client reads the
     * level each drawn frame.
     * <p>
     * The level is the explored brightness of {@code game.vision.setExploredBrightness}.
     *
     * @return the level, {@code 0} to {@code 255}, or {@code -1} for the native level
     */
    @Override
    public int findExploredFogLevel() {
        MapScript script = this.script.get();

        return script == null ? ScriptGame.NATIVE_EXPLORED_FOG_LEVEL : script.getGame().getExploredFogLevel();
    }

    /**
     * Returns whether the plugin blocks a kind of the local player's camera input, which then does not move the camera; the trigger camera moves
     * and the plugin's own moves ({@link LocalView#moveScreen}) still do. The client asks at every interface tick and at every input of the
     * kind, live and in replays; an input is blocked while any plugin of the game blocks it. The user's own scroll settings stay as they are.
     * <p>
     * The input is blocked while the script's local code locks it ({@code local.setCameraInputEnabled}), also after the script stopped.
     *
     * @param input the kind of camera input
     * @return {@code true} if the plugin blocks the input, {@code false} otherwise
     */
    @Override
    public boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        MapScript script = this.script.get();

        return script != null && script.getGame().isCameraInputBlocked(input);
    }

    /**
     * Returns whether the plugin takes key input while the triggers pause the game (the Pause Game action), when no game menu, dialog or chat box
     * is open. The client asks at every such press and delivers it ({@link #onKeyInput}) to the plugins that take it, in extension order until
     * one consumes it; it does not deliver the keys of the popup accelerators that stay with the client (the sound, music and graphics toggles,
     * the window mode and the edit keys) nor the keys that open the chat box (Enter) and the game menu (F10). A press that no plugin consumes
     * goes on to the popup accelerators. Its release goes to the same plugins.
     * <p>
     * The plugin takes the keys while the script's local code lets them reach the local input hooks ({@code local.setKeyInputWhilePaused}), also
     * after the script stopped.
     *
     * @return {@code true} if the plugin takes key input while the triggers pause the game, {@code false} otherwise
     */
    @Override
    public boolean isKeyInputTakenWhileTriggerPaused() {
        MapScript script = this.script.get();

        return script != null && script.getGame().isKeyInputWhilePaused();
    }

    /**
     * Returns whether the client moves the pointer to the middle of the game screen when the triggers resume the game (the Unpause Game action).
     * The client asks at every such resume; the pointer stays where it is while any plugin of the game returns {@code false}. The cursor and the
     * accelerators the resume restores are the same either way.
     * <p>
     * The pointer stays while the script's local code keeps it ({@code local.setPointerRecentredAtResume}), also after the script stopped.
     *
     * @return {@code true} if the pointer moves to the middle of the game screen at the resume, {@code false} if it stays
     */
    @Override
    public boolean isPointerRecentredAtUnpause() {
        MapScript script = this.script.get();

        return script == null || script.getGame().isPointerRecentredAtResume();
    }

    /**
     * Finds the sound file a played game sound plays instead of its sound table entry ({@link UnitSounds}): a WAVE or Ogg Vorbis file on the map
     * sound channels, at the volume of its position. The sound ids from
     * {@value org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat#SOUND_COUNT} up have no table entry and are free for plugins; they fade to
     * silence outside the screen. The same array is returned while the sound is unchanged.
     * <p>
     * The file is the sound file of {@code core.sound.playResourceAt} whose sound id the game sound plays.
     *
     * @param soundId the sound id of a played game sound
     * @return the sound file, or {@code null} for the sound table entry
     */
    @Override
    public byte @Nullable [] findSoundFile(int soundId) {
        MapScript script = this.script.get();

        return script == null ? null : script.getGame().findSoundFile(soundId);
    }

    /**
     * Calls the local input hooks of an input when the game has a script and a submitter, then submits the script commands that wait.
     *
     * @return {@code true} if a hook consumed the input, {@code false} otherwise
     */
    private boolean callLocalInput(@NotNull ScriptLocalInput input) {
        MapScript script = this.script.get();
        ScrModCommandSubmitter commands = this.submitter.get();

        if (script == null || commands == null) {
            return false;
        }

        boolean consumed = script.callLocalInput(input);

        script.submitCommands(commands);

        return consumed;
    }
}
