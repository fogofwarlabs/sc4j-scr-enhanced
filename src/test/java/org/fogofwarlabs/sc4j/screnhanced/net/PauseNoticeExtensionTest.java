package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Checks the game messages of SC:R Enhanced's pauses ({@link PauseNoticeExtension}): a pause and a player's resume name the player, a resume by
 * the rule names nobody, no message shows a count, and a Korean client gets the Korean texts.
 */
final class PauseNoticeExtensionTest {
    private static final @NotNull Locale ENGLISH = Locale.of("en", "US");
    private static final @NotNull Locale KOREAN = Locale.of("ko", "KR");
    private static final @NotNull String PLAYER_NAME = "Player A";
    private static final int PLAYER_SLOT = 0;
    private static final int NO_PLAYER = -1;

    @Test
    void find_pause_notice_text_should_name_the_player_without_a_count() {
        PauseNoticeExtension.Plugin plugin = new PauseNoticeExtension.Plugin();

        Assertions.assertEquals("Player A paused the game.",
                                plugin.findPauseNoticeText(new PauseNotice(PLAYER_SLOT, true, PauseNotice.UNCOUNTED), PLAYER_NAME, ENGLISH));
        Assertions.assertEquals("Player A resumed the game.",
                                plugin.findPauseNoticeText(new PauseNotice(PLAYER_SLOT, false, PauseNotice.UNCOUNTED), PLAYER_NAME, ENGLISH));
        Assertions.assertEquals("The game resumed.",
                                plugin.findPauseNoticeText(new PauseNotice(NO_PLAYER, false, true, PauseNotice.UNCOUNTED), "", ENGLISH));
    }

    @Test
    void find_pause_notice_text_should_follow_a_korean_client() {
        PauseNoticeExtension.Plugin plugin = new PauseNoticeExtension.Plugin();

        Assertions.assertEquals(NetworkText.PAUSED.format(KOREAN, PLAYER_NAME),
                                plugin.findPauseNoticeText(new PauseNotice(PLAYER_SLOT, true, PauseNotice.UNCOUNTED), PLAYER_NAME, KOREAN));
        Assertions.assertNotEquals(NetworkText.PAUSED.format(ENGLISH, PLAYER_NAME), NetworkText.PAUSED.format(KOREAN, PLAYER_NAME));
    }
}
