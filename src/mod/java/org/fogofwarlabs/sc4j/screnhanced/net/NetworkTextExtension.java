package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Gives the client the keyed texts of SC:R Enhanced's network dialogs: the text of the Leave button ({@value #LEAVE_GAME_KEY}) that the mod's
 * {@code rez/timeout.ui.json} adds to the waiting-for-players dialog, without a hotkey.
 */
public final class NetworkTextExtension implements ScrClientExtension {
    /**
     * The text key of the Leave button of the mod's {@code timeout} dialog.
     */
    public static final @NotNull String LEAVE_GAME_KEY = "screnhanced.leaveGame";

    /**
     * Creates a {@link NetworkTextExtension} instance.
     */
    public NetworkTextExtension() {
    }

    /**
     * Finds a keyed text of the mod in a language.
     *
     * @param key    the text key
     * @param target the text language of the client
     * @return the text of {@value #LEAVE_GAME_KEY}, or {@code null} for the other keys
     */
    @Override
    public @Nullable String findText(@NotNull String key, @NotNull Locale target) {
        return LEAVE_GAME_KEY.equals(key) ? NetworkText.LEAVE_GAME.get(target) : null;
    }
}
