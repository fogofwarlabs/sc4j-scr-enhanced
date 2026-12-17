package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptDatTables;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Runs the prelude, the upper API of the game, on a script machine and calls its entry points.
 * <p>
 * The bootstrap ({@value #BOOTSTRAP_FILE_NAME}) runs first: it moves the host functions of the dotted globals ({@link ScriptGlobalUtils})
 * into the globals {@code core}, {@code random} and {@code Math.random}, removes the globals that read the clock or compile code from
 * strings, and loads the modules ({@link ScriptModule}) and calls their hooks as guarded calls. The area files ({@link #FILE_NAMES}) then run
 * in that order once: each is a function of {@code core} and of the names the earlier files made, a read-only object, and returns
 * {@code {exports, shared}}: its exports become read-only globals of the scripts and, with its shared names, names of the later files. The
 * names start with {@code datTables}, the DAT tables of the type objects ({@link ScriptDatTables#createPreludeTables}). A file reaches the
 * game through {@code core} only.
 * <p>
 * The last file's {@code createEntryPoints(host)} makes the entry points over the bootstrap's host, which the bootstrap gives the runtime as
 * read-only globals: {@link #loadMain}, {@link #frame}, {@link #localFrame}, {@link #render}, {@link #decide}, {@link #localInput} and
 * {@link #resetCalls}, and those of the console, which {@link #enterConsole} and {@link #exitConsole} call through the machine's debugger.
 * The prelude marks each of its calls of an entry point for the host function {@code sc4j.takeEntry()}, which returns whether the running
 * entry point was called so and clears the mark; an entry point that a script calls throws.
 */
final class ScriptPrelude {
    /**
     * The file of the bootstrap, which runs before the area files.
     */
    static final @NotNull String BOOTSTRAP_FILE_NAME = "bootstrap.js";
    /**
     * The area files of the prelude, in load order.
     */
    static final @NotNull List<@NotNull String> FILE_NAMES = List.of("values.js", "types.js", "buttons.js", "game.js", "sync.js", "local.js",
                                                                     "command-card.js", "presentation.js", "render.js", "hooks.js");
    /**
     * The resource folder of the bootstrap and the area files.
     */
    static final @NotNull String RESOURCE_FOLDER = "/org/fogofwarlabs/sc4j/screnhanced/script/prelude/";

    private static final @NotNull String SOURCE_PREFIX = "prelude/";

    private static final @NotNull String TAKE_ENTRY_FUNCTION_NAME = "sc4j.takeEntry";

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

    /**
     * Defines the host function {@code sc4j.takeEntry()} and runs the bootstrap and the area files of the prelude on a machine whose other host
     * functions are defined.
     *
     * @param functions the host functions of the script machine
     * @return the created {@link ScriptPrelude} instance
     * @throws ScriptException       if the bootstrap or an area file fails
     * @throws IllegalStateException if a file is missing or cannot be read
     */
    static @NotNull ScriptPrelude load(@NotNull ScriptHostFunctions functions) throws ScriptException {
        ScriptMachine machine = functions.getMachine();
        ScriptPrelude prelude = new ScriptPrelude(machine);

        functions.define(TAKE_ENTRY_FUNCTION_NAME, 0, call -> prelude.takeEntry());
        machine.run(SOURCE_PREFIX + BOOTSTRAP_FILE_NAME, readFile(BOOTSTRAP_FILE_NAME));

        for (String fileName : FILE_NAMES) {
            machine.run(SOURCE_PREFIX + fileName, readFile(fileName));
        }

        machine.call(FINISH_SETUP_NAME);

        return prelude;
    }

    /**
     * @param sourceName the source name of a stack frame
     * @return {@code true} if the source name is that of the bootstrap or an area file of the prelude, {@code false} otherwise
     */
    static boolean isPreludeSource(@NotNull String sourceName) {
        if (!sourceName.startsWith(SOURCE_PREFIX)) {
            return false;
        }

        String fileName = sourceName.substring(SOURCE_PREFIX.length());

        return fileName.equals(BOOTSTRAP_FILE_NAME) || FILE_NAMES.contains(fileName);
    }

    /**
     * Reads a file of the prelude.
     *
     * @param fileName the name of the bootstrap or an area file
     * @return the source
     * @throws IllegalStateException if the file is missing or cannot be read
     */
    static @NotNull String readFile(@NotNull String fileName) {
        try (InputStream input = ScriptPrelude.class.getResourceAsStream(RESOURCE_FOLDER + fileName)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The prelude file {0} is missing.", fileName);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The prelude file {0} cannot be read.", fileName);
        }
    }


    private final @NotNull ScriptMachine machine;

    private boolean entering;

    /**
     * Creates a {@link ScriptPrelude} instance over the entry points of a machine.
     *
     * @param machine the script machine
     */
    private ScriptPrelude(@NotNull ScriptMachine machine) {
        this.machine = machine;

        this.entering = false;
    }

    /**
     * Loads the main script as a guarded call {@code Loading}.
     *
     * @param mainName the name of the main script
     * @throws ScriptException if the call runs out of memory or budget
     */
    void loadMain(@NotNull String mainName) throws ScriptException {
        this.callEntry(LOAD_NAME, mainName);
    }

    /**
     * Calls {@code frame(frame)}: the hooks of shared code of a frame.
     *
     * @param frame the frame number
     * @throws ScriptException if the call runs out of memory or budget
     */
    void frame(int frame) throws ScriptException {
        this.callEntry(FRAME_NAME, frame);
    }

    /**
     * Calls {@code localFrame(frame)}: the local hook of a played frame. The inputs that waited become the frame's.
     *
     * @param frame           the frame number
     * @param localFrameCount the number of local frames that started, this one included
     * @throws ScriptException if the call runs out of memory or budget
     */
    void localFrame(int frame, int localFrameCount) throws ScriptException {
        this.callEntry(LOCAL_FRAME_NAME, frame, localFrameCount);
    }

    /**
     * Calls {@code render()}: the drawing hook.
     *
     * @param localFrameCount the number of local frames that started
     * @throws ScriptException if the call runs out of memory or budget
     */
    void render(int localFrameCount) throws ScriptException {
        this.callEntry(RENDER_NAME, localFrameCount);
    }

    /**
     * Calls {@code decide(kind, record)}: the decision hooks, which report the record after each hook that returned.
     *
     * @param kind   the id of the decision's kind
     * @param record the decision record
     * @throws ScriptException if the call runs out of memory or budget
     */
    void decide(int kind, @NotNull Map<String, Object> record) throws ScriptException {
        this.callEntry(DECIDE_NAME, kind, record);
    }

    /**
     * Calls {@code localInput(record)}: the local input hooks, which report the record after each hook call, and the script buttons; then
     * adds the record to the inputs of the next local frame.
     *
     * @param record          the input record
     * @param localFrameCount the number of local frames that started
     * @return {@code true} if a hook consumed the input, {@code false} otherwise
     * @throws ScriptException if the call runs out of memory or budget
     */
    boolean localInput(@NotNull Map<String, Object> record, int localFrameCount) throws ScriptException {
        return Boolean.TRUE.equals(this.callEntry(LOCAL_INPUT_NAME, record, localFrameCount));
    }

    /**
     * Clears the state of the guarded calls that a call left when it was ended: the type registration and a module that was loading.
     *
     * @throws ScriptException if the call fails
     */
    void resetCalls() throws ScriptException {
        this.callEntry(RESET_CALLS_NAME);
    }

    /**
     * Enters the console: the following code runs as local or shared code in the console's scope object.
     *
     * @param debugger the debugger of the machine
     * @param local    whether the console code runs as local code
     * @return the scope object of the console
     * @throws ScriptException if the call runs out of memory or budget
     */
    @NotNull ScriptDebugValue enterConsole(@NotNull ScriptDebugger debugger, boolean local) throws ScriptException {
        ScriptDebugResult result = this.callDebuggerEntry(debugger, ENTER_CONSOLE_FUNCTION, List.of(local));

        if (result.isThrown()) {
            throw new ScriptException(ScriptErrorType.ERROR, result.getValue().getDescription());
        }

        return result.getValue();
    }

    /**
     * Leaves the console: the code that ran before runs as local or shared code as before.
     *
     * @param debugger the debugger of the machine
     * @throws ScriptException if the call runs out of memory or budget
     */
    void exitConsole(@NotNull ScriptDebugger debugger) throws ScriptException {
        ScriptDebugResult result = this.callDebuggerEntry(debugger, EXIT_CONSOLE_FUNCTION, List.of());

        debugger.release(result.getValue());

        if (result.isThrown()) {
            throw new ScriptException(ScriptErrorType.ERROR, result.getValue().getDescription());
        }
    }

    /**
     * Calls an entry point through the debugger, marked as a call of the prelude.
     */
    private @NotNull ScriptDebugResult callDebuggerEntry(@NotNull ScriptDebugger debugger, @NotNull String declaration, @NotNull List<?> arguments) throws ScriptException {
        this.entering = true;

        try {
            return debugger.callFunction(declaration, null, arguments.toArray());
        } finally {
            this.entering = false;
        }
    }

    /**
     * Calls an entry point, marked as a call of the prelude.
     */
    private @Nullable Object callEntry(@NotNull String name, @Nullable Object @NotNull ... arguments) throws ScriptException {
        this.entering = true;

        try {
            return this.machine.call(name, arguments);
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
