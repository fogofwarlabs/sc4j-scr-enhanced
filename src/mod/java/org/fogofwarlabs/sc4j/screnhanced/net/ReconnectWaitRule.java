package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.scr.game.session.WaitRule;
import org.fogofwarlabs.sc4j.scr.game.session.WaitingLink;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The rule of SC:R Enhanced's waiting-for-players dialog: the countdown holds while the connection to an awaited player is not there
 * ({@link WaitingLink#CONNECTING} or {@link WaitingLink#NO_CONNECTION}; a network that reopens a connection switches between the two), so a
 * player whose connection comes back plays on, up to 90 seconds of waiting in all; after that the countdown counts down as native.
 */
public final class ReconnectWaitRule implements WaitRule {
    /**
     * The waiting time up to which the countdown holds, in milliseconds.
     */
    private static final long HOLD_LIMIT_MILLISECONDS = 90_000L;

    /**
     * Creates a {@link ReconnectWaitRule} instance.
     */
    public ReconnectWaitRule() {
    }

    /**
     * Tells whether the countdown holds at its count, asked at every receive that waits for overdue players while the dialog shows. A held count
     * does not reach zero, so the dialog does not offer the drop of the awaited players.
     *
     * @param links        the connection states of the awaited players and observers
     * @param waitedMillis the time since the last receive that took every turn, in milliseconds
     * @return {@code true} if an awaited player has no connection and the wait is below the hold limit, {@code false} otherwise
     */
    @Override
    public boolean holdsCountdown(@NotNull List<@NotNull WaitingLink> links, long waitedMillis) {
        if (waitedMillis >= HOLD_LIMIT_MILLISECONDS) {
            return false;
        }

        for (WaitingLink link : links) {
            if (link != WaitingLink.CONNECTED) {
                return true;
            }
        }

        return false;
    }
}
