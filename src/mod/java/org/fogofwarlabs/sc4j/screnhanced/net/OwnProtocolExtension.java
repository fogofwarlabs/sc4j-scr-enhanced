package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * Plays the games of a Beacon.Link network on the SC4J engine's network protocol: the rooms run on the engine lobby, which also transfers maps
 * up to {@link #MAXIMUM_MAP_LENGTH}, and the games on the engine's network game with tick-stamped inputs in delay or rollback mode
 * ({@link #RULES}), which waits for a silent player by the engine's standard waiting times ({@link WaitingTimes#STANDARD}). Each machine
 * chooses its own delay and mode by the engine's adaptive delay policy; a game that cannot snapshot runs in delay mode. Every member of such a
 * room runs SC:R Enhanced, as the room refuses a joiner of another session identity. A network without a Beacon.Link session keeps the native
 * lobby and session.
 */
public final class OwnProtocolExtension implements ScrNetworkExtension {
    /**
     * The rules of the games on a Beacon.Link network: tick-stamped inputs in delay or rollback mode, with the engine's default longest delay,
     * depth and hash interval.
     */
    public static final @NotNull SessionRules RULES = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY,
                                                                               EnumSet.of(InputMode.DELAY, InputMode.ROLLBACK),
                                                                               SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS,
                                                                               SessionRules.DEFAULT_HASH_INTERVAL);
    /**
     * The longest map a joiner of a room on a Beacon.Link network receives, in bytes: 2 GiB, the largest map SC:R Enhanced reads.
     */
    public static final long MAXIMUM_MAP_LENGTH = 2L << 30;

    /**
     * Creates an {@link OwnProtocolExtension} instance.
     */
    public OwnProtocolExtension() {
    }

    /**
     * Creates the rules of the engine session the games of a network run on. A network with session rules hosts and joins its games in the
     * engine's room lobby and plays them on the engine's network game; a network without keeps the native lobby and the native Storm session.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return {@link #RULES} for a network with a Beacon.Link session, {@code null} otherwise
     */
    @Override
    public @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        return provider.getBeaconLinkSession() == null ? null : RULES;
    }

    /**
     * Creates the waiting times of the engine games of a network that has session rules ({@link #createSessionRules}): when an awaited
     * participant is overdue, when a person may drop it and when it is dropped by itself, per connection state.
     * <p>
     * With the standard times a connected but silent player may be dropped by a person after
     * {@link WaitingTimes#STANDARD_CONNECTED_DROP_REQUEST_MILLIS} ms and is never dropped by itself; a reconnecting player may be dropped at
     * once and is dropped by itself after {@link WaitingTimes#STANDARD_CONNECTING_DROP_MILLIS} ms; a disconnected player may be dropped at once
     * and is dropped by itself after {@link WaitingTimes#STANDARD_DISCONNECTED_DROP_MILLIS} ms.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return {@link WaitingTimes#STANDARD} for a network with a Beacon.Link session, {@code null} otherwise
     */
    @Override
    public @Nullable WaitingTimes createWaitingTimes(@NotNull NetworkProvider provider) {
        return provider.getBeaconLinkSession() == null ? null : WaitingTimes.STANDARD;
    }

    /**
     * Returns the longest map a joiner of an engine room of a network that has session rules ({@link #createSessionRules}) receives. The
     * native lobby's map transfer keeps its own limit.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return {@link #MAXIMUM_MAP_LENGTH} for a network with a Beacon.Link session, {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH} otherwise
     */
    @Override
    public long getMaximumMapLength(@NotNull NetworkProvider provider) {
        return provider.getBeaconLinkSession() == null ? ScrNetworkExtension.super.getMaximumMapLength(provider) : MAXIMUM_MAP_LENGTH;
    }
}
