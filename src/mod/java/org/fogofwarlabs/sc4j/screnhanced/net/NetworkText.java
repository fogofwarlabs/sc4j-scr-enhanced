package org.fogofwarlabs.sc4j.screnhanced.net;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Lists the texts of SC:R Enhanced's network games, in English and Korean: the game messages of its pause rule ({@link CooldownPauseRule}),
 * the lines of the waiting-for-players dialog ({@link WaitExtension}) and the dialog's Leave button ({@link NetworkTextExtension}). A text with
 * {@code %s} takes its values through {@link #format}.
 */
public enum NetworkText {
    PAUSED("%s paused the game.", "%s 님이 게임을 일시 정지했습니다."),
    RESUMED("%s resumed the game.", "%s 님이 게임을 재개했습니다."),
    RESUMED_BY_RULE("The game resumed.", "게임이 재개되었습니다."),

    RECONNECTING("%s (Reconnecting)", "%s (다시 연결 중)"),
    NO_CONNECTION("%s (No connection)", "%s (연결 없음)"),

    LEAVE_GAME("Leave Game", "게임 나가기");

    /**
     * The language whose texts are Korean.
     */
    private static final @NotNull String KOREAN_LANGUAGE = "ko";

    private final @NotNull String english;
    private final @NotNull String korean;

    NetworkText(@NotNull String english, @NotNull String korean) {
        this.english = english;
        this.korean  = korean;
    }

    /**
     * Returns the text of a language.
     *
     * @param target the text language
     * @return the Korean text for the language {@code ko}, the English text otherwise
     */
    public @NotNull String get(@NotNull Locale target) {
        return KOREAN_LANGUAGE.equals(target.getLanguage()) ? this.korean : this.english;
    }

    /**
     * Returns the text of a language with its values.
     *
     * @param target the text language
     * @param values the values of the text's {@code %s}
     * @return the formatted text
     */
    public @NotNull String format(@NotNull Locale target, @NotNull Object @NotNull ... values) {
        return String.format(Locale.ROOT, this.get(target), values);
    }
}
