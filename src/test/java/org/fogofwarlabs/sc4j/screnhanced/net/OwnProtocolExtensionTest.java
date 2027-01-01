package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomJoin;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.session.InputExchange;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkRules;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Checks that {@link OwnProtocolExtension} puts a Beacon.Link network on the engine lobby and protocol with large maps, where the host refuses
 * joiners that run the SC:R mod, and keeps the native lobby on other networks.
 */
final class OwnProtocolExtensionTest {
    private static final int ENHANCED_JOIN_VERSION = 0xE005;
    private static final @NotNull String ROOM_NAME = "s4jownprotocol";
    private static final @NotNull String MAP_FILE_NAME = "melee.chk";
    private static final @NotNull String MAP_NAME = "melee";
    private static final int HUMAN_SLOTS = 2;
    private static final long MAP_SEED = 11L;

    /**
     * A network without games and without a Beacon.Link session, whose game socket discards its datagrams.
     */
    private static final class SilentNetwork implements NetworkProvider {
        @Override
        public @NotNull List<ListedGame> getGames() {
            return List.of();
        }

        @Override
        public @Nullable ListedGame getConnectedGame() {
            return null;
        }

        @Override
        public ProviderSession.@Nullable JoinState getConnectionFailure() {
            return null;
        }

        @Override
        public boolean isReadyToStart() {
            return true;
        }

        @Override
        public @Nullable LinkFailure getFailure() {
            return null;
        }

        @Override
        public void setPresence(@NotNull LanRecord record) {
        }

        @Override
        public void setGame(@NotNull LanRecord record, int port) {
        }

        @Override
        public void withdraw(@NotNull String name) {
        }

        @Override
        public @NotNull GameProxySocket openGameSocket(int port) {
            return GameProxySocket.open(new DatagramLink<>() {
                @Override
                public int getMaximumDatagramLength() {
                    return UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH;
                }

                @Override
                public void send(@NotNull ByteBuffer datagram, @NotNull NetworkAddress target) {
                }

                @Override
                public @Nullable NetworkAddress receive(@NotNull ByteBuffer buffer) {
                    return null;
                }

                @Override
                public void close() {
                }
            }, port);
        }

        @Override
        public void connect(@NotNull ListedGame game) {
        }

        @Override
        public void update() {
        }

        @Override
        public void close() {
        }
    }

    @Test
    void create_rules_should_give_a_beacon_link_network_rollback_standard_waiting_times_and_large_maps() throws Exception {
        try (LinkRoomScenario scenario = new LinkRoomScenario();
             BeaconLinkProvider provider = scenario.openProvider(LinkRoomScenario.createIdentity(LinkRoomScenario.ENHANCED_MOD_ID),
                                                                 LinkRoomScenario.openEndpoint())) {
            ScrNetworkRules rules = ScrNetworkExtensionUtils.createRules(provider.getBeaconLinkSession());

            Assertions.assertNotNull(rules, "the mod's services name the extension");

            SessionRules sessionRules = rules.getSessionRules();

            Assertions.assertEquals(InputExchange.TICK_STAMPED, sessionRules.getInputExchange());
            Assertions.assertEquals(Set.of(InputMode.DELAY, InputMode.ROLLBACK), sessionRules.getAllowedModes());
            Assertions.assertEquals(SessionRules.DEFAULT_MAXIMUM_DELAY, sessionRules.getMaximumDelay());
            Assertions.assertEquals(SessionRules.DEFAULT_HASH_INTERVAL, sessionRules.getHashInterval());
            Assertions.assertSame(WaitingTimes.STANDARD, rules.getWaitingTimes());
            Assertions.assertEquals(OwnProtocolExtension.MAXIMUM_MAP_LENGTH, rules.getMaximumMapLength());
        }
    }

    @Test
    void create_rules_should_keep_the_native_session_on_a_network_without_beacon_link() {
        Assertions.assertNull(new OwnProtocolExtension().createRules(null));
        Assertions.assertNull(ScrNetworkExtensionUtils.createRules(new SilentNetwork().getBeaconLinkSession()));
    }

    @Test
    void beacon_link_opens_an_engine_room_client_and_another_network_the_native_lobby(@TempDir @NotNull Path folder) throws Exception {
        Path mapPath = Files.write(folder.resolve(MAP_FILE_NAME), LinkRoomScenario.createScenarioData(HUMAN_SLOTS, 0, MAP_SEED));
        MapFolders maps = new MapFolders(List.of(LocalFolder.of(folder)), LocalFolder.of(folder));

        try (LinkRoomScenario scenario = new LinkRoomScenario()) {
            EngineRoomClient<?> client = scenario.openClient("link", LinkRoomScenario.openEndpoint(), folder);

            Assertions.assertInstanceOf(BeaconLinkProvider.class, client.getNetwork());
            Assertions.assertEquals(OwnProtocolExtension.MAXIMUM_MAP_LENGTH, client.getMaps().getMaximumMapLength(), "the room receives large maps");
        }

        try (ScrRoomClient client = ScrRoomClients.open(TestWorkUtils.getScope(), "lan", new SilentNetwork(), maps,
                                                        TestModAccess.createAllowing(folder).getFiles())) {
            LanClient lanClient = Assertions.assertInstanceOf(LanClient.class, client);
            ChkFile scenario = ChkFile.parseTolerant(Files.readAllBytes(mapPath));

            lanClient.host(ROOM_NAME, ScrRoomClient.HostedMap.read(LocalFile.of(mapPath), scenario, MAP_NAME), RoomGameOptions.MELEE,
                           GameSpeed.FASTEST);

            LanLobby lobby = lanClient.getLobby();

            Assertions.assertNotNull(lobby);
            Assertions.assertEquals(ENHANCED_JOIN_VERSION, LanLobby.JOIN_VERSION, "SC:R Enhanced's own LAN join version");
        }
    }

    @Test
    void beacon_link_room_should_refuse_a_plain_scr_joiner(@TempDir @NotNull Path folder) throws Exception {
        Path hostFolder = Files.createDirectories(folder.resolve("host"));
        Path mapPath = Files.write(hostFolder.resolve(MAP_FILE_NAME), LinkRoomScenario.createScenarioData(HUMAN_SLOTS, 0, MAP_SEED));

        try (LinkRoomScenario scenario = new LinkRoomScenario()) {
            EngineRoomClient<?> host = scenario.openClient("host", LinkRoomScenario.openEndpoint(), hostFolder);
            EngineRoomClient<?> searcher = scenario.openClient("searcher", LinkRoomScenario.openEndpoint(),
                                                               Files.createDirectories(folder.resolve("searcher")));

            host.host(ROOM_NAME, ScrRoomClient.HostedMap.read(LocalFile.of(mapPath), ChkFile.parseTolerant(Files.readAllBytes(mapPath)), MAP_NAME),
                      RoomGameOptions.MELEE, GameSpeed.FASTEST);
            scenario.findGame(searcher, ROOM_NAME);

            FoundRoom<LinkParticipant> found = this.findRoom((BeaconLinkProvider) searcher.getNetwork());

            try (BeaconLinkProvider plain = scenario.openProvider(LinkRoomScenario.createIdentity(LinkRoomScenario.SCR_MOD_ID),
                                                                  LinkRoomScenario.openEndpoint());
                 LinkRoomDirectory directory = new LinkRoomDirectory(plain.getNetwork())) {
                LinkRoomJoin join = directory.join(found, "");

                scenario.runUntil(() -> join.findRefusal() != null, "the host refuses the plain SC:R joiner");

                Assertions.assertEquals(JoinRefusal.MOD_ID, join.findRefusal());
            }
        }
    }


    /**
     * Finds the test's room among the rooms a Beacon.Link network found.
     */
    private @NotNull FoundRoom<LinkParticipant> findRoom(@NotNull BeaconLinkProvider provider) {
        for (FoundRoom<LinkParticipant> room : provider.getRooms()) {
            if (room.getDescription().getRoomName().equals(ROOM_NAME)) {
                return room;
            }
        }

        return Assertions.fail("The room " + ROOM_NAME + " is not found");
    }
}
