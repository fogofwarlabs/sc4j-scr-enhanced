package org.fogofwarlabs.sc4j.screnhanced.translation;

import org.fogofwarlabs.sc4j.scr.game.extension.VirtualKeys;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * The key that shows the original texts in place of their translations while it is held: the backtick key, left of {@code 1}, by its
 * position ({@link #VIRTUAL_KEY}). A running game passes its presses and releases ({@link OriginalTextKeyPlugin}); the key shows the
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
     * The interface state of the game in which the key is held, or {@code null} while it is not held.
     */
    private @Nullable LocalInterfaceState heldInterface;
    /**
     * The end test of the game in which the key is held, {@link #NO_GAME} while it is not held.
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
     * @param localInterface the local interface state of the game, whose chat mode shows whether its chat line is open
     * @param gameEnded      returns whether the game has ended, after which the key does not count as held
     */
    public void press(@NotNull LocalInterfaceState localInterface, @NotNull BooleanSupplier gameEnded) {
        this.heldInterface = localInterface;
        this.heldGameEnded = gameEnded;
    }

    /**
     * Releases the key if it is held in a game.
     *
     * @param localInterface the local interface state of the game
     */
    public void release(@NotNull LocalInterfaceState localInterface) {
        if (this.heldInterface == localInterface) {
            this.heldInterface = null;
            this.heldGameEnded = NO_GAME;
        }
    }

    /**
     * @return {@code true} if the key is held in a game that has not ended and whose chat line is closed, {@code false} otherwise
     */
    public boolean isShowingOriginals() {
        LocalInterfaceState localInterface = this.heldInterface;

        return localInterface != null && !localInterface.isChatOpen() && !this.heldGameEnded.getAsBoolean();
    }
}
