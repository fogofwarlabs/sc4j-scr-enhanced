package org.fogofwarlabs.sc4j.screnhanced.chat;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension;

/**
 * Lets the in-game chat line take the caret keys as an edit control does, in games, in the replay viewer and as an observer: Left and Right
 * move the caret by one character, Home and End to the start and the end, and Shift held extends the selection. A caret key the chat line
 * takes does not scroll the map until it is released; while the input method shows a composition, the caret keys go to the input method.
 */
public final class ChatCaretKeysExtension implements ScrClientExtension {
    /**
     * Creates a {@link ChatCaretKeysExtension} instance.
     */
    public ChatCaretKeysExtension() {
    }

    /**
     * Returns whether the open chat line takes the caret keys as an edit control does: Left and Right move the caret by one character, Home and
     * End to the start and the end, and Shift held extends the selection. A caret key the chat line takes does not scroll the map until it is
     * released. When no extension allows them, the chat line leaves these keys to the map's key scroll as in the SC:R mod; the extension
     * answers the same every time.
     *
     * @return {@code true}, as the chat line takes the caret keys
     */
    @Override
    public boolean allowsChatCaretKeys() {
        return true;
    }
}
