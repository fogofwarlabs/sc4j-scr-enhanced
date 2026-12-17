package org.fogofwarlabs.sc4j.screnhanced.chat;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that SC:R Enhanced declares the caret keys of the chat line to the SC:R mod, whose chat line then takes them.
 */
final class ChatCaretKeysExtensionTest {
    @Test
    void the_scr_mod_chat_line_takes_the_caret_keys() {
        Assertions.assertTrue(ScrClientExtensionUtils.allowsChatCaretKeys());
    }
}
