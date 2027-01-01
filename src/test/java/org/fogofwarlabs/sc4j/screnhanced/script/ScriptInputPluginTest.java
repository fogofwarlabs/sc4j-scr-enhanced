package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptLogOutput;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Checks that {@link ScriptInputPlugin} passes the local keys, mouse buttons, wheel turns, chat lines and played frames to the local hooks, keeps
 * the local information, the zoom, the camera lock and the pause switches to local code, and calls no local hook in a replay or without a submitter or a
 * script.
 */
final class ScriptInputPluginTest {
    private static final int KEY_Q = 0x51;
    private static final int KEY_W = 0x57;

    private static final int UNIT_CAPACITY = 16;

    private static final long SEED = 1;
    /**
     * A step limit that an endless loop of shared code reaches at once, which stops the script.
     */
    private static final int STOP_STEP_LIMIT = 100_000;

    /**
     * The zoom and the zoom limits of the client's game view in {@link RecordingCameraZoom}.
     */
    private static final float CLIENT_ZOOM = 1.25f;
    private static final float CLIENT_MINIMUM_ZOOM = 0.5f;
    private static final float CLIENT_MAXIMUM_ZOOM = 1.75f;

    private static final @NotNull String MANIFEST = "{\"name\": \"Test\", \"main\": \"main.js\", \"api\": \"1\"}";
    /**
     * Logs every local event and consumes the presses of Q, the right button, the wheel turns away from the player and the chat lines that
     * start with {@code !}, which it also sends on a channel.
     */
    private static final @NotNull String SCRIPT = """
                                                  var channel = sync.createChannel(function () {});
                                                  function describe(event) {
                                                      return event.getMousePosition() + ' ' + event.isShift() + ' ' + event.isControl() + ' ' + event.isAlt();
                                                  }
                                                  function onLocalKeyDown(event) {
                                                      log.info('key down ' + event.getKey().getName() + ' ' + describe(event));
                                                      if (event.getKey() === Key.Q) {
                                                          event.consume();
                                                      }
                                                  }
                                                  function onLocalKeyUp(event) {
                                                      log.info('key up ' + event.getKey().getName() + ' ' + describe(event));
                                                      event.consume();
                                                  }
                                                  function onLocalMouseDown(event) {
                                                      log.info('mouse down ' + event.getButton().getName() + ' ' + describe(event));
                                                      if (event.getButton() === MouseButton.Right) {
                                                          event.consume();
                                                      }
                                                  }
                                                  function onLocalMouseWheel(event) {
                                                      log.info('wheel ' + event.getDelta() + ' ' + describe(event));
                                                      if (event.getDelta() > 0) {
                                                          event.consume();
                                                      }
                                                  }
                                                  function onLocalChat(event) {
                                                      log.info('chat ' + event.getText() + ' ' + event.isConsumed());
                                                      if (event.getText().charAt(0) === '!') {
                                                          event.consume();
                                                          channel.send(event.getText());
                                                      }
                                                  }
                                                  """;
    /**
     * Logs the local information on every played frame; at frame 2 it moves the local screen and sends the frame on a channel.
     */
    private static final @NotNull String FRAME_SCRIPT = """
                                                        var channel = sync.createChannel(function () {});
                                                        function onLocalFrame(frame) {
                                                            log.info('frame ' + frame + ' ' + local.getPlayer() + ' ' + local.isReplay() + ' ' + local.isChatOpen() + ' ' +
                                                                     local.getScreenPosition() + ' ' + local.getMousePosition() + ' ' + local.getSelection().length);
                                                            if (frame === 2) {
                                                                log.info('moved ' + local.setScreenPosition(Position.of(96, 5000)) + ' ' + local.getScreenPosition());
                                                                channel.send(frame);
                                                            }
                                                        }
                                                        """;
    /**
     * Reads the local information in shared code (the top level, {@code onStart}, {@code onFrame} and {@code core}) and in {@code onLocalFrame}.
     */
    private static final @NotNull String SHARED_SCRIPT = """
                                                         var results = [];
                                                         function attempt(name, read) {
                                                             try {
                                                                 read();
                                                                 results.push(name + ' read');
                                                             } catch (error) {
                                                                 results.push(name + ' ' + error.name);
                                                             }
                                                         }
                                                         attempt('top', function () { return local.getPlayer(); });
                                                         function onStart() {
                                                             attempt('start', function () { return local.isReplay(); });
                                                             attempt('core', function () { return core.local.getScreenX(); });
                                                         }
                                                         function onFrame(frame) {
                                                             attempt('frame', function () { return local.getSelection(); });
                                                             attempt('screen', function () { return local.setScreenPosition(Position.of(0, 0)); });
                                                             log.info(results.join(', '));
                                                         }
                                                         function onLocalFrame(frame) {
                                                             attempt('local frame', function () { return local.getMousePosition(); });
                                                             log.info(results.join(', '));
                                                         }
                                                         """;
    /**
     * Locks the edge scroll, the minimap and the zoom at local frame 1, releases the zoom at local frame 2 and logs two of the inputs at every
     * local frame; shared code stops the script at frame 3 with an endless loop.
     */
    private static final @NotNull String CAMERA_SCRIPT = """
                                                         function onFrame(frame) {
                                                             if (frame === 3) {
                                                                 for (;;) {}
                                                             }
                                                         }
                                                         function onLocalFrame(frame) {
                                                             if (frame === 1) {
                                                                 local.setCameraInputEnabled(CameraInput.EdgeScroll, false);
                                                                 local.setCameraInputEnabled(CameraInput.Minimap, false);
                                                                 local.setCameraInputEnabled(CameraInput.Zoom, false);
                                                             } else if (frame === 2) {
                                                                 local.setCameraInputEnabled(CameraInput.Zoom, true);
                                                             }
                                                             var edge = local.isCameraInputEnabled(CameraInput.EdgeScroll);
                                                             var zoom = local.isCameraInputEnabled(CameraInput.Zoom);
                                                             log.info('frame ' + frame + ' ' + edge + ' ' + zoom);
                                                         }
                                                         """;
    /**
     * Calls the camera lock in shared code, with a wrong id, kind or switch, and in local code.
     */
    private static final @NotNull String CAMERA_CHECK_SCRIPT = """
                                                               var results = [];
                                                               function attempt(name, call) {
                                                                   try {
                                                                       results.push(name + ' ' + call());
                                                                   } catch (error) {
                                                                       results.push(name + ' ' + error.name);
                                                                   }
                                                               }
                                                               function onFrame(frame) {
                                                                   attempt('set', function () {
                                                                       return local.setCameraInputEnabled(CameraInput.Zoom, false);
                                                                   });
                                                                   attempt('read', function () {
                                                                       return core.local.isCameraInputEnabled(4);
                                                                   });
                                                                   log.info(results.splice(0).join(', '));
                                                               }
                                                               function onLocalFrame(frame) {
                                                                   attempt('id', function () {
                                                                       return core.local.setCameraInputEnabled(5, false);
                                                                   });
                                                                   attempt('kind', function () {
                                                                       return local.setCameraInputEnabled(Key.Q, false);
                                                                   });
                                                                   attempt('enabled', function () {
                                                                       return local.setCameraInputEnabled(CameraInput.Zoom, 1);
                                                                   });
                                                                   attempt('lock', function () {
                                                                       return core.local.setCameraInputEnabled(3, false);
                                                                   });
                                                                   attempt('read', function () {
                                                                       return local.isCameraInputEnabled(CameraInput.Hotkeys);
                                                                   });
                                                                   log.info(results.splice(0).join(', '));
                                                               }
                                                               """;
    /**
     * Reads and sets the zoom in shared code and in local code, at once, beyond the zoom limits and eased, and with a wrong zoom or duration.
     */
    private static final @NotNull String ZOOM_SCRIPT = """
                                                       var results = [];
                                                       function attempt(name, call) {
                                                           try {
                                                               results.push(name + ' ' + call());
                                                           } catch (error) {
                                                               results.push(name + ' ' + error.name);
                                                           }
                                                       }
                                                       function onFrame(frame) {
                                                           attempt('shared', function () {
                                                               return local.setZoom(2);
                                                           });
                                                           log.info(results.splice(0).join(', '));
                                                       }
                                                       function onLocalFrame(frame) {
                                                           attempt('zoom', function () {
                                                               return local.getZoom() + ' ' + local.getMinimumZoom() + ' ' + local.getMaximumZoom();
                                                           });
                                                           attempt('set', function () {
                                                               return local.setZoom(1.5);
                                                           });
                                                           attempt('large', function () {
                                                               return local.setZoom(1e39);
                                                           });
                                                           attempt('small', function () {
                                                               return local.setZoom(1e-50);
                                                           });
                                                           attempt('eased', function () {
                                                               return local.setZoom(0.5, 1500);
                                                           });
                                                           attempt('zero', function () {
                                                               return local.setZoom(0);
                                                           });
                                                           attempt('duration', function () {
                                                               return local.setZoom(1, -1);
                                                           });
                                                           attempt('number', function () {
                                                               return local.setZoom(NaN);
                                                           });
                                                           log.info(results.splice(0).join(', '));
                                                       }
                                                       """;
    /**
     * Calls the pause switches in shared code, with a wrong switch, and in local code, where it allows the keys to reach the hooks in a pause and
     * keeps the pointer at the resume.
     */
    private static final @NotNull String PAUSE_SWITCH_SCRIPT = """
                                                               var results = [];
                                                               function attempt(name, call) {
                                                                   try {
                                                                       results.push(name + ' ' + call());
                                                                   } catch (error) {
                                                                       results.push(name + ' ' + error.name);
                                                                   }
                                                               }
                                                               function onFrame(frame) {
                                                                   attempt('keys', function () {
                                                                       return local.setKeyInputWhilePaused(true);
                                                                   });
                                                                   attempt('pointer', function () {
                                                                       return core.local.isPointerRecentredAtResume();
                                                                   });
                                                                   log.info(results.splice(0).join(', '));
                                                               }
                                                               function onLocalFrame(frame) {
                                                                   attempt('start', function () {
                                                                       return local.isKeyInputWhilePaused() + ' ' + local.isPointerRecentredAtResume();
                                                                   });
                                                                   attempt('switch', function () {
                                                                       return local.setPointerRecentredAtResume(0);
                                                                   });
                                                                   local.setKeyInputWhilePaused(true);
                                                                   local.setPointerRecentredAtResume(false);
                                                                   attempt('set', function () {
                                                                       return local.isKeyInputWhilePaused() + ' ' + local.isPointerRecentredAtResume();
                                                                   });
                                                                   log.info(results.splice(0).join(', '));
                                                               }
                                                               """;

    /**
     * Records the zooms set on a game view whose zoom is {@link #CLIENT_ZOOM} once it is known.
     */
    private static final class RecordingCameraZoom implements ScrCameraZoom {
        private final @NotNull List<String> zooms;

        private boolean known;

        private RecordingCameraZoom() {
            this.zooms = new ArrayList<>();

            this.known = false;
        }

        @Override
        public boolean isKnown() {
            return this.known;
        }

        @Override
        public float getZoom() {
            return CLIENT_ZOOM;
        }

        @Override
        public float getMinimumZoom() {
            return CLIENT_MINIMUM_ZOOM;
        }

        @Override
        public float getMaximumZoom() {
            return CLIENT_MAXIMUM_ZOOM;
        }

        @Override
        public void setZoom(float zoom, long durationMilliseconds) {
            this.zooms.add(zoom + " " + durationMilliseconds);
        }
    }

    /**
     * Records the submitted commands.
     */
    private static final class RecordingSubmitter implements ScrModCommandSubmitter {
        private final @NotNull List<byte[]> commands;

        private RecordingSubmitter() {
            this.commands = new ArrayList<>();
        }

        @Override
        public boolean submitModCommand(byte @NotNull [] data) {
            this.commands.add(data.clone());

            return true;
        }
    }

    /**
     * Creates a game without game data and with an empty unit pool.
     */
    private static @NotNull Game createGame() {
        Game game = TestGameUtils.createGame();

        game.getUnitSystem().initializeUnitPool(UNIT_CAPACITY);

        return game;
    }

    /**
     * Creates a started map script of the input script over a game without game data; its info messages go to a list.
     */
    private static @NotNull MapScript startScript(@NotNull List<String> messages) throws IOException {
        return startScript(messages, createGame(), SCRIPT);
    }

    /**
     * Creates a started map script of a script over a game; its info messages go to a list.
     */
    private static @NotNull MapScript startScript(@NotNull List<String> messages, @NotNull Game game, @NotNull String source) throws IOException {
        return startScript(messages, game, source, MapScript.STEP_LIMIT);
    }

    /**
     * Creates a started map script of a script over a game with a step limit; its info messages go to a list.
     */
    private static @NotNull MapScript startScript(@NotNull List<String> messages, @NotNull Game game, @NotNull String source, long stepLimit) throws IOException {
        ScriptPackage scriptPackage = ScriptPackage.create(ScriptManifest.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)),
                                                           Map.of("main.js", source.getBytes(StandardCharsets.UTF_8)), Map.of());
        ScriptLogOutput logOutput = (level, moduleName, message) -> messages.add(level == LogLevel.INFO ? message : level + " " + message);
        MapScript script = MapScript.create(TestScriptHostUtils.getHost(), scriptPackage, game, ScriptResources.EMPTY, SEED, stepLimit, logOutput);

        script.start();

        return script;
    }


    @Test
    void local_hooks_receive_the_keys_buttons_and_chat_lines_and_consume_when_asked() throws IOException {
        List<String> messages = new ArrayList<>();

        try (MapScript script = startScript(messages)) {
            RecordingSubmitter submitter = new RecordingSubmitter();
            LocalView view = new LocalView();
            ScriptInputPlugin plugin = new ScriptInputPlugin(() -> script, () -> submitter, view);

            Assertions.assertFalse(plugin.onKeyInput(new ScrKeyInput(KEY_W, true, ScrInputModifiers.SHIFT)), "a key the hook does not consume");

            view.setView(640, 320, 100, 50);

            Assertions.assertTrue(plugin.onKeyInput(new ScrKeyInput(KEY_Q, true, ScrInputModifiers.CONTROL | ScrInputModifiers.ALT)));
            Assertions.assertTrue(plugin.onKeyInput(new ScrKeyInput(KEY_Q, false, 0)), "a consumed release is reported as consumed");
            Assertions.assertFalse(plugin.onMouseInput(new ScrMouseInput(ScrMouseInput.Button.LEFT, true, 0, 10, 20)));
            Assertions.assertTrue(plugin.onMouseInput(new ScrMouseInput(ScrMouseInput.Button.RIGHT, true, ScrInputModifiers.SHIFT, 300, 200)));
            Assertions.assertFalse(plugin.onMouseInput(new ScrMouseInput(ScrMouseInput.Button.RIGHT, false, 0, 300, 200)), "no up hook");
            Assertions.assertTrue(plugin.onMouseWheelInput(new ScrMouseWheelInput(1, ScrInputModifiers.CONTROL, 30, 40)));
            Assertions.assertFalse(plugin.onMouseWheelInput(new ScrMouseWheelInput(-0.5, 0, 30, 40)));
            Assertions.assertFalse(plugin.onChatInput("hello"));
            Assertions.assertTrue(plugin.onChatInput("!ready"));
            Assertions.assertEquals(List.of("key down W null true false false",
                                            "key down Q (740, 370) false true true",
                                            "key up Q (740, 370) false false false",
                                            "mouse down Left (10, 20) false false false",
                                            "mouse down Right (300, 200) true false false",
                                            "wheel 1 (30, 40) false true false",
                                            "wheel -0.5 (30, 40) false false false",
                                            "chat hello false",
                                            "chat !ready false"), messages);
            Assertions.assertEquals(1, submitter.commands.size(), "the hook's send is submitted at once");
            Assertions.assertFalse(script.getGame().isReadOnly(), "the game is writable again after a local hook");
        }
    }

    @Test
    void a_game_without_a_submitter_or_a_script_calls_no_local_hook() throws IOException {
        List<String> messages = new ArrayList<>();

        try (MapScript script = startScript(messages)) {
            RecordingSubmitter submitter = new RecordingSubmitter();
            ScriptInputPlugin replay = new ScriptInputPlugin(() -> script, () -> null, new LocalView());
            ScriptInputPlugin withoutScript = new ScriptInputPlugin(() -> null, () -> submitter, new LocalView());

            Assertions.assertFalse(replay.onKeyInput(new ScrKeyInput(KEY_Q, true, 0)));
            Assertions.assertFalse(replay.onMouseInput(new ScrMouseInput(ScrMouseInput.Button.RIGHT, true, 0, 1, 1)));
            Assertions.assertFalse(replay.onMouseWheelInput(new ScrMouseWheelInput(1, 0, 1, 1)));
            Assertions.assertFalse(replay.onChatInput("!ready"));
            Assertions.assertFalse(withoutScript.onKeyInput(new ScrKeyInput(KEY_Q, true, 0)));
            Assertions.assertFalse(withoutScript.onChatInput("!ready"));
            Assertions.assertEquals(List.of(), messages);
            Assertions.assertEquals(List.of(), submitter.commands);
        }
    }

    @Test
    void on_local_frame_reads_the_local_information_and_moves_only_the_local_screen() throws IOException {
        List<String> messages = new ArrayList<>();
        Game game = createGame();

        try (MapScript script = startScript(messages, game, FRAME_SCRIPT)) {
            RecordingSubmitter submitter = new RecordingSubmitter();
            LocalView view = game.getInterfaceLink().getLocalView();
            ScriptInputPlugin plugin = new ScriptInputPlugin(() -> script, () -> submitter, view);

            plugin.onFramePlayed(1);

            view.setView(640, 320, 100, 50);
            view.setScreenGeometry(640, 480, LocalView.calculatePlayViewRows(480), 2000, 1000);
            view.takeWritten();
            game.getInterfaceLink().getLocalInterface().setChatMode(1);

            long stateHash = game.getEngineGame().computeStateHash();

            plugin.onFramePlayed(2);

            Assertions.assertEquals(List.of("frame 1 null false false null null 0",
                                            "frame 2 null false true (640, 320) (740, 370) 0",
                                            "moved true (96, 1000)"), messages);
            Assertions.assertEquals(96, view.getScreenX(), "the local screen moved, clamped to the map");
            Assertions.assertEquals(1000, view.getScreenY());
            Assertions.assertTrue(view.takeWritten(), "the client applies the move");
            Assertions.assertEquals(stateHash, game.getEngineGame().computeStateHash(), "the game state did not change");
            Assertions.assertEquals(1, submitter.commands.size(), "the hook's send is submitted at once");
            Assertions.assertFalse(script.getGame().isReadOnly(), "the game is writable again after a local hook");
        }
    }

    @Test
    void a_replay_calls_on_local_frame_without_a_local_player_and_drops_its_sends() throws IOException {
        List<String> messages = new ArrayList<>();
        Game game = createGame();

        try (MapScript script = startScript(messages, game, FRAME_SCRIPT)) {
            RecordingSubmitter submitter = new RecordingSubmitter();
            ScriptInputPlugin replay = new ScriptInputPlugin(() -> script, () -> null, game.getInterfaceLink().getLocalView());

            game.setReplayPlayback(true);
            replay.onFramePlayed(2);
            script.submitCommands(submitter);

            Assertions.assertEquals(List.of("frame 2 null true false null null 0", "moved false null"), messages);
            Assertions.assertFalse(replay.onKeyInput(new ScrKeyInput(KEY_Q, true, 0)), "a replay calls no input hook");
            Assertions.assertEquals(List.of(), submitter.commands, "a replay drops the sends of onLocalFrame");
        }
    }

    @Test
    void shared_code_cannot_read_the_local_information() throws IOException {
        List<String> messages = new ArrayList<>();
        Game game = createGame();

        try (MapScript script = startScript(messages, game, SHARED_SCRIPT)) {
            ScriptInputPlugin plugin = new ScriptInputPlugin(() -> script, () -> null, game.getInterfaceLink().getLocalView());

            script.runFrame(1);
            plugin.onFramePlayed(1);

            Assertions.assertEquals(List.of("top TypeError, start TypeError, core TypeError, frame TypeError, screen TypeError",
                                            "top TypeError, start TypeError, core TypeError, frame TypeError, screen TypeError, local frame read"),
                                    messages);
        }
    }

    @Test
    void local_code_locks_the_camera_input_and_the_lock_stays_after_the_script_stops() throws IOException {
        List<String> messages = new ArrayList<>();
        Game game = createGame();

        try (MapScript script = startScript(messages, game, CAMERA_SCRIPT, STOP_STEP_LIMIT)) {
            ScriptInputPlugin plugin = new ScriptInputPlugin(() -> script, () -> null, game.getInterfaceLink().getLocalView());

            for (ScrCameraInput input : ScrCameraInput.values()) {
                Assertions.assertFalse(plugin.isCameraInputBlocked(input), input::name);
            }

            plugin.onFramePlayed(1);

            Assertions.assertTrue(plugin.isCameraInputBlocked(ScrCameraInput.EDGE_SCROLL));
            Assertions.assertFalse(plugin.isCameraInputBlocked(ScrCameraInput.KEY_SCROLL));
            Assertions.assertTrue(plugin.isCameraInputBlocked(ScrCameraInput.MINIMAP));
            Assertions.assertFalse(plugin.isCameraInputBlocked(ScrCameraInput.HOTKEYS));
            Assertions.assertTrue(plugin.isCameraInputBlocked(ScrCameraInput.ZOOM));

            plugin.onFramePlayed(2);

            Assertions.assertFalse(plugin.isCameraInputBlocked(ScrCameraInput.ZOOM), "released");

            script.runFrame(3);
            plugin.onFramePlayed(3);

            Assertions.assertTrue(script.isStopped());
            Assertions.assertTrue(plugin.isCameraInputBlocked(ScrCameraInput.EDGE_SCROLL), "the lock stays as last set");
            Assertions.assertTrue(plugin.isCameraInputBlocked(ScrCameraInput.MINIMAP), "the lock stays as last set");
            Assertions.assertFalse(plugin.isCameraInputBlocked(ScrCameraInput.ZOOM));
            Assertions.assertEquals(List.of("frame 1 false false", "frame 2 false true"), messages.subList(0, 2));
            Assertions.assertEquals(3, messages.size(), "the stop is logged, the stopped script runs no local frame");
            Assertions.assertFalse(new ScriptInputPlugin(() -> null, () -> null, new LocalView()).isCameraInputBlocked(ScrCameraInput.ZOOM),
                                   "a game without a script blocks nothing");
        }
    }

    @Test
    void the_camera_lock_works_in_local_code_only_and_checks_its_arguments() throws IOException {
        List<String> messages = new ArrayList<>();
        Game game = createGame();

        try (MapScript script = startScript(messages, game, CAMERA_CHECK_SCRIPT)) {
            ScriptInputPlugin plugin = new ScriptInputPlugin(() -> script, () -> null, game.getInterfaceLink().getLocalView());

            script.runFrame(1);
            plugin.onFramePlayed(1);

            Assertions.assertEquals(List.of("set TypeError, read TypeError",
                                            "id RangeError, kind TypeError, enabled TypeError, lock undefined, read false"), messages);
            Assertions.assertTrue(plugin.isCameraInputBlocked(ScrCameraInput.HOTKEYS));
            Assertions.assertFalse(plugin.isCameraInputBlocked(ScrCameraInput.ZOOM), "neither the shared call nor a wrong switch locks");
        }
    }

    @Test
    void local_code_reads_and_sets_only_the_client_zoom_once_it_is_known() throws IOException {
        List<String> messages = new ArrayList<>();
        Game game = createGame();

        try (MapScript script = startScript(messages, game, ZOOM_SCRIPT)) {
            ScriptInputPlugin plugin = new ScriptInputPlugin(() -> script, () -> null, game.getInterfaceLink().getLocalView());
            RecordingCameraZoom zoom = new RecordingCameraZoom();

            script.runFrame(1);
            plugin.onFramePlayed(1);
            game.getInterfaceLink().setCameraZoom(zoom);
            plugin.onFramePlayed(1);

            zoom.known = true;

            long stateHash = game.getEngineGame().computeStateHash();

            plugin.onFramePlayed(1);

            Assertions.assertEquals(List.of("shared TypeError",
                                            "zoom null null null, set false, large false, small false, eased false, " +
                                            "zero RangeError, duration RangeError, number TypeError",
                                            "zoom null null null, set false, large false, small false, eased false, " +
                                            "zero RangeError, duration RangeError, number TypeError",
                                            "zoom 1.25 0.5 1.75, set true, large true, small true, eased true, " +
                                            "zero RangeError, duration RangeError, number TypeError"),
                                    messages);
            Assertions.assertEquals(List.of("1.5 0", "1.75 0", "0.5 0", "0.5 1500"), zoom.zooms, "only the known zoom is set, within its limits");
            Assertions.assertEquals(stateHash, game.getEngineGame().computeStateHash(), "the game state did not change");
        }
    }

    @Test
    void the_pause_switches_work_in_local_code_only_and_answer_for_the_plugin() throws IOException {
        List<String> messages = new ArrayList<>();
        Game game = createGame();

        try (MapScript script = startScript(messages, game, PAUSE_SWITCH_SCRIPT)) {
            ScriptInputPlugin plugin = new ScriptInputPlugin(() -> script, () -> null, game.getInterfaceLink().getLocalView());
            ScriptInputPlugin withoutScript = new ScriptInputPlugin(() -> null, () -> null, new LocalView());

            Assertions.assertFalse(plugin.isKeyInputTakenWhileTriggerPaused(), "no keys in a trigger pause at the start");
            Assertions.assertTrue(plugin.isPointerRecentredAtUnpause(), "the pointer moves at the resume at the start");

            script.runFrame(1);
            plugin.onFramePlayed(1);

            Assertions.assertEquals(List.of("keys TypeError, pointer TypeError", "start false true, switch TypeError, set true false"), messages);
            Assertions.assertTrue(plugin.isKeyInputTakenWhileTriggerPaused());
            Assertions.assertFalse(plugin.isPointerRecentredAtUnpause());
            Assertions.assertFalse(withoutScript.isKeyInputTakenWhileTriggerPaused(), "a game without a script receives no keys in a trigger pause");
            Assertions.assertTrue(withoutScript.isPointerRecentredAtUnpause(), "a game without a script moves the pointer");
        }
    }
}
