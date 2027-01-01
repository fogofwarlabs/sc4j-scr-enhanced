package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorContext;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorTarget;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Represents a game as a target of the engine's script inspector: its map script and the execution contexts that DevTools evaluates in. A
 * single-player game has a context of shared code, the default one, and a context of local code; any other game, such as a replay, has the local
 * context only. The files of the script API are the host's own code. A tick in which the debugger paused is not stopped, whatever its duration.
 */
final class InspectedGame implements ScriptInspectorTarget {
    private static final @NotNull String NAME = "SC:R Enhanced script";

    private final @NotNull Game game;
    private final @NotNull MapScript script;
    private final @NotNull ScriptDebugger debugger;
    private final boolean shared;

    private final @NotNull Map<String, String> sources;
    private final @NotNull List<ScriptInspectorContext> contexts;

    private boolean announced;

    /**
     * Creates an {@link InspectedGame} instance with its execution contexts.
     *
     * @param game     the game
     * @param script   the map script of the game
     * @param debugger the debugger of the script machine
     * @param shared   whether the game is a single-player game, whose console runs shared code by default
     */
    InspectedGame(@NotNull Game game, @NotNull MapScript script, @NotNull ScriptDebugger debugger, boolean shared) {
        this.game     = game;
        this.script   = script;
        this.debugger = debugger;
        this.shared   = shared;

        this.sources  = new LinkedHashMap<>();
        this.contexts = shared ? List.of(script.createConsoleContext(false), script.createConsoleContext(true))
                               : List.of(script.createConsoleContext(true));

        for (Map.Entry<String, byte[]> source : script.getScripts().entrySet()) {
            this.sources.put(source.getKey(), new String(source.getValue(), StandardCharsets.UTF_8));
        }

        this.announced = false;
    }

    /**
     * @return the name of the target, the title of its entry in the discovery list of DevTools
     */
    @Override
    public @NotNull String getName() {
        return NAME + (this.shared ? " (shared code)" : " (local code)");
    }

    /**
     * @return the debugger of the machine
     */
    @Override
    public @NotNull ScriptDebugger getDebugger() {
        return this.debugger;
    }

    /**
     * @return the sources of the script files that DevTools lists and sets breakpoints in, by file name as the machine evaluated them
     */
    @Override
    public @NotNull Map<String, String> getSources() {
        return Collections.unmodifiableMap(this.sources);
    }

    /**
     * @return the execution contexts of the console, the default one first; by default one context of the globals named after the target
     */
    @Override
    public @NotNull List<ScriptInspectorContext> getContexts() {
        return this.contexts;
    }

    /**
     * Checks whether a file belongs to the host's own code.
     *
     * @param fileName the file name, as the machine evaluated the file
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise; by default {@code false}
     */
    @Override
    public boolean isHostFile(@NotNull String fileName) {
        return this.script.isHostFile(fileName);
    }

    /**
     * @return the game
     */
    @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the map script of the game
     */
    @NotNull MapScript getScript() {
        return this.script;
    }

    /**
     * @return {@code true} if the game has a context of shared code, {@code false} otherwise
     */
    boolean isShared() {
        return this.shared;
    }

    /**
     * @return {@code true} if the game's message area showed the console's address, {@code false} otherwise
     */
    boolean isAnnounced() {
        return this.announced;
    }

    /**
     * Records that the game's message area showed the console's address.
     */
    void setAnnounced() {
        this.announced = true;
    }


    /**
     * Called when the debugger pauses the machine, on the thread of the machine and before the connections receive the pause. A breakpoint whose
     * condition is {@code false} does not pause. The call of the machine continues after the pause, so its duration includes the pause. The running
     * tick refuses a stop from then on.
     */
    @Override
    public void onPaused() {
        this.game.getEngineGame().getTickRunner().refuseStop();
    }
}
