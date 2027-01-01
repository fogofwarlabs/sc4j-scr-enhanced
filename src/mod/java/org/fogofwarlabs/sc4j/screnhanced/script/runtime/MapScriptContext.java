package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents an execution context of the DevTools console on a map script: console code runs in the console's scope object
 * ({@link ScriptPrelude#runConsole}) as shared or as local code; an inspection always runs as local code.
 * <p>
 * Each call has the step limit of a call of the map script.
 */
final class MapScriptContext implements ScriptInspectorContext {
    private static final @NotNull String SHARED_NAME = "Shared code";
    private static final @NotNull String LOCAL_NAME = "Local code";

    private final @NotNull MapScript script;
    private final boolean local;

    /**
     * Creates a {@link MapScriptContext} instance.
     *
     * @param script the map script
     * @param local  {@code true} to run console code as local code, {@code false} to run it as shared code
     */
    MapScriptContext(@NotNull MapScript script, boolean local) {
        this.script = script;
        this.local  = local;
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
        return this.script.runConsole(debugger, this.local || inspection, call);
    }
}
