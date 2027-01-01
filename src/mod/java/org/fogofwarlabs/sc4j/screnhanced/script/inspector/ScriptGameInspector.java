package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptSimulationExtension;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptLogOutput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * Gives Chrome and Edge DevTools a console and a debugger on the script of the running game, through the engine's script inspector
 * ({@link ScriptInspector}).
 * <p>
 * Single-player games and replays are inspectable ({@link #isInspectable}); a game whose type is not known yet and a live multiplayer game are
 * not. The map script of a game moves to the debug build at its first frame start only while the server runs and the game is inspectable
 * ({@link #isDebuggable}); a live multiplayer game always runs the release build. The inspector attaches to the inspectable game whose
 * debuggable map script calls {@link #onFrameStarted} while the server runs, and leaves the previous one. Console code of DevTools runs
 * when the game thread calls {@link #onFrameStarted}, at the frame start, after the script's frame, or within a pause of the debugger. A
 * single-player game ({@link #isSharedGame}) has a context of shared code, the default one, and a context of local code; a replay has only the
 * local context. The log output of a game ({@link #createLogOutput}) sends the script's {@code log} messages and errors of the attached game
 * to the sessions.
 * <p>
 * The game thread calls {@link #onFrameStarted}, {@link #onFramePlayed} and the log outputs; {@link ScriptSimulationExtension} starts
 * the server when the client starts with {@code --inspect}, and it stops with the run.
 */
public final class ScriptGameInspector {
    /**
     * The default port of the server.
     */
    public static final int DEFAULT_PORT = 9339;
    /**
     * The largest port the server takes.
     */
    public static final int LARGEST_PORT = 0xFFFF;

    /**
     * The time the message area shows the console's address.
     */
    private static final int ANNOUNCE_MILLISECONDS = 20_000;

    /**
     * Checks whether the console of a game runs shared code by default: in a live single-player game. Replays run local code only.
     *
     * @param game the game
     * @return {@code true} if the game is a live single-player game, {@code false} otherwise
     */
    public static boolean isSharedGame(@NotNull Game game) {
        ScrTriggerContext triggers = game.getTriggerContext();

        return !game.isReplayPlayback() && triggers != null && triggers.getMultiplayerSession() == 0;
    }

    /**
     * Checks whether the inspector may attach to a game: a replay or a single-player game. A live game without a trigger context, whose type is
     * not known yet, is not inspectable.
     *
     * @param game the game
     * @return {@code true} if the game is a replay or a single-player game, {@code false} otherwise
     */
    public static boolean isInspectable(@NotNull Game game) {
        ScrTriggerContext triggers = game.getTriggerContext();

        return game.isReplayPlayback() || triggers != null && triggers.getMultiplayerSession() == 0;
    }


    /**
     * The inspector of the run, {@code null} while it has none.
     */
    private volatile @Nullable ScriptInspector inspector;

    /**
     * Creates a {@link ScriptGameInspector} instance without an inspector.
     */
    public ScriptGameInspector() {
        this.inspector = null;
    }

    /**
     * Sets the inspector of the run.
     *
     * @param inspector the inspector, or {@code null} for a run without one
     */
    public void setInspector(@Nullable ScriptInspector inspector) {
        this.inspector = inspector;
    }

    /**
     * Returns whether the map script of a game runs on the debug build: while the server runs, for an inspectable game
     * ({@link #isInspectable}).
     *
     * @param game the game
     * @return {@code true} if the server runs and the game is inspectable, {@code false} otherwise
     */
    public boolean isDebuggable(@NotNull Game game) {
        ScriptInspector opened = this.inspector;

        return opened != null && opened.isRunning() && isInspectable(game);
    }

    /**
     * Called at each frame start of a game with a script, after the script's frame, on the game thread. While the server runs, it attaches the
     * inspector to the game when it is not attached to it yet, the game is inspectable and the map script runs on the debug build. It then runs the
     * requests that wait if the inspector is attached to the game.
     *
     * @param game   the game
     * @param script the map script of the game, started
     */
    public void onFrameStarted(@NotNull Game game, @NotNull MapScript script) {
        ScriptInspector opened = this.inspector;

        if (opened == null || !opened.isRunning()) {
            return;
        }

        InspectedGame current = this.findInspected(script);

        if (current == null) {
            ScriptDebugger debugger = script.findDebugger();

            if (debugger == null || !isInspectable(game) || !opened.attach(new InspectedGame(game, script, debugger, isSharedGame(game)))) {
                return;
            }
        }

        opened.runRequests();
    }

    /**
     * Called after each frame the client plays, on the game thread: the message area of the attached game shows the console's address once.
     *
     * @param script the map script of the game
     */
    public void onFramePlayed(@NotNull MapScript script) {
        ScriptInspector opened = this.inspector;
        InspectedGame current = this.findInspected(script);

        if (opened == null || current == null || current.isAnnounced()) {
            return;
        }

        String code = current.isShared() ? "shared code" : "local code";
        String announcement = Exceptions.format("DevTools console: {0}:{1}, {2}",
                                                ScriptInspector.HOST, Integer.toString(opened.getPort()), code);

        current.setAnnounced();
        current.getGame().getLocalClient().getMessageLines().writeGameMessage(announcement.getBytes(StandardCharsets.UTF_8), ANNOUNCE_MILLISECONDS);
    }

    /**
     * Creates the log output of a game's map script: it writes to the SC:R Enhanced log and, while the inspector is attached to the game,
     * sends each message to the sessions as a console message and each uncaught script error as an exception.
     *
     * @param game the game
     * @return the created {@link ScriptLogOutput} instance
     */
    public @NotNull ScriptLogOutput createLogOutput(@NotNull Game game) {
        return new ScriptLogOutput() {
            /**
             * Writes one message.
             *
             * @param level      the message level
             * @param moduleName the name of the module that the message belongs to
             * @param message    the message
             */
            @Override
            public void write(@NotNull LogLevel level, @NotNull String moduleName, @NotNull String message) {
                MapScript.LOGGER_OUTPUT.write(level, moduleName, message);

                ScriptInspector opened = ScriptGameInspector.this.inspector;
                InspectedGame current = ScriptGameInspector.this.findInspected(game);

                if (opened != null && current != null) {
                    opened.sendConsoleMessage(current, level, moduleName + ": " + message);
                }
            }

            /**
             * Writes the message of a script error that a call did not catch, with the error itself.
             *
             * @param moduleName the name of the module that the message belongs to
             * @param message    the message, with the script location of the error
             * @param errorText  the error as text: its name and message
             * @param stack      the script stack of the error, or {@code null} if it has none
             */
            @Override
            public void writeScriptError(@NotNull String moduleName, @NotNull String message, @NotNull String errorText, @Nullable String stack) {
                MapScript.LOGGER_OUTPUT.writeScriptError(moduleName, message);

                ScriptInspector opened = ScriptGameInspector.this.inspector;
                InspectedGame current = ScriptGameInspector.this.findInspected(game);

                if (opened != null && current != null) {
                    opened.sendException(current, errorText, stack);
                }
            }
        };
    }

    /**
     * Finds the attached game whose map script is the given one.
     */
    private @Nullable InspectedGame findInspected(@NotNull MapScript script) {
        ScriptInspector opened = this.inspector;

        return opened != null && opened.findTarget() instanceof InspectedGame current && current.getScript() == script ? current : null;
    }

    /**
     * Finds the attached game.
     */
    private @Nullable InspectedGame findInspected(@NotNull Game game) {
        ScriptInspector opened = this.inspector;

        return opened != null && opened.findTarget() instanceof InspectedGame current && current.getGame() == game ? current : null;
    }
}
