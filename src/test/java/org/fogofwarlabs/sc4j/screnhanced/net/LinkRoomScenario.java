package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.EndpointSettings;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Runs SC:R Enhanced room clients ({@link ScrRoomClients#open}) on a Beacon.Link node on 127.0.0.1 in real time: the protocol clock follows the
 * real time, and every step polls the node and the sessions and runs the network of every client of the scenario once.
 */
final class LinkRoomScenario implements AutoCloseable {
    /**
     * The mod ids of SC:R Enhanced's and the SC:R mod's session identities.
     */
    static final @NotNull String ENHANCED_MOD_ID = "scr-enhanced";
    static final @NotNull String SCR_MOD_ID = "scr";

    private static final @NotNull String MOD_VERSION = "1.0.0";

    private static final long PHASE_LIMIT_MILLISECONDS = 120_000L;
    private static final long POLL_PAUSE_MILLISECONDS = 1L;

    /**
     * The generated scenario: tileset, size, human slots whose players choose the race, and a section of random bytes that sets the map's size.
     */
    private static final int TILESET = 1;
    private static final int MAP_DIMENSION = 128;
    private static final int HUMAN_OWNER = 6;
    private static final int SELECTABLE_RACE = 5;
    private static final int FORCE_SECTION_SIZE = 20;
    private static final int SECTION_HEADER_SIZE = 8;
    private static final @NotNull String FILLER_SECTION = "SC4J";

    /**
     * Creates the session identity of a mod of the scenario's engine version.
     *
     * @param modId the mod id
     * @return the created {@link SessionIdentity} instance
     */
    static @NotNull SessionIdentity createIdentity(@NotNull String modId) {
        return ClientScenario.createIdentity(ClientScenario.ENGINE_VERSION, modId, MOD_VERSION);
    }

    /**
     * Opens a UDP endpoint on a free port of 127.0.0.1.
     *
     * @return the opened endpoint
     * @throws IOException if the socket cannot be opened
     */
    static @NotNull UdpDatagramEndpoint openEndpoint() throws IOException {
        return UdpDatagramEndpoint.open(new EndpointSettings.Builder(NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT)).build());
    }

    /**
     * Creates the raw scenario file of a generated map: the first slots are human slots whose players choose the race, the others unused, and
     * a section of random bytes makes the file larger.
     *
     * @param humanSlots   the number of human slots, {@code 1..8}
     * @param fillerLength the length of the section of random bytes
     * @param seed         the seed of the random bytes
     * @return the scenario bytes
     */
    static byte @NotNull [] createScenarioData(int humanSlots, int fillerLength, long seed) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] owners = new byte[LobbyTable.RECORDS];
        byte[] races = new byte[LobbyTable.RECORDS];
        byte[] filler = new byte[fillerLength];

        for (int slot = 0; slot < humanSlots; slot++) {
            owners[slot] = (byte) HUMAN_OWNER;
            races[slot]  = (byte) SELECTABLE_RACE;
        }

        new Random(seed).nextBytes(filler);

        writeSection(data, ChkFile.TILESET_SECTION, ByteBuffer.allocate(Short.BYTES).order(ByteOrder.LITTLE_ENDIAN).putShort((short) TILESET).array());
        writeSection(data, ChkFile.DIMENSIONS_SECTION, ByteBuffer.allocate(2 * Short.BYTES)
                                                                 .order(ByteOrder.LITTLE_ENDIAN)
                                                                 .putShort((short) MAP_DIMENSION)
                                                                 .putShort((short) MAP_DIMENSION)
                                                                 .array());
        writeSection(data, ChkFile.OWNER_SECTION, owners);
        writeSection(data, ChkFile.RACE_SECTION, races);
        writeSection(data, ChkFile.FORCE_SECTION, new byte[FORCE_SECTION_SIZE]);
        writeSection(data, FILLER_SECTION, filler);

        return data.toByteArray();
    }

    private static void writeSection(@NotNull ByteArrayOutputStream data, @NotNull String name, byte @NotNull [] payload) {
        ByteBuffer header = ByteBuffer.allocate(SECTION_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        header.put(name.getBytes(StandardCharsets.US_ASCII)).putInt(payload.length);
        data.writeBytes(header.array());
        data.writeBytes(payload);
    }

    /**
     * Returns the player id of a room client's player in its room: the participant number of its member.
     *
     * @param client the client
     * @return the player id, or {@code -1} outside a room or before the member arrived
     */
    static int findPlayerId(@NotNull EngineRoomClient<?> client) {
        EngineGameRoom room = client.getRoom();
        RoomMember member = room == null ? null : room.getLobby().findLocalMember();

        return member == null ? -1 : member.getPeer().getNumber();
    }

    /**
     * Finds a room a client lists.
     */
    private static @Nullable ListedGame findListedGame(@NotNull ScrRoomClient client, @NotNull String roomName) {
        for (ListedGame game : client.getGames()) {
            if (game.getInformation().getName().equals(roomName)) {
                return game;
            }
        }

        return null;
    }


    private final @NotNull ClientScenario link;
    private final @NotNull PeerSocket node;
    private final @NotNull List<@NotNull ScrRoomClient> clients;

    private final long realStart;
    private final long protocolStart;

    /**
     * Creates a {@link LinkRoomScenario} instance with one node and no clients.
     *
     * @throws IOException if the node cannot be opened
     */
    LinkRoomScenario() throws IOException {
        this.link    = new ClientScenario();
        this.node    = this.link.openNode(ClientScenario.createNodeConfiguration());
        this.clients = new ArrayList<>();

        this.realStart     = System.nanoTime();
        this.protocolStart = this.link.getClock().getEpochMillis();
    }

    /**
     * @return the Beacon.Link scenario of the node and the sessions
     */
    @NotNull ClientScenario getLink() {
        return this.link;
    }

    /**
     * Opens a Beacon.Link session of a session identity on an endpoint and waits until it registers at the node.
     *
     * @param identity the session identity
     * @param endpoint the session's endpoint, which the session closes
     * @return the network over the session, which knows the session's identity
     * @throws IOException if a socket fails
     */
    @NotNull BeaconLinkProvider openProvider(@NotNull SessionIdentity identity, @NotNull DatagramEndpoint endpoint) throws IOException {
        BeaconLinkClient session = this.link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(this.node)), endpoint);

        this.link.await(() -> session.findObservedAddress() != null, "the session registers");

        return new BeaconLinkProvider(session, identity);
    }

    /**
     * Opens an SC:R Enhanced session on an endpoint and its room client, which the scenario runs from then on.
     *
     * @param name     the player's name
     * @param endpoint the session's endpoint, which the session closes
     * @param maps     the player's map folder, which also receives the downloaded maps
     * @return the room client: an engine room client, as SC:R Enhanced plays Beacon.Link games on the engine protocol
     * @throws IOException if a socket fails
     */
    @NotNull EngineRoomClient<?> openClient(@NotNull String name, @NotNull DatagramEndpoint endpoint, @NotNull Path maps) throws IOException {
        BeaconLinkProvider provider = this.openProvider(createIdentity(ENHANCED_MOD_ID), endpoint);
        LocalFolder folder = LocalFolder.of(maps);
        ScrRoomClient client = ScrRoomClients.open(TestWorkUtils.getScope(), name, provider, new MapFolders(List.of(folder), folder),
                                                   TestModAccess.createAllowing(maps).getFiles());

        this.clients.add(client);

        return Assertions.assertInstanceOf(EngineRoomClient.class, client);
    }

    /**
     * Runs the scenario once: the protocol clock moves to the real time, the node and the sessions are polled, and every client runs its
     * network.
     *
     * @throws IOException if a socket fails
     */
    void step() throws IOException {
        long target = this.protocolStart + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - this.realStart);

        if (target > this.link.getClock().getEpochMillis()) {
            this.link.getClock().advance(target - this.link.getClock().getEpochMillis());
        }

        this.link.pollAll();

        for (ScrRoomClient client : this.clients) {
            client.update();
        }
    }

    /**
     * Runs the scenario until a condition holds, at most {@value #PHASE_LIMIT_MILLISECONDS} ms of real time.
     *
     * @param condition   the condition
     * @param description the condition's text in the failure
     * @throws IOException          if a socket fails
     * @throws InterruptedException if the thread is interrupted
     */
    void runUntil(@NotNull BooleanSupplier condition, @NotNull String description) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PHASE_LIMIT_MILLISECONDS);

        while (!condition.getAsBoolean()) {
            Assertions.assertTrue(System.nanoTime() < deadline, () -> "not reached in time: " + description);
            this.step();
            Thread.sleep(POLL_PAUSE_MILLISECONDS);
        }
    }

    /**
     * Runs the scenario until a client lists a room.
     *
     * @param client   the client
     * @param roomName the room's name
     * @return the listed room
     * @throws IOException          if a socket fails
     * @throws InterruptedException if the thread is interrupted
     */
    @NotNull ListedGame findGame(@NotNull ScrRoomClient client, @NotNull String roomName) throws IOException, InterruptedException {
        ListedGame[] listed = new ListedGame[1];

        this.runUntil(() -> {
            listed[0] = findListedGame(client, roomName);

            return listed[0] != null;
        }, client.getPlayerName() + " lists the room " + roomName);

        return listed[0];
    }

    /**
     * Lets a client join a listed room and runs the scenario until the client is in the room.
     *
     * @param client   the client
     * @param roomName the room's name
     * @throws IOException          if a socket fails
     * @throws InterruptedException if the thread is interrupted
     */
    void join(@NotNull EngineRoomClient<?> client, @NotNull String roomName) throws IOException, InterruptedException {
        client.join(this.findGame(client, roomName));
        this.runUntil(() -> {
            EngineGameRoom room = client.getRoom();
            int playerId = findPlayerId(client);

            Assertions.assertNotEquals(ScrRoomClient.State.FAILED, client.getState(), () -> "the join failed: " + client.getJoinFailure());

            return client.getState() == ScrRoomClient.State.LOBBY && room != null && playerId >= 0 && room.getPlayerSlot(playerId) >= 0;
        }, client.getPlayerName() + " enters the room " + roomName);
    }


    /**
     * Closes every client and the Beacon.Link scenario.
     */
    @Override
    public void close() {
        for (ScrRoomClient client : this.clients) {
            client.close();
        }

        this.link.close();
    }
}
