package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkRules;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * Plays the games of a Beacon.Link network on the SC4J engine's network protocol: the rooms run on the engine lobby, which also transfers maps
 * up to {@link #MAXIMUM_MAP_LENGTH}, and the games on the engine's network game with tick-stamped inputs in delay or rollback mode
 * ({@link #RULES}), which waits for a silent player by the engine's standard waiting times ({@link WaitingTimes#STANDARD}). Each machine
 * chooses its own delay and mode by the engine's adaptive delay policy; a game that cannot snapshot runs in delay mode. Every member of such a
 * room runs SC:R Enhanced, as the room refuses a joiner of another session identity. A network without a Beacon.Link session keeps the native
 * lobby and session with a join version of SC:R Enhanced ({@link #JOIN_VERSION}), so its lobbies refuse other players too.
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
     * The LAN join version of SC:R Enhanced: the version {@code 5} of StarCraft: Remastered with the high byte {@code 0xE0}.
     */
    public static final int JOIN_VERSION = 0xE005;

    /**
     * Creates an {@link OwnProtocolExtension} instance.
     */
    public OwnProtocolExtension() {
    }

    /**
     * Finds the LAN join version of the mod: a host refuses a joiner of another version ({@link LanLobby#JOIN_VERSION}). A mod with a simulation
     * extension gives a version of its own ({@link ScrSimulationExtension}). The method is called once, when the first lobby opens.
     *
     * @return {@link #JOIN_VERSION}
     */
    @Override
    public @NotNull Integer findJoinVersion() {
        return JOIN_VERSION;
    }

    /**
     * Creates the rules of the games of a network that run on the engine. A network with rules hosts and joins its games in the engine's room
     * lobby and plays them on the engine's network game; a network without keeps the native lobby and the native Storm session. Engine rooms
     * need a Beacon.Link session: the local network keeps the native lobby and session with any rules.
     * <p>
     * With the standard waiting times a connected but silent player may be dropped by a person after
     * {@link WaitingTimes#STANDARD_CONNECTED_DROP_REQUEST_MILLIS} ms and is never dropped by itself; a reconnecting player may be dropped at
     * once and is dropped by itself after {@link WaitingTimes#STANDARD_CONNECTING_DROP_MILLIS} ms; a disconnected player may be dropped at once
     * and is dropped by itself after {@link WaitingTimes#STANDARD_DISCONNECTED_DROP_MILLIS} ms.
     *
     * @param session the Beacon.Link session of the network the client lists, hosts and joins its games on, or {@code null} for the local network
     * @return {@link #RULES} with {@link WaitingTimes#STANDARD} and {@link #MAXIMUM_MAP_LENGTH}, or {@code null} without a session
     */
    @Override
    public @Nullable ScrNetworkRules createRules(@Nullable BeaconLinkSession session) {
        return session == null ? null : new ScrNetworkRules(RULES, WaitingTimes.STANDARD, MAXIMUM_MAP_LENGTH);
    }
}
