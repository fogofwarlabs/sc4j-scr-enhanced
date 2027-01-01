package org.fogofwarlabs.sc4j.screnhanced.translation;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrInputPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrKeyInput;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * The plugin of one game that passes the presses and releases of the key that shows the original texts to the key of the run
 * ({@link OriginalTextKey}). The plugin consumes no key, so the game and the later plugins still receive it.
 */
final class OriginalTextKeyPlugin implements ScrInputPlugin {
    private final @NotNull OriginalTextKey key;
    private final @NotNull LocalInterfaceState localInterface;
    private final @NotNull BooleanSupplier gameEnded;

    /**
     * Creates an {@link OriginalTextKeyPlugin} instance.
     *
     * @param key            the key that shows the original texts
     * @param localInterface the local interface state of the game
     * @param gameEnded      returns whether the game has ended
     */
    OriginalTextKeyPlugin(@NotNull OriginalTextKey key, @NotNull LocalInterfaceState localInterface, @NotNull BooleanSupplier gameEnded) {
        this.key            = key;
        this.localInterface = localInterface;
        this.gameEnded      = gameEnded;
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
     * Passes the presses and releases of the key that shows the original texts to the key of the run.
     *
     * @param input the key input
     * @return {@code false}, so the key reaches the later plugins and the game
     */
    @Override
    public boolean onKeyInput(@NotNull ScrKeyInput input) {
        if (input.getVirtualKey() != OriginalTextKey.VIRTUAL_KEY) {
            return false;
        }

        if (input.isPressed()) {
            this.key.press(this.localInterface, this.gameEnded);
        } else {
            this.key.release(this.localInterface);
        }

        return false;
    }

    /**
     * Called at most once, when the owner of the game closes the engine game ({@link Game#close()}): the client replaced the game with another one,
     * dropped it or closed; an engine replay player replaced the game by a restart or was closed ({@link ReplayPlayer#close()}); or the creation of
     * the game failed after the plugin was created. The plugin releases what it holds; no other method is called afterwards. An owner that never
     * closes the game, such as an engine replay player that is never closed, never calls it.
     * <p>
     * The game plugins close before the simulation plugins of the game.
     * <p>
     * Releases the key if it is held in the game.
     */
    @Override
    public void close() {
        this.key.release(this.localInterface);
    }
}
