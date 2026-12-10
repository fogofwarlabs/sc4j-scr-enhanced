package org.fogofwarlabs.sc4j.screnhanced.translation;

import org.fogofwarlabs.sc4j.scr.client.ui.input.VirtualKeys;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * The key that shows the original texts in place of their translations while it is held: the backtick key, left of {@code 1}, by its
 * position ({@link #VIRTUAL_KEY}). A running game hands its presses and releases over ({@link OriginalTextKeyExtension}); the key shows the
 * originals while it is held, its game has not ended and the chat line of that game is closed, as the key types a character there.
 * <p>
 * Every method runs on the client's user interface thread.
 */
public final class OriginalTextKey {
    /**
     * The Windows virtual-key code of the key: the key left of {@code 1}.
     */
    public static final int VIRTUAL_KEY = VirtualKeys.OEM_GRAVE;

    /**
     * The end test of no game: the key is not held in any game.
     */
    private static final @NotNull BooleanSupplier NO_GAME = () -> true;
    /**
     * The key of the run, which the game plugins and the text translation share.
     */
    private static final @NotNull OriginalTextKey SHARED = new OriginalTextKey();

    /**
     * @return the key of the run
     */
    public static @NotNull OriginalTextKey getShared() {
        return SHARED;
    }


    /**
     * The interface state of the game in which the key is held, or {@code null} while it is not held.
     */
    private @Nullable LocalInterfaceState heldInterface;
    /**
     * Tells whether the game in which the key is held has ended.
     */
    private @NotNull BooleanSupplier heldGameEnded;

    /**
     * Creates an {@link OriginalTextKey} instance that is not held.
     */
    public OriginalTextKey() {
        this.heldInterface = null;
        this.heldGameEnded = NO_GAME;
    }

    /**
     * Holds the key in a game.
     *
     * @param localInterface the local interface state of the game, whose chat mode tells whether its chat line is open
     * @param gameEnded      tells whether the game has ended, after which the key no longer counts as held
     */
    public void press(@NotNull LocalInterfaceState localInterface, @NotNull BooleanSupplier gameEnded) {
        this.heldInterface = localInterface;
        this.heldGameEnded = gameEnded;
    }

    /**
     * Releases the key.
     */
    public void release() {
        this.heldInterface = null;
        this.heldGameEnded = NO_GAME;
    }

    /**
     * @return {@code true} if the key is held in a game that has not ended and whose chat line is closed, {@code false} otherwise
     */
    public boolean isShowingOriginals() {
        LocalInterfaceState localInterface = this.heldInterface;

        return localInterface != null && !localInterface.isChatOpen() && !this.heldGameEnded.getAsBoolean();
    }
}
