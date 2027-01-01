package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorContext;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptDatTables;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Holds the prelude, the upper API of the game, as the prelude files of a script API ({@link ScriptApiDefinition}) and calls its entry points on
 * a script machine.
 * <p>
 * The bootstrap ({@value #BOOTSTRAP_FILE_NAME}) runs first: it makes the globals {@code random} and {@code Math.random} from the host
 * namespaces of the script RNG ({@link ScriptRandom#defineFunctions}), removes the globals that read the clock or compile code from strings,
 * and loads the modules ({@link ScriptModule}) and calls their hooks as guarded calls. The area files ({@link #FILE_NAMES}) then run in that
 * order once: each is a function of {@code core} and of the names the earlier files made, a read-only object, and returns
 * {@code {exports, shared}}: its exports become read-only globals of the scripts and, with its shared names, names of the later files. The
 * names start with {@code datTables}, the DAT tables of the type objects ({@link ScriptDatTables#createPreludeTables}). A file reaches the
 * game through {@code core} only.
 * <p>
 * The last file's {@code createEntryPoints(host)} makes the entry points over the bootstrap's host, which the bootstrap defines as read-only
 * globals ({@link #finishSetup}): {@link #loadMain}, {@link #frame}, {@link #localFrame}, {@link #render}, {@link #decide},
 * {@link #localInput} and {@link #resetCalls}, and those of the console, which {@link #runConsole} calls through the machine's debugger. The
 * prelude marks each of its calls of an entry point for the host function {@code takeEntry()}, which returns whether the running entry point
 * was called so and clears the mark; an entry point that a script calls throws.
 */
final class ScriptPrelude {
    /**
     * The area files of the prelude, in load order.
     */
    static final @NotNull List<@NotNull String> FILE_NAMES = List.of("values.js", "types.js", "buttons.js", "game.js", "sync.js", "local.js",
                                                                     "command-card.js", "presentation.js", "render.js", "hooks.js");
    /**
     * The resource folder of the bootstrap and the area files.
     */
    static final @NotNull String RESOURCE_FOLDER = "/org/fogofwarlabs/sc4j/screnhanced/script/prelude/";

    /**
     * The file of the bootstrap, which runs before the area files.
     */
    private static final @NotNull String BOOTSTRAP_FILE_NAME = "bootstrap.js";

    /**
     * The prefix of the prelude's file names on a script machine. It has a colon, which the name of a script in a package cannot have.
     */
    private static final @NotNull String SOURCE_PREFIX = "sc4j:prelude/";

    private static final @NotNull String NAMESPACE_NAME = "prelude";

    private static final @NotNull String FINISH_SETUP_NAME = "__sc4jFinishSetup";
    private static final @NotNull String LOAD_NAME = "__sc4jLoad";
    private static final @NotNull String FRAME_NAME = "__sc4jFrame";
    private static final @NotNull String LOCAL_FRAME_NAME = "__sc4jLocalFrame";
    private static final @NotNull String RENDER_NAME = "__sc4jRender";
    private static final @NotNull String DECIDE_NAME = "__sc4jDecide";
    private static final @NotNull String LOCAL_INPUT_NAME = "__sc4jLocalInput";
    private static final @NotNull String RESET_CALLS_NAME = "__sc4jResetCalls";

    private static final @NotNull String ENTER_CONSOLE_FUNCTION = "function (local) { return __sc4jEnterConsole(local); }";
    private static final @NotNull String EXIT_CONSOLE_FUNCTION = "function () { __sc4jExitConsole(); }";

    private boolean entering;

    /**
     * Creates a {@link ScriptPrelude} instance: adds the bootstrap and the area files to a script API and defines the host function that they
     * test the calls of the entry points with.
     *
     * @param definition the script API
     * @throws IllegalStateException        if a file is missing
     * @throws java.io.UncheckedIOException if a file cannot be read
     */
    ScriptPrelude(@NotNull ScriptApiDefinition definition) {
        this.entering = false;

        definition.createHostNamespace(NAMESPACE_NAME).defineFunction("takeEntry", 0, call -> this.takeEntry());
        definition.addPrelude(SOURCE_PREFIX + BOOTSTRAP_FILE_NAME, ScriptPrelude.class, RESOURCE_FOLDER + BOOTSTRAP_FILE_NAME);

        for (String fileName : FILE_NAMES) {
            definition.addPrelude(SOURCE_PREFIX + fileName, ScriptPrelude.class, RESOURCE_FOLDER + fileName);
        }
    }

    /**
     * Defines the entry points on a machine on which the script API is installed.
     *
     * @param machine the script machine
     * @throws ScriptException if the prelude fails
     */
    void finishSetup(@NotNull ScriptMachine machine) throws ScriptException {
        machine.call(FINISH_SETUP_NAME);
    }

    /**
     * Loads the main script as a guarded call {@code Loading}.
     *
     * @param machine  the script machine
     * @param mainName the name of the main script
     * @throws ScriptException if the call runs out of memory or budget
     */
    void loadMain(@NotNull ScriptMachine machine, @NotNull String mainName) throws ScriptException {
        this.callEntry(machine, LOAD_NAME, mainName);
    }

    /**
     * Calls {@code frame(frame)}: the hooks of shared code of a frame.
     *
     * @param machine the script machine
     * @param frame   the frame number
     * @throws ScriptException if the call runs out of memory or budget
     */
    void frame(@NotNull ScriptMachine machine, int frame) throws ScriptException {
        this.callEntry(machine, FRAME_NAME, frame);
    }

    /**
     * Calls {@code localFrame(frame)}: the local hook of a played frame. The inputs that waited become the frame's.
     *
     * @param machine         the script machine
     * @param frame           the frame number
     * @param localFrameCount the number of local frames that started, this one included
     * @throws ScriptException if the call runs out of memory or budget
     */
    void localFrame(@NotNull ScriptMachine machine, int frame, int localFrameCount) throws ScriptException {
        this.callEntry(machine, LOCAL_FRAME_NAME, frame, localFrameCount);
    }

    /**
     * Calls {@code render()}: the drawing hook.
     *
     * @param machine         the script machine
     * @param localFrameCount the number of local frames that started
     * @throws ScriptException if the call runs out of memory or budget
     */
    void render(@NotNull ScriptMachine machine, int localFrameCount) throws ScriptException {
        this.callEntry(machine, RENDER_NAME, localFrameCount);
    }

    /**
     * Calls {@code decide(kind, record)}: the decision hooks, which report the record after each hook that returned.
     *
     * @param machine the script machine
     * @param kind    the id of the decision's kind
     * @param record  the decision record
     * @throws ScriptException if the call runs out of memory or budget
     */
    void decide(@NotNull ScriptMachine machine, int kind, @NotNull Map<String, Object> record) throws ScriptException {
        this.callEntry(machine, DECIDE_NAME, kind, record);
    }

    /**
     * Calls {@code localInput(record)}: the local input hooks, which report the record after each hook call, and the script buttons; then
     * adds the record to the inputs of the next local frame.
     *
     * @param machine         the script machine
     * @param record          the input record
     * @param localFrameCount the number of local frames that started
     * @return {@code true} if a hook consumed the input, {@code false} otherwise
     * @throws ScriptException if the call runs out of memory or budget
     */
    boolean localInput(@NotNull ScriptMachine machine, @NotNull Map<String, Object> record, int localFrameCount) throws ScriptException {
        return Boolean.TRUE.equals(this.callEntry(machine, LOCAL_INPUT_NAME, record, localFrameCount));
    }

    /**
     * Clears the state of the guarded calls that a call left when it was ended: the type registration and a module that was loading.
     *
     * @param machine the script machine
     * @throws ScriptException if the call fails
     */
    void resetCalls(@NotNull ScriptMachine machine) throws ScriptException {
        this.callEntry(machine, RESET_CALLS_NAME);
    }

    /**
     * Runs console code as shared or as local code in the scope object of the console: its own names ({@code $_}, the last result;
     * {@code modules}, the top level of each loaded module by name; {@code globalThis}, the scope object; and the names the console code
     * defines), then the main module's top-level names, then the globals. Assigning a top-level name of a module or a global changes it in
     * shared code and throws a {@code TypeError} in local code. Afterwards the code that ran before runs as shared or local code as before.
     *
     * @param <T>      the type of the result
     * @param debugger the debugger of the script machine
     * @param local    whether the code runs as local code
     * @param call     the code
     * @return the result of the code
     * @throws ScriptException if the code runs out of memory or budget
     */
    <T> @Nullable T runConsole(@NotNull ScriptDebugger debugger, boolean local, @NotNull ScriptInspectorContext.ConsoleCall<T> call) throws ScriptException {
        ScriptDebugValue scope = this.enterConsole(debugger, local);
        T result;

        try {
            result = call.run(scope);
        } catch (ScriptException | RuntimeException | Error failure) {
            try {
                this.exitConsole(debugger);
            } catch (ScriptException | RuntimeException exitFailure) {
                failure.addSuppressed(exitFailure);
            }

            throw failure;
        } finally {
            debugger.release(scope);
        }

        this.exitConsole(debugger);

        return result;
    }

    /**
     * Enters the console: the following code runs as local or shared code in the console's scope object.
     *
     * @return the scope object of the console
     */
    private @NotNull ScriptDebugValue enterConsole(@NotNull ScriptDebugger debugger, boolean local) throws ScriptException {
        ScriptDebugResult result = this.callDebuggerEntry(debugger, ENTER_CONSOLE_FUNCTION, local);

        if (result.isThrown()) {
            throw ScriptException.newError("{0}", result.getValue().getDescription());
        }

        return result.getValue();
    }

    /**
     * Leaves the console: the code that ran before runs as local or shared code as before.
     */
    private void exitConsole(@NotNull ScriptDebugger debugger) throws ScriptException {
        ScriptDebugResult result = this.callDebuggerEntry(debugger, EXIT_CONSOLE_FUNCTION);

        debugger.release(result.getValue());

        if (result.isThrown()) {
            throw ScriptException.newError("{0}", result.getValue().getDescription());
        }
    }

    /**
     * Calls an entry point through the debugger, marked as a call of the prelude.
     */
    private @NotNull ScriptDebugResult callDebuggerEntry(@NotNull ScriptDebugger debugger, @NotNull String declaration,
                                                         @Nullable Object @NotNull ... arguments) throws ScriptException {
        this.entering = true;

        try {
            return debugger.callFunction(declaration, null, arguments);
        } finally {
            this.entering = false;
        }
    }

    /**
     * Calls an entry point, marked as a call of the prelude.
     */
    private @Nullable Object callEntry(@NotNull ScriptMachine machine, @NotNull String name, @Nullable Object @NotNull ... arguments) throws ScriptException {
        this.entering = true;

        try {
            return machine.call(name, arguments);
        } finally {
            this.entering = false;
        }
    }

    /**
     * Takes the mark of a call of an entry point.
     *
     * @return {@code true} if the prelude called the running entry point, {@code false} otherwise
     */
    private boolean takeEntry() {
        boolean entry = this.entering;

        this.entering = false;

        return entry;
    }
}
