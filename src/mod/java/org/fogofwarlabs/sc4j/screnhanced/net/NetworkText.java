package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Lists the texts of SC:R Enhanced's network games: the game messages of its pause rule ({@link CooldownPauseRule}), the lines of the
 * waiting-for-players dialog ({@link WaitExtension}) and the dialog's Leave button ({@link NetworkTextExtension}). The texts are in the catalog
 * {@code org/fogofwarlabs/sc4j/screnhanced/net/network.properties} (English, Korean); a text with {@code {0}} takes its values through
 * {@link #format}.
 */
public enum NetworkText implements TranslatedText {
    PAUSED,
    RESUMED,
    RESUMED_BY_RULE,

    RECONNECTING,
    NO_CONNECTION,

    LEAVE_GAME;

    /**
     * The prefix of the translation keys.
     */
    private static final @NotNull String KEY_PREFIX = "network.";
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.screnhanced.net.network",
                                                                        NetworkText.class.getClassLoader());

    /**
     * Returns the translation key: {@code network.} followed by the lower-case name.
     *
     * @return the key of the text in its catalog
     */
    @Override
    public @NotNull String getTranslationKey() {
        return KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the text of a language.
     *
     * @param target the text language
     * @return the text of the language, the English text for a language the catalog does not have
     */
    public @NotNull String get(@NotNull Locale target) {
        return CATALOG.get(this, target);
    }

    /**
     * Returns the text of a language with its values.
     *
     * @param target the text language
     * @param values the values of the text's placeholders in order
     * @return the formatted text
     */
    public @NotNull String format(@NotNull Locale target, @Nullable Object @NotNull ... values) {
        return CATALOG.format(this, target, values);
    }
}
