package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMapState;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.net.room.EngineGameRoom;
import org.fogofwarlabs.sc4j.scr.net.room.EngineRoomClient;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Checks that in a Beacon.Link room with lost and reordered datagrams, joiners, one of them leaving and joining again during its download, end
 * with the map, every room shows every player and the host sees every download complete.
 */
final class LinkLobbyLossTest {
    private static final @NotNull String ROOM_NAME = "s4jlossyroom";
    private static final @NotNull String MAP_FILE_NAME = "lossy map.chk";
    private static final @NotNull String MAP_NAME = "lossy map";
    private static final int MAP_FILLER_LENGTH = 8_000_000;
    private static final long MAP_SEED = 17L;
    private static final long LOSS_SEED = 23L;
    private static final int CLIENTS = 4;
    private static final int REJOINING_CLIENT = 2;
    private static final int LOSS_PERCENT = 5;
    private static final int HOLD_PERCENT = 5;
    private static final int COMPLETE_PERCENT = 100;
    private static final int PERCENT = 100;

    /**
     * Loses and reorders the datagrams a client sends once losses are on: a held datagram goes out after the next one.
     */
    private static final class LossyEndpoint implements DatagramEndpoint {
        private final @NotNull DatagramEndpoint endpoint;

        private final @NotNull Random random;
        private boolean lossy;

        private byte @Nullable [] held;
        private @Nullable InetSocketAddress heldTarget;

        private LossyEndpoint(@NotNull DatagramEndpoint endpoint, long seed) {
            this.endpoint = endpoint;

            this.random = new Random(seed);
            this.lossy  = false;

            this.held       = null;
            this.heldTarget = null;
        }

        @Override
        public @NotNull InetSocketAddress getLocalAddress() throws IOException {
            return this.endpoint.getLocalAddress();
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.endpoint.getMaximumDatagramLength();
        }

        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull InetSocketAddress target) throws IOException {
            int choice = this.random.nextInt(PERCENT);

            if (this.lossy && choice < LOSS_PERCENT) {
                datagram.position(datagram.limit());

                return;
            }

            if (this.lossy && choice < LOSS_PERCENT + HOLD_PERCENT && this.held == null) {
                byte[] bytes = new byte[datagram.remaining()];

                datagram.get(bytes);
                this.held       = bytes;
                this.heldTarget = target;

                return;
            }

            this.endpoint.send(datagram, target);

            byte[] bytes = this.held;
            InetSocketAddress heldAt = this.heldTarget;

            if (bytes != null && heldAt != null) {
                this.held       = null;
                this.heldTarget = null;
                this.endpoint.send(ByteBuffer.wrap(bytes), heldAt);
            }
        }

        @Override
        public @Nullable InetSocketAddress receive(@NotNull ByteBuffer buffer) throws IOException {
            return this.endpoint.receive(buffer);
        }

        @Override
        public void close() throws IOException {
            this.endpoint.close();
        }
    }

    /**
     * Tells whether every room settled: each client is in the room with the map and sees every client's player in a slot, and the host sees
     * every member's map at {@value #COMPLETE_PERCENT} percent.
     */
    private static boolean isSettled(@NotNull List<@NotNull EngineRoomClient<?>> clients) {
        EngineGameRoom host = clients.getFirst().getRoom();

        if (host == null || !host.isMapTransferComplete()) {
            return false;
        }

        for (EngineRoomClient<?> client : clients) {
            EngineGameRoom room = client.getRoom();

            if (room == null || client.getState() != ScrRoomClient.State.LOBBY || client.getMapPath() == null) {
                return false;
            }

            for (EngineRoomClient<?> other : clients) {
                int player = LinkRoomScenario.findPlayerId(other);

                if (player < 0 || room.getPlayerSlot(player) < 0 || (room == host && room.getDownloadPercent(player) != COMPLETE_PERCENT)) {
                    return false;
                }
            }
        }

        return true;
    }


    @Test
    void joiners_download_the_map_and_see_every_player_in_a_lossy_room(@TempDir @NotNull Path folder) throws Exception {
        byte[] contents = LinkRoomScenario.createScenarioData(CLIENTS, MAP_FILLER_LENGTH, MAP_SEED);
        Path hostMaps = Files.createDirectories(folder.resolve("host"));
        Path mapPath = Files.write(hostMaps.resolve(MAP_FILE_NAME), contents);
        List<EngineRoomClient<?>> clients = new ArrayList<>();

        try (LinkRoomScenario scenario = new LinkRoomScenario()) {
            for (int index = 0; index < CLIENTS; index++) {
                LossyEndpoint endpoint = new LossyEndpoint(UdpDatagramEndpoint.open(new InetSocketAddress(ClientScenario.LOOPBACK, 0)),
                                                           LOSS_SEED + index);
                Path maps = index == 0 ? hostMaps : Files.createDirectories(folder.resolve("joiner" + index));

                clients.add(scenario.openClient("player" + index, endpoint, maps));
                endpoint.lossy = true;
            }

            clients.getFirst().host(ROOM_NAME, ScrRoomClient.HostedMap.read(mapPath, ChkFile.parseTolerant(contents), MAP_NAME),
                                    RoomGameOptions.MELEE, GameSpeed.FASTEST);

            for (int index = 1; index < CLIENTS; index++) {
                scenario.join(clients.get(index), ROOM_NAME);
            }

            EngineRoomClient<?> rejoining = clients.get(REJOINING_CLIENT);
            EngineGameRoom left = rejoining.getRoom();
            RoomMember leaving = left == null ? null : left.getLobby().getLocalMember();

            Assertions.assertNotNull(leaving);
            Assertions.assertNotEquals(LobbyMapState.PRESENT, leaving.getMapState(), "the joiner leaves during its download");

            rejoining.leave();
            scenario.join(rejoining, ROOM_NAME);
            scenario.runUntil(() -> isSettled(clients), "every room settles");

            for (int index = 1; index < CLIENTS; index++) {
                Path downloaded = clients.get(index).getMapPath();

                Assertions.assertNotNull(downloaded);
                Assertions.assertArrayEquals(contents, Files.readAllBytes(downloaded));
            }
        }
    }
}
