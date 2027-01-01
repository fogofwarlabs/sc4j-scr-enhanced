package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffect;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.transport.SimulatedLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.DelayChoice;
import org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy;
import org.fogofwarlabs.sc4j.engine.session.InputExchange;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionStatistics;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePluginSystem;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.net.room.ScrNetworkGameFactory;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptInputPlugin;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptManifest;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptStorageUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Checks that SC:R Enhanced session games with a map script over uneven lossy links, in rollback or mixed modes, with cooldown pauses or with the
 * delay policy of the network games, match the same game on a perfect network in hashes, replay, presented effects and script state.
 */
@RequiresInstallation
final class RollbackSessionGameTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String PACKED_MAP_NAME = "rollback-blood-bath.scm";
    private static final @NotNull String MAIN_NAME = "main.js";
    private static final @NotNull String MANIFEST = "{\"name\": \"Rollback\", \"main\": \"" + MAIN_NAME + "\", \"api\": \"1\"}";
    private static final int SEED = 0x7A11;

    /**
     * The script: local code sends the frame over a channel every 15 frames and plays a local sound every 20 frames, at frames that differ by
     * player, and sends a vote for a chat line; shared code prints and plays a sound for every value it receives and prints a script random
     * number every 40 frames.
     */
    private static final @NotNull String SCRIPT = """
                                                  var received = 0;
                                                  var total = 0;
                                                  var localFrames = 0;
                                                  var localSends = 0;
                                                  var localSounds = 0;
                                                  var votes = 0;
                                                  var values = sync.createChannel(function (player, value) {
                                                      if (typeof value === 'number') {
                                                          received++;
                                                          total += value;
                                                          game.print('ES got ' + player.getName() + ' ' + value);
                                                          display.sound.playAt(23, Position.of(64 + 32 * player.getId(), 64));
                                                      }
                                                  });
                                                  function onFrame(frame) {
                                                      if (frame % 40 === 0) {
                                                          game.print('ES frame ' + frame + ' ' + random.nextInt(1000));
                                                      }
                                                  }
                                                  function onLocalFrame(frame) {
                                                      var player = local.getPlayer();
                                                      localFrames++;
                                                      if (player === null) {
                                                          return;
                                                      }
                                                      if ((frame + 5 * player.getId()) % 15 === 0) {
                                                          localSends++;
                                                          values.send(frame);
                                                      }
                                                      if ((frame + 7 * player.getId()) % 20 === 0) {
                                                          localSounds++;
                                                          display.sound.playAt(24, Position.of(32, 32 + 32 * player.getId()));
                                                      }
                                                  }
                                                  function onLocalChat(event) {
                                                      if (event.getText() === 'vote') {
                                                          votes++;
                                                          values.send(1000 + localFrames);
                                                          event.consume();
                                                      }
                                                  }
                                                  """;
    /**
     * The script of the pause game: the first player's local code requests a pause at frame 100 and again at frame 150, which the cooldown
     * refuses, and the second player's at frame 300.
     */
    private static final @NotNull String PAUSE_SCRIPT = """
                                                        var requested = {};
                                                        var pauses = {player1: [100, 150], player2: [300]};
                                                        function onLocalFrame(frame) {
                                                            var player = local.getPlayer();
                                                            if (player === null) {
                                                                return;
                                                            }
                                                            var frames = pauses[player.getName()] || [];
                                                            if (frames.indexOf(frame) >= 0 && requested[frame] === undefined) {
                                                                requested[frame] = true;
                                                                local.requestPause();
                                                            }
                                                        }
                                                        """;

    private static final int PEER_COUNT = 3;
    private static final int TICKS = 360;
    private static final int PAUSE_GAME_TICKS = 640;
    /**
     * The tick after which the chat line reaches the second peer's script.
     */
    private static final int CHAT_TICK = 200;
    private static final int CHAT_PEER = 1;
    private static final @NotNull String CHAT_LINE = "vote";

    /**
     * The pausing peers with the frame from which their pause is due, and the ticks each pause lasts until its player resumes.
     */
    private static final int @NotNull [] PAUSING_PEERS = {0, 1};
    private static final int @NotNull [] PAUSE_FRAMES = {100, 300};
    private static final int PAUSE_TICKS = 100;

    private static final long BASE_LATENCY_MILLIS = 20L;
    private static final long LATENCY_STEP_MILLIS = 20L;
    private static final int LATENCY_STEPS = 3;
    private static final long JITTER_MILLIS = 25L;
    private static final int LOSS_PERCENT = 10;
    private static final long LINK_SEED = 0xE7_2026_1209L;

    private static final @NotNull String GAME_NAME = "rollback";
    private static final int @NotNull [] PLAYER_IDS = {0, 1, 2};
    /**
     * The remaining time of a recorded sound that a rollback has not stopped.
     */
    private static final long SOUND_REMAINING_NANOS = Long.MAX_VALUE;

    private static final @NotNull String TEXT = "text ";
    private static final @NotNull String PAUSE = "pause ";
    private static final @NotNull String LATENCY = "latency ";
    private static final @NotNull String TRIGGER_SOUND = "trigger sound ";
    private static final @NotNull String SOUND = "sound ";
    private static final @NotNull String TRANSMISSION = "transmission ";
    private static final @NotNull String OUTCOME = "outcome ";

    private static final @NotNull String GOT_TEXT = " ES got ";
    private static final @NotNull String PAUSED = " true";

    /**
     * Tracks the pause of one peer's player: the tick at which the peer saw the pause, and whether its player asked to resume.
     */
    private static final class PauseTrack {
        private int pausedTick;
        private boolean resumed;

        private PauseTrack() {
            this.pausedTick = -1;
            this.resumed    = false;
        }
    }

    /**
     * Records what a peer presents and the sounds it plays, and calls the game plugins for every played frame.
     */
    private static final class RecordingSink implements PresentationSink, SoundPlayer {
        private final @NotNull Game game;
        private final @NotNull List<@NotNull String> played;
        private final @NotNull List<@NotNull String> cancelled;

        private RecordingSink(@NotNull Game game) {
            this.game      = game;
            this.played    = new ArrayList<>();
            this.cancelled = new ArrayList<>();
        }

        /**
         * @return what the sink presented and kept, sorted: every presentation it played less those a rollback cancelled
         */
        private @NotNull List<@NotNull String> getPresented() {
            List<String> presented = new ArrayList<>(this.played);

            for (String line : this.cancelled) {
                presented.remove(line);
            }

            Collections.sort(presented);

            return presented;
        }


        private @NotNull Handle record(@NotNull String line) {
            this.played.add(line);

            return () -> this.cancelled.add(line);
        }

        @Override
        public void presentText(@NotNull TextReport report) {
            this.played.add(TEXT + report.getKind() + " " + new String(report.getText(), StandardCharsets.ISO_8859_1));
        }

        @Override
        public void recheckPlacement() {
        }

        @Override
        public void leavePlacement() {
        }

        @Override
        public void leaveModes() {
        }

        @Override
        public void framePlayed(int frame) {
            for (ScrGamePlugin plugin : this.game.getGamePlugins().getPlugins()) {
                plugin.onFramePlayed(frame);
            }
        }

        @Override
        public void applyInterfaceWrite(int mouseButtons, int chatMode, int gluePalette, int displayedButtonSet) {
        }

        @Override
        public void moveView(int screenX, int screenY, int mouseX, int mouseY) {
        }

        @Override
        public void presentTriggerEvent(int kind, int first, int second, int third, int fourth) {
        }

        @Override
        public @NotNull Handle playTriggerSound(byte @NotNull [] path) {
            return this.record(TRIGGER_SOUND + new String(path, StandardCharsets.ISO_8859_1));
        }

        @Override
        public @NotNull Handle showTransmission(int unitType, int positionX, int positionY, int durationMilliseconds) {
            return this.record(TRANSMISSION + unitType + " " + positionX + " " + positionY + " " + durationMilliseconds);
        }

        @Override
        public void presentMinimapPing(int player, int positionX, int positionY) {
        }

        @Override
        public void presentCommandError(CommandErrorEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
        }

        @Override
        public void presentAttackAlert(int owner, int poolIndex, @Nullable PresentedUnit unit, int positionX, int positionY) {
        }

        @Override
        public void presentNotification(NotificationEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
        }

        @Override
        public void presentPauseNotice(@NotNull PauseNotice notice) {
            this.played.add(PAUSE + notice.getSlot() + " " + notice.isPaused());
        }

        @Override
        public void presentLatencyNotice(@NotNull LatencyNotice notice) {
            this.played.add(LATENCY + notice.getSlot() + " " + notice.getLatency());
        }

        @Override
        public void presentOutcome(int outcome) {
            this.played.add(OUTCOME + outcome);
        }

        @Override
        public @NotNull SoundPlayback play(@NotNull SoundEffect effect) {
            String line = SOUND + effect.getSound() + " " + effect.getX() + " " + effect.getY();

            this.played.add(line);

            return new RecordedPlayback(this, line);
        }
    }

    /**
     * A sound the recording player started: a rollback that cancels it stops it.
     */
    private static final class RecordedPlayback implements SoundPlayback {
        private final @NotNull RecordingSink sink;
        private final @NotNull String line;

        private boolean stopped;

        private RecordedPlayback(@NotNull RecordingSink sink, @NotNull String line) {
            this.sink = sink;
            this.line = line;

            this.stopped = false;
        }

        @Override
        public long getRemainingNanos() {
            return this.stopped ? 0L : SOUND_REMAINING_NANOS;
        }

        @Override
        public void stop() {
            if (!this.stopped) {
                this.stopped = true;
                this.sink.cancelled.add(this.line);
            }
        }
    }

    /**
     * Prepares every peer's runtime as a client does before the game starts: a recording sink, which also plays the sounds of an engine sound
     * effect listener.
     */
    private static final class RecordingSetup implements SessionMapGameScenario.PeerSetup {
        private final @NotNull List<@NotNull RecordingSink> sinks;

        private RecordingSetup() {
            this.sinks = new ArrayList<>();
        }

        /**
         * @param peer the peer's index in execution order
         * @return what the peer presented and kept, sorted
         */
        private @NotNull List<@NotNull String> getPresented(int peer) {
            return this.sinks.get(peer).getPresented();
        }


        @Override
        public void prepare(int peer, @NotNull ReplayRuntime runtime) {
            RecordingSink sink = new RecordingSink(runtime.getGame());

            runtime.setPresentationSink(sink);
            runtime.getSimulation().addTickListener(new SoundEffectListener(runtime.getSimulation().getEffects(), sink));
            this.sinks.add(sink);
        }
    }

    /**
     * Packs a main script into the installed four-player map.
     */
    private static @NotNull Path packMap(@NotNull Path folder, @NotNull String mainSource) throws IOException {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);
        ScriptPackage scriptPackage = ScriptPackage.create(ScriptManifest.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)),
                                                           Map.of(MAIN_NAME, mainSource.getBytes(StandardCharsets.UTF_8)), Map.of());
        Path packedMap = folder.resolve(PACKED_MAP_NAME);

        Files.write(packedMap, ScriptStorageUtils.writePackage(Files.readAllBytes(map), MAP_NAME, scriptPackage, false));

        return packedMap;
    }

    /**
     * @return the transport timing of the Enhanced network games
     */
    private static @NotNull TransportTimeouts createTimeouts() {
        return new ScrNetworkGameFactory<NetworkAddress>(WaitingTimes.STANDARD).getTimeouts();
    }

    /**
     * Gives the links of a simulated network mixed one-way latencies, jitter and loss; the latency of each direction depends on both peers.
     *
     * @return the network
     */
    private static @NotNull SimulatedLockstepNetwork setConditions(@NotNull SimulatedLockstepNetwork network) {
        for (int source = 0; source < PEER_COUNT; source++) {
            for (int target = 0; target < PEER_COUNT; target++) {
                if (source != target) {
                    long latencyMillis = BASE_LATENCY_MILLIS + LATENCY_STEP_MILLIS * ((source + 2 * target) % LATENCY_STEPS);

                    network.setConditions(network.getPeers().get(source), network.getPeers().get(target),
                                          new LinkConditions(latencyMillis, JITTER_MILLIS, LOSS_PERCENT));
                }
            }
        }

        return network;
    }

    private static @NotNull List<@NotNull DelayChoice> createChoices(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) {
        List<DelayChoice> choices = new ArrayList<>();

        for (int index = 0; index < delays.length; index++) {
            choices.add(new DelayChoice(delays[index], modes[index]));
        }

        return choices;
    }

    private static @NotNull InputMode @NotNull [] createModes(@NotNull InputMode mode) {
        InputMode[] modes = new InputMode[PEER_COUNT];

        Arrays.fill(modes, mode);

        return modes;
    }

    /**
     * Starts a game over the simulated links of the Enhanced network games, each peer with a fixed delay and mode.
     */
    private static @NotNull SessionMapGameScenario startOverLinks(@NotNull GameData gameData, @NotNull Path map,
                                                                  @NotNull List<@NotNull DelayChoice> choices,
                                                                  @NotNull RecordingSetup setup) throws IOException {
        SessionMapGameScenario game = SessionMapGameScenario.startMeleeOverLinks(gameData, map, PLAYER_IDS, SEED, GAME_NAME, choices,
                                                                                 createTimeouts(), LINK_SEED, setup);

        setConditions(game.getNetwork());

        return game;
    }

    /**
     * Closes every peer's game, whose plugins close their map scripts, and the simulated network of a game over links.
     */
    private static void close(@Nullable SessionMapGameScenario scenario, boolean overLinks) {
        if (scenario == null) {
            return;
        }

        for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
            scenario.getGame(peer).getEngineGame().close();
        }

        if (overLinks) {
            scenario.getNetwork().close();
        }
    }

    /**
     * @return the snapshot bytes of a peer's game plugins, the graphics observers among them, local state included
     */
    private static byte @NotNull [] capturePluginState(@NotNull SessionMapGameScenario scenario, int peer) throws IOException {
        return SystemSnapshotScenario.captureSnapshot(scenario.getGame(peer).getEngineGame().getSystem(ScrGamePluginSystem.KEY));
    }

    /**
     * Delivers the chat line to the script of the chat peer once it ran the chat tick, as the client does between game loops.
     */
    private static void deliverChat(@NotNull SessionMapGameScenario scenario, int peer, boolean @NotNull [] delivered) {
        if (peer != CHAT_PEER || delivered[0] || scenario.getSession(peer).getTick() < CHAT_TICK) {
            return;
        }

        for (ScrGamePlugin plugin : scenario.getGame(peer).getGamePlugins().getPlugins()) {
            if (plugin instanceof ScriptInputPlugin input) {
                delivered[0] = true;

                Assertions.assertTrue(input.onChatInput(CHAT_LINE), "the script's local chat hook consumes the line");
            }
        }
    }

    /**
     * Lets the player of a pausing peer resume its own pause {@value #PAUSE_TICKS} ticks after the peer saw it.
     */
    private static void resumeOwnPause(@NotNull SessionMapGameScenario scenario, int peer, @NotNull PauseTrack @NotNull [] tracks) {
        int index = Arrays.binarySearch(PAUSING_PEERS, peer);

        if (index < 0) {
            return;
        }

        PauseTrack track = tracks[index];
        int tick = scenario.getSession(peer).getTick();

        if (track.pausedTick < 0) {
            if (scenario.getLiveGame(peer).isPaused() && scenario.getGame(peer).getCurrentFrame() >= PAUSE_FRAMES[index]) {
                track.pausedTick = tick;
            }
        } else if (!track.resumed && tick >= track.pausedTick + PAUSE_TICKS) {
            track.resumed = true;
            scenario.getLiveGame(peer).requestResume();
        }
    }

    /**
     * Plays a game over the simulated links and the same game on the perfect network in delay mode with the same delays, settles both and
     * checks that every peer confirmed the same hashes, recorded the same replay, presented the same effects and texts and holds the same state
     * of its game plugins, local state included, as the peer of the reference game, and that the game over the simulated links rolled back.
     */
    private static void assertReferenceGame(@NotNull Path folder, int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) throws IOException {
        Path map = packMap(folder, SCRIPT);

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            RecordingSetup recording = new RecordingSetup();
            RecordingSetup referenceRecording = new RecordingSetup();
            SessionMapGameScenario game = null;
            SessionMapGameScenario reference = null;

            try {
                game      = startOverLinks(gameData, map, createChoices(delays, modes), recording);
                reference = SessionMapGameScenario.startMelee(gameData, map, PLAYER_IDS, SEED, GAME_NAME,
                                                              createChoices(delays, createModes(InputMode.DELAY)), referenceRecording);

                assertReferenceGame(game, recording, reference, referenceRecording);
            } finally {
                close(game, true);
                close(reference, false);
            }
        }
    }

    /**
     * Plays and settles both games and checks them as {@link #assertReferenceGame(Path, int[], InputMode[])} describes.
     */
    private static void assertReferenceGame(@NotNull SessionMapGameScenario game, @NotNull RecordingSetup recording,
                                            @NotNull SessionMapGameScenario reference,
                                            @NotNull RecordingSetup referenceRecording) throws IOException {
        boolean[] delivered = new boolean[1];
        boolean[] referenceDelivered = new boolean[1];

        game.setStepAction(peer -> deliverChat(game, peer, delivered));
        game.runTicks(TICKS);
        game.settle();

        reference.setStepAction(peer -> deliverChat(reference, peer, referenceDelivered));
        reference.runTicks(TICKS);
        reference.settle();

        Assertions.assertTrue(delivered[0] && referenceDelivered[0]);
        Assertions.assertTrue(game.getNetwork().getLostCount() > 0, "the links lose datagrams");

        int rollbacks = 0;
        int mispredictions = 0;

        for (int peer = 0; peer < PEER_COUNT; peer++) {
            SessionStatistics statistics = game.getSession(peer).getStatistics();
            long frames = reference.getGame(peer).getCurrentFrame();
            List<String> presented = referenceRecording.getPresented(peer);

            rollbacks += statistics.getRollbackCount();
            mispredictions += statistics.getMispredictionCount();

            Assertions.assertEquals(TICKS - 1, game.getConfirmedHashes(peer).size(), "peer " + peer);
            Assertions.assertEquals(reference.getConfirmedHashes(peer), game.getConfirmedHashes(peer), "peer " + peer);
            Assertions.assertEquals(frames, game.getGame(peer).getCurrentFrame(), "peer " + peer);
            Assertions.assertArrayEquals(reference.getLiveGame(peer).writeReplay(frames, 0), game.getLiveGame(peer).writeReplay(frames, 0),
                                         "peer " + peer);
            Assertions.assertArrayEquals(reference.getLiveGame(0).writeReplay(frames, 0), game.getLiveGame(peer).writeReplay(frames, 0),
                                         "peer " + peer);
            Assertions.assertEquals(presented, recording.getPresented(peer), "peer " + peer);
            Assertions.assertTrue(presented.stream().anyMatch(line -> line.startsWith(SOUND)), "peer " + peer + " " + presented);
            Assertions.assertTrue(presented.stream().anyMatch(line -> line.contains(GOT_TEXT)), "peer " + peer + " " + presented);
            Assertions.assertArrayEquals(capturePluginState(reference, peer), capturePluginState(game, peer), "peer " + peer);
            Assertions.assertEquals(0, game.getLiveGame(peer).getNetworkEvents().getDesyncCount(), "peer " + peer);
        }

        Assertions.assertTrue(rollbacks > 0, "the game rolls back");
        Assertions.assertTrue(mispredictions > 0, "the predictions miss the channel values");
    }

    /**
     * Plays the pause game over the simulated links and on the perfect network, settles both and checks that the players paused at the same
     * ticks, and that every peer confirmed the same hashes, recorded the same replay, presented the same effects, two pause notices among them,
     * and holds the same pause rule state as the peer of the reference game.
     */
    private static void assertPauseGame(@NotNull SessionMapGameScenario game, @NotNull RecordingSetup recording,
                                        @NotNull SessionMapGameScenario reference,
                                        @NotNull RecordingSetup referenceRecording) throws IOException {
        PauseTrack[] tracks = {new PauseTrack(), new PauseTrack()};
        PauseTrack[] referenceTracks = {new PauseTrack(), new PauseTrack()};

        game.setStepAction(peer -> resumeOwnPause(game, peer, tracks));
        game.runTicks(PAUSE_GAME_TICKS);
        game.settle();

        reference.setStepAction(peer -> resumeOwnPause(reference, peer, referenceTracks));
        reference.runTicks(PAUSE_GAME_TICKS);
        reference.settle();

        int rollbacks = 0;
        byte[] rule = SystemSnapshotScenario.captureSnapshot(reference.getLiveGame(0).getPauseRule());

        for (int index = 0; index < PAUSING_PEERS.length; index++) {
            Assertions.assertTrue(tracks[index].resumed && referenceTracks[index].resumed, "pausing peer " + index);
            Assertions.assertEquals(referenceTracks[index].pausedTick, tracks[index].pausedTick, "pausing peer " + index);
        }

        for (int peer = 0; peer < PEER_COUNT; peer++) {
            long frames = reference.getGame(peer).getCurrentFrame();
            List<String> presented = referenceRecording.getPresented(peer);

            rollbacks += game.getSession(peer).getStatistics().getRollbackCount();

            Assertions.assertFalse(game.getLiveGame(peer).isPaused(), "peer " + peer);
            Assertions.assertEquals(PAUSE_GAME_TICKS - 1, game.getConfirmedHashes(peer).size(), "peer " + peer);
            Assertions.assertEquals(reference.getConfirmedHashes(peer), game.getConfirmedHashes(peer), "peer " + peer);
            Assertions.assertEquals(frames, game.getGame(peer).getCurrentFrame(), "peer " + peer);
            Assertions.assertArrayEquals(reference.getLiveGame(peer).writeReplay(frames, 0), game.getLiveGame(peer).writeReplay(frames, 0),
                                         "peer " + peer);
            Assertions.assertEquals(presented, recording.getPresented(peer), "peer " + peer);
            Assertions.assertEquals(2, presented.stream().filter(line -> line.endsWith(PAUSED)).count(), "peer " + peer + " " + presented);
            Assertions.assertArrayEquals(rule, SystemSnapshotScenario.captureSnapshot(game.getLiveGame(peer).getPauseRule()), "peer " + peer);
            Assertions.assertEquals(0, game.getLiveGame(peer).getNetworkEvents().getDesyncCount(), "peer " + peer);
        }

        Assertions.assertTrue(rollbacks > 0, "the pauses make the game roll back");
    }

    /**
     * Plays a game, settles it and checks that every machine confirmed the same hashes and recorded the same replay, and that they rolled back.
     */
    private static void assertSameGame(@NotNull SessionMapGameScenario game) {
        boolean[] delivered = new boolean[1];

        game.setStepAction(peer -> deliverChat(game, peer, delivered));
        game.runTicks(TICKS);
        game.settle();

        long frames = game.getGame(0).getCurrentFrame();
        int hashCount = game.getConfirmedHashes(0).size();
        int rollbacks = 0;

        Assertions.assertTrue(hashCount > 0);

        for (int peer = 0; peer < PEER_COUNT; peer++) {
            rollbacks += game.getSession(peer).getStatistics().getRollbackCount();

            Assertions.assertEquals(game.getConfirmedHashes(0), game.getConfirmedHashes(peer), "peer " + peer);
            Assertions.assertEquals(frames, game.getGame(peer).getCurrentFrame(), "peer " + peer);
            Assertions.assertArrayEquals(game.getLiveGame(0).writeReplay(frames, 0), game.getLiveGame(peer).writeReplay(frames, 0), "peer " + peer);
            Assertions.assertEquals(0, game.getLiveGame(peer).getNetworkEvents().getDesyncCount(), "peer " + peer);
        }

        Assertions.assertTrue(rollbacks > 0, "the machines start in rollback mode and roll back");
    }


    @Test
    void rollback_game_with_a_script_over_uneven_links_matches_the_game_on_a_perfect_network(@TempDir @NotNull Path folder) throws IOException {
        assertReferenceGame(folder, new int[]{1, 1, 2}, createModes(InputMode.ROLLBACK));
    }

    @Test
    void mixed_mode_game_with_a_script_over_uneven_links_matches_the_game_on_a_perfect_network(@TempDir @NotNull Path folder) throws IOException {
        assertReferenceGame(folder, new int[]{1, 3, 2}, new InputMode[]{InputMode.ROLLBACK, InputMode.DELAY, InputMode.ROLLBACK});
    }

    @Test
    void cooldown_pause_rule_over_uneven_links_matches_the_game_on_a_perfect_network(@TempDir @NotNull Path folder) throws IOException {
        Path map = packMap(folder, PAUSE_SCRIPT);
        int[] delays = {1, 2, 1};

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            RecordingSetup recording = new RecordingSetup();
            RecordingSetup referenceRecording = new RecordingSetup();
            SessionMapGameScenario game = null;
            SessionMapGameScenario reference = null;

            try {
                game      = startOverLinks(gameData, map, createChoices(delays, createModes(InputMode.ROLLBACK)), recording);
                reference = SessionMapGameScenario.startMelee(gameData, map, PLAYER_IDS, SEED, GAME_NAME,
                                                              createChoices(delays, createModes(InputMode.DELAY)), referenceRecording);

                assertPauseGame(game, recording, reference, referenceRecording);
            } finally {
                close(game, true);
                close(reference, false);
            }
        }
    }

    @Test
    void machines_with_the_delay_policy_of_the_network_games_play_the_same_game(@TempDir @NotNull Path folder) throws IOException {
        Path map = packMap(folder, SCRIPT);
        List<DelayPolicy> policies = new ArrayList<>();

        for (int index = 0; index < PEER_COUNT; index++) {
            policies.add(new ScrNetworkGameFactory<NetworkAddress>(WaitingTimes.STANDARD).createDelayPolicy());
        }

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            SessionMapGameScenario game = null;

            try {
                game = SessionMapGameScenario.startMeleeOverLinks(gameData, map, PLAYER_IDS, SEED, GAME_NAME, OwnProtocolExtension.RULES, policies,
                                                                  peers -> setConditions(new SimulatedLockstepNetwork(
                                                                          peers, InputExchange.TICK_STAMPED, createTimeouts(), LINK_SEED
                                                                  )),
                                                                  new RecordingSetup());

                assertSameGame(game);
            } finally {
                close(game, true);
            }
        }
    }
}
