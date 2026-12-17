package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugResult;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugValue;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Runs console code on the script of a debuggable runtime ({@link ScriptRuntime#getConsole()}), as shared or as local code, in the console's
 * scope object: its own names ({@code $_}, the last result; {@code modules}, the top level of each loaded module by name; {@code globalThis},
 * the scope object; and the names the console code defines), then the main module's top-level names, then the globals. Assigning a top-level
 * name of a module or a global changes it in shared code and throws a {@code TypeError} in local code.
 * <p>
 * Each call has the step limit of a call of the runtime. Outside a pause of the debugger the caller runs it on the game thread between the
 * calls of the runtime; within a pause any thread may, while the game thread waits in the paused call.
 */
public final class ScriptConsole {
    private static final @NotNull String SET_LAST_RESULT_FUNCTION = "function (value) { this.$_ = value; }";

    /**
     * Represents code that runs in the console's scope object.
     *
     * @param <T> the type of the result
     */
    @FunctionalInterface
    public interface ConsoleCall<T> {
        /**
         * Runs the code.
         *
         * @param scope the scope object of the console
         * @return the result
         * @throws ScriptException if the code runs out of memory or budget
         */
        @Nullable T run(@NotNull ScriptDebugValue scope) throws ScriptException;
    }


    private final @NotNull ScriptRuntime runtime;
    private final @NotNull ScriptPrelude prelude;
    private final @NotNull ScriptDebugger debugger;

    /**
     * Creates a {@link ScriptConsole} instance on a runtime.
     *
     * @param runtime  the runtime
     * @param prelude  the prelude of the runtime
     * @param debugger the debugger of the runtime's machine
     */
    ScriptConsole(@NotNull ScriptRuntime runtime, @NotNull ScriptPrelude prelude, @NotNull ScriptDebugger debugger) {
        this.runtime  = runtime;
        this.prelude  = prelude;
        this.debugger = debugger;
    }

    /**
     * @return the debugger of the runtime's machine
     */
    public @NotNull ScriptDebugger getDebugger() {
        return this.debugger;
    }

    /**
     * Runs code in the console's scope object as shared or local code.
     *
     * @param local whether the code runs as local code
     * @param call  the code, which operates the debugger
     * @param <T>   the type of the result
     * @return the result of the code
     * @throws ScriptException       if the code runs out of memory or budget
     * @throws IllegalStateException if the runtime is closed
     */
    public <T> @Nullable T run(boolean local, @NotNull ConsoleCall<T> call) throws ScriptException {
        return this.runtime.runConsole(local, () -> {
            ScriptDebugValue scope = this.prelude.enterConsole(this.debugger, local);
            T result;

            try {
                result = call.run(scope);
            } catch (ScriptException | RuntimeException | Error failure) {
                try {
                    this.prelude.exitConsole(this.debugger);
                } catch (ScriptException | RuntimeException exitFailure) {
                    failure.addSuppressed(exitFailure);
                }

                throw failure;
            } finally {
                this.debugger.release(scope);
            }

            this.prelude.exitConsole(this.debugger);

            return result;
        });
    }

    /**
     * Evaluates console code as shared or local code; its declarations stay for the later console code.
     *
     * @param local      whether the code runs as local code
     * @param source     the code
     * @param lastResult whether a result that the code completes with becomes {@code $_}
     * @return the value of the code, or the value it threw
     * @throws ScriptException       if the code runs out of memory or budget
     * @throws IllegalStateException if the runtime is closed
     */
    public @NotNull ScriptDebugResult evaluate(boolean local, @NotNull String source, boolean lastResult) throws ScriptException {
        return Objects.requireNonNull(this.run(local, scope -> this.evaluate(scope, source, lastResult)));
    }

    /**
     * Evaluates console code within a call of {@link #run}; its declarations stay for the later console code.
     *
     * @param scope      the scope object of the console, as {@link #run} gives it
     * @param source     the code
     * @param lastResult whether a result that the code completes with becomes {@code $_}
     * @return the value of the code, or the value it threw
     * @throws ScriptException if the code runs out of memory or budget
     */
    public @NotNull ScriptDebugResult evaluate(@NotNull ScriptDebugValue scope, @NotNull String source, boolean lastResult) throws ScriptException {
        ScriptDebugResult evaluated = this.debugger.evaluate(scope, scope, source);

        if (lastResult && !evaluated.isThrown()) {
            this.debugger.release(this.debugger.callFunction(SET_LAST_RESULT_FUNCTION, scope, evaluated.getValue()).getValue());
        }

        return evaluated;
    }
}
