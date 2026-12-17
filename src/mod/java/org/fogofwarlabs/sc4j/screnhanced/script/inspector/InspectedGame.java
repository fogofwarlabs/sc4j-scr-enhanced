package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorContext;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorTarget;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptConsole;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptRuntime;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Represents a game as a target of the engine's script inspector: its script runtime, the console on it and the execution contexts that
 * DevTools evaluates in. A single-player game has a context of shared code, the default one, and a context of local code; any other game,
 * such as a replay, has the local context only. The prelude files are the host's own code.
 */
final class InspectedGame implements ScriptInspectorTarget {
    private static final @NotNull String NAME = "SC:R Enhanced script";

    private static final @NotNull String SHARED_NAME = "Shared code";
    private static final @NotNull String LOCAL_NAME = "Local code";

    private static final @NotNull String PRELUDE_FOLDER = "prelude/";

    /**
     * Represents an execution context of the console: console code runs in it as shared or as local code; an inspection always runs as local
     * code.
     */
    private static final class ConsoleContext implements ScriptInspectorContext {
        private final @NotNull ScriptConsole console;
        private final boolean local;

        private ConsoleContext(@NotNull ScriptConsole console, boolean local) {
            this.console = console;
            this.local   = local;
        }

        /**
         * @return the name of the context
         */
        @Override
        public @NotNull String getName() {
            return this.local ? LOCAL_NAME : SHARED_NAME;
        }

        /**
         * Runs console code in the scope object of the context. The inspector calls it on the host's thread between the calls of the machine, or
         * on any thread within a pause of the debugger.
         *
         * @param debugger   the debugger of the target's machine
         * @param inspection whether the code only reads values
         * @param call       the code, which operates the debugger
         * @param <T>        the type of the result
         * @return the result of the code
         * @throws ScriptException       if the code runs out of memory or budget
         * @throws IllegalStateException if the machine is closed
         */
        @Override
        public <T> @Nullable T run(@NotNull ScriptDebugger debugger, boolean inspection, @NotNull ConsoleCall<T> call) throws ScriptException {
            return this.console.run(this.local || inspection, call::run);
        }
    }


    private final @NotNull Game game;
    private final @NotNull ScriptRuntime runtime;
    private final @NotNull ScriptConsole console;
    private final boolean shared;

    private final @NotNull Map<String, String> sources;
    private final @NotNull List<ScriptInspectorContext> contexts;

    private boolean announced;

    /**
     * Creates an {@link InspectedGame} instance with its execution contexts.
     *
     * @param game    the game
     * @param runtime the script runtime of the game
     * @param console the console on the runtime
     * @param shared  whether the game is a single-player game, whose console runs shared code by default
     */
    InspectedGame(@NotNull Game game, @NotNull ScriptRuntime runtime, @NotNull ScriptConsole console, boolean shared) {
        this.game    = game;
        this.runtime = runtime;
        this.console = console;
        this.shared  = shared;

        this.sources  = new LinkedHashMap<>();
        this.contexts = shared ? List.of(new ConsoleContext(console, false), new ConsoleContext(console, true))
                               : List.of(new ConsoleContext(console, true));

        for (Map.Entry<String, byte[]> script : runtime.getScripts().entrySet()) {
            this.sources.put(script.getKey(), new String(script.getValue(), StandardCharsets.UTF_8));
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
        return this.console.getDebugger();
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
     * Tells whether a file belongs to the host's own code.
     *
     * @param fileName the file name, as the machine evaluated the file
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise; by default {@code false}
     */
    @Override
    public boolean isHostFile(@NotNull String fileName) {
        return fileName.startsWith(PRELUDE_FOLDER);
    }

    /**
     * @return the game
     */
    @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the script runtime of the game
     */
    @NotNull ScriptRuntime getRuntime() {
        return this.runtime;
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
}
