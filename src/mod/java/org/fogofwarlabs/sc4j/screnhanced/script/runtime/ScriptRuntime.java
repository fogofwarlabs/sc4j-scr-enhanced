package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalAction;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrButtonInput;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrDrawList;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrModCommandSubmitter;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationDecision;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ConsoleSettings;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageReplacements;
import org.fogofwarlabs.sc4j.screnhanced.graphics.TerrainReplacements;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptHost;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptSourceMap;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptDatTables;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptGame;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptUnitStats;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptLocalInput;
import org.fogofwarlabs.sc4j.screnhanced.script.sync.ScriptCommandMessage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Runs the scripts of a script package for one game.
 * <p>
 * The scripts run on a script machine of the engine's script host, QuickJS ({@link ScriptMachine}), with deterministic globals:
 * {@code random} (the script RNG, seeded from the game seed and separate from the game's RNG), {@code Math.random}, which draws from the same
 * RNG, and per module {@code log}, {@code require}, {@code module}, {@code exports} and {@code defineHooks}. No {@code eval}, no function
 * constructor from strings, no {@code Date}, no {@code WeakRef}, no {@code FinalizationRegistry} and no timer is available. The game API is
 * the global {@code core}, the lower API ({@link ScriptGame}), and the globals of the prelude, the upper API ({@link ScriptPrelude}),
 * which runs when the runtime is created, outside the step limit. {@link #start()} loads the manifest's main script, which loads the others
 * through {@code require}.
 * <p>
 * The runtime calls the scripts through the prelude's entry points only; the prelude collects the hooks of every loaded module and calls them
 * in load order. {@link #runFrame(int)} first makes the events ({@link #queueEvent}) and the script commands ({@link #queueModCommand}) that
 * came since the previous frame the frame's, then calls {@code frame}. {@link #decide} calls {@code decide} at once with a record of the
 * decision and the game read-only, then copies what the hooks that returned left in the record back into the decision;
 * {@link #setReadOnly(boolean)} makes the functions that change the game state throw. All of this is shared code, which runs the same on every
 * machine.
 * <p>
 * {@link #callLocalInput}, {@link #callLocalFrame} and {@link #callRender} call {@code localInput}, {@code localFrame} and {@code render} at
 * once, on the local machine only, with the game read-only and local: no random number, no new module, the shared-only functions refused and
 * the local ones working. The values a script submits wait in the game's command outbox until {@link #submitCommands} hands them to the
 * local player's submitter. {@link #callRender} also lets the drawing functions draw: the list of a completed call is the one drawn
 * ({@link #findDrawList()}) until the next call. {@link #callLocalInput} and {@link #callLocalFrame} run as actions of the game's local action
 * journal, which runs them again after a restore of the game, with their effects held back, to rebuild the local state of the script;
 * {@link #callRender} runs for the shown frame only, and a restore does not run it again.
 * <p>
 * State: the runtime's state is part of the game's state snapshot ({@link #writeSnapshot}) and its shared state outside the machine part of
 * the game's state hash ({@link #contributeStateHash}).
 * <p>
 * Every hook, timer and channel handler runs as a guarded call: an uncaught script error ends only that call (or the module loading), and
 * the promise jobs the call queued run after it, those of a guarded call inside a decision that a running call causes after the running
 * call's guarded call; a decision hook that fails leaves the decision as the previous hooks left it. Each call of {@link #start()},
 * {@link #runFrame(int)}, {@link #decide}, {@link #callLocalInput}, {@link #callLocalFrame} and {@link #callRender} has a step limit, and a hard
 * fuel limit ({@link #HARD_FUEL_PER_STEP} for each step of the step limit) bounds the code that takes no steps; a decision that a running call
 * causes, as when a hook issues an order, shares the budget of that call. A shared call that reaches a limit, runs out of memory or whose
 * machine traps stops the script: the runtime calls no entry point for the rest of the game. A local call that reaches the step limit or runs
 * out of memory ends at once without stopping the script, and a render call that does draws nothing; a local call that traps returns the
 * script to its state before the first local call after the last shared call. A hook that throws in a local call ends only itself. Every such
 * event is written to the log output once, with the call name and the module of the innermost guarded call. The location of a script error is
 * the innermost location of a module on its stack, the original one when the script holds a source map, such as the TypeScript source line
 * ({@link ScriptSourceMap#readCompiled}); a source map that does not read is warned about once and not used. A guarded call that used more
 * than {@link #HEAVY_CALL_SHARE} of the step limit or of the hard fuel limit is warned of, at most once in {@link #HEAVY_CALL_WARNING_INTERVAL}
 * frames for each call, module and limit, separately in shared and local code; the warning only writes to the log output. It names a
 * timer or channel handler by its function's name, else by its line in the module.
 * <p>
 * A debuggable runtime runs on the debug build of the script host, whose debugger skips the prelude's files, and has a console
 * ({@link ScriptConsole}); {@link #useDebugBuild()} moves a runtime that has not started to the debug build.
 * <p>
 * The script code and the game API's functions run on the machine's thread while the caller waits. The runtime is not thread-safe, and it
 * holds its machine until it closes.
 */
public final class ScriptRuntime implements AutoCloseable {
    /**
     * The step limit of one call that SC:R Enhanced gives a script ({@link ScriptBudget#withStepLimit}).
     */
    public static final long STEP_LIMIT = 500_000L;
    /**
     * The hard fuel limit of one call for each step of its step limit ({@link ScriptBudget#withFuelLimits}), which traps code that takes no
     * steps, such as one long call of a built-in function. The calls have no soft fuel limit.
     */
    public static final long HARD_FUEL_PER_STEP = 40_000L;

    /**
     * The share of the step limit or of the hard fuel limit above which a guarded call is warned of as heavy.
     */
    public static final double HEAVY_CALL_SHARE = 0.5;
    /**
     * The frames after a warning of a heavy guarded call in which the same call of the same module is not warned of again for the same
     * limit: 10 seconds at the fastest game speed.
     */
    public static final int HEAVY_CALL_WARNING_INTERVAL = 240;

    /**
     * The log output that writes to the SC:R Enhanced log.
     */
    public static final @NotNull ScriptLogOutput LOGGER_OUTPUT = ScriptRuntime::writeToLogger;

    private static final @NotNull Logger LOGGER = Logger.of(ScriptRuntime.class);

    private static final @NotNull String LOAD_CALL_NAME = "Loading";
    private static final @NotNull String FRAME_CALL_NAME = "frame";
    private static final @NotNull String DECIDE_CALL_NAME = "decide";
    private static final @NotNull String LOCAL_INPUT_CALL_NAME = "localInput";
    private static final @NotNull String LOCAL_FRAME_CALL_NAME = "localFrame";
    private static final @NotNull String RENDER_CALL_NAME = "render";

    private static final @NotNull String STEP_LIMIT_NAME = "the step limit";
    private static final @NotNull String FUEL_LIMIT_NAME = "the fuel limit";
    private static final int PERCENT = 100;
    private static final char WARNING_KEY_SEPARATOR = '\n';

    private static final @NotNull String CONSUMED_PROPERTY = "consumed";
    private static final @NotNull String CORE_SETUP_KEY = "core";
    private static final @NotNull String HOOK_NAMES_SETUP_KEY = "hookNames";
    private static final @NotNull String DAT_TABLES_SETUP_KEY = "datTables";

    private static final @NotNull String STACK_FRAME_PREFIX = "at ";
    private static final @NotNull String STACK_FILE_START = " (";
    private static final @NotNull String STACK_FILE_END = ")";
    private static final @NotNull String NATIVE_FRAME = "native";
    private static final char LOCATION_SEPARATOR = ':';

    /**
     * Represents a call of the prelude's entry points.
     */
    @FunctionalInterface
    private interface EntryCall {
        /**
         * Calls the entry point.
         *
         * @throws ScriptException if the call fails, runs out of memory or budget, or traps
         */
        void run() throws ScriptException;
    }

    /**
     * Represents a call of the console.
     *
     * @param <T> the type of the result
     */
    @FunctionalInterface
    interface ConsoleBody<T> {
        /**
         * Runs the call.
         *
         * @return the result
         * @throws ScriptException if the call runs out of memory or budget
         */
        @Nullable T run() throws ScriptException;
    }

    /**
     * Represents a running guarded call of the prelude: its call name, the module it belongs to, the name of its warnings of heavy calls and
     * the usage of the running machine call when it started.
     */
    private static final class GuardedCall {
        private final @NotNull String callName;
        private final @Nullable String moduleName;

        private final @NotNull String usageName;
        private final @Nullable ScriptCallUsage startUsage;

        private GuardedCall(@NotNull String callName, @Nullable String moduleName, @NotNull String usageName, @Nullable ScriptCallUsage startUsage) {
            this.callName   = callName;
            this.moduleName = moduleName;

            this.usageName  = usageName;
            this.startUsage = startUsage;
        }
    }

    /**
     * Represents the location of a frame of a script stack.
     */
    private static final class StackLocation {
        private final @NotNull String fileName;
        private final int line;

        private StackLocation(@NotNull String fileName, int line) {
            this.fileName = fileName;
            this.line     = line;
        }
    }

    /**
     * Represents a local input call as an action of the game's local action journal; it keeps the result of its first run.
     */
    private static final class LocalInputCall implements LocalAction {
        private final @NotNull ScriptRuntime runtime;
        private final @NotNull ScriptLocalInput input;

        private boolean applied;
        private boolean consumed;

        private LocalInputCall(@NotNull ScriptRuntime runtime, @NotNull ScriptLocalInput input) {
            this.runtime = runtime;
            this.input   = input;

            this.applied  = false;
            this.consumed = false;
        }

        @Override
        public void apply() {
            boolean result = this.runtime.runLocalInput(this.input);

            if (!this.applied) {
                this.applied  = true;
                this.consumed = result;
            }
        }
    }

    /**
     * Writes to an output unless local code runs again with its effects held back ({@link ScriptGame#isEffectsHeldBack()}), which writes
     * nothing a second time.
     */
    private static final class HeldLogOutput implements ScriptLogOutput {
        private final @NotNull ScriptLogOutput output;
        private final @NotNull ScriptGame scriptGame;

        private HeldLogOutput(@NotNull ScriptLogOutput output, @NotNull ScriptGame scriptGame) {
            this.output     = output;
            this.scriptGame = scriptGame;
        }

        @Override
        public void write(@NotNull LogLevel level, @NotNull String moduleName, @NotNull String message) {
            if (!this.scriptGame.isEffectsHeldBack()) {
                this.output.write(level, moduleName, message);
            }
        }

        @Override
        public void writeScriptError(@NotNull String moduleName, @NotNull String message) {
            if (!this.scriptGame.isEffectsHeldBack()) {
                this.output.writeScriptError(moduleName, message);
            }
        }

        @Override
        public void writeScriptError(@NotNull String moduleName, @NotNull String message, @NotNull String errorText, @Nullable String stack) {
            if (!this.scriptGame.isEffectsHeldBack()) {
                this.output.writeScriptError(moduleName, message, errorText, stack);
            }
        }
    }


    /**
     * Creates a {@link ScriptRuntime} instance with the game API of a game and the {@link #STEP_LIMIT}, which writes to the SC:R Enhanced log.
     *
     * @param host          the script host of the run, which creates the script machines
     * @param scriptPackage the script package
     * @param game          the game
     * @param resources     the resource file of the map
     * @param seed          the seed of the script RNG, derived from the game seed
     * @return the created {@link ScriptRuntime} instance
     * @throws IllegalStateException if the script host cannot create a machine or the prelude fails
     */
    public static @NotNull ScriptRuntime create(@NotNull ScriptHost host,
                                                @NotNull ScriptPackage scriptPackage, @NotNull Game game, @NotNull ScriptResources resources,
                                                long seed) {
        return create(host, scriptPackage, game, resources, seed, STEP_LIMIT, LOGGER_OUTPUT);
    }

    /**
     * Creates a {@link ScriptRuntime} instance with the game API of a game; the prelude runs outside the step limit.
     *
     * @param host          the script host of the run, which creates the script machines
     * @param scriptPackage the script package
     * @param game          the game
     * @param resources     the resource file of the map, which the game API reads
     * @param seed          the seed of the script RNG, derived from the game seed
     * @param stepLimit     the step limit of one call
     * @param logOutput     the output of the scripts' {@code log} and of the runtime's warnings and errors
     * @return the created {@link ScriptRuntime} instance
     * @throws IllegalArgumentException if the step limit is not positive
     * @throws IllegalStateException    if the script host cannot create a machine or the prelude cannot be read or fails
     */
    public static @NotNull ScriptRuntime create(@NotNull ScriptHost host,
                                                @NotNull ScriptPackage scriptPackage, @NotNull Game game, @NotNull ScriptResources resources,
                                                long seed, long stepLimit, @NotNull ScriptLogOutput logOutput) {
        return create(host, scriptPackage, game, resources, seed, stepLimit, logOutput, false);
    }

    /**
     * Creates a {@link ScriptRuntime} instance with the game API of a game, on the debug build of the script host when it is debuggable, which
     * gives it a console ({@link #getConsole()}); the prelude runs outside the step limit.
     *
     * @param host          the script host of the run, which creates the script machines
     * @param scriptPackage the script package
     * @param game          the game
     * @param resources     the resource file of the map, which the game API reads
     * @param seed          the seed of the script RNG, derived from the game seed
     * @param stepLimit     the step limit of one call
     * @param logOutput     the output of the scripts' {@code log} and of the runtime's warnings and errors
     * @param debuggable    whether the runtime runs on the debug build and has a console
     * @return the created {@link ScriptRuntime} instance
     * @throws IllegalArgumentException if the step limit is not positive
     * @throws IllegalStateException    if the script host cannot create a machine or the prelude cannot be read or fails
     */
    public static @NotNull ScriptRuntime create(@NotNull ScriptHost host,
                                                @NotNull ScriptPackage scriptPackage, @NotNull Game game, @NotNull ScriptResources resources,
                                                long seed, long stepLimit, @NotNull ScriptLogOutput logOutput, boolean debuggable) {
        if (stepLimit <= 0) {
            throw Exceptions.newIllegalArgumentException("The step limit {0} is not positive.", stepLimit);
        }

        String mainName = scriptPackage.getManifest().getMain();
        ScriptSourceMap sourceMap;

        try {
            sourceMap = ScriptSourceMap.readCompiled(scriptPackage.getScripts());
        } catch (IOException exception) {
            logOutput.write(LogLevel.WARNING, mainName,
                            Exceptions.format("The source maps of the scripts are not used: {0}", exception.getMessage()));

            sourceMap = new ScriptSourceMap();
        }

        ScriptGame scriptGame = ScriptGame.create(host.getWork(), game, resources);
        ScriptLogOutput heldOutput = new HeldLogOutput(logOutput, scriptGame);
        ScriptRandom random = new ScriptRandom(seed);
        ScriptMachine machine = host.createMachine(createSettings(seed, random, debuggable));

        try {
            return new ScriptRuntime(host, machine, mainName, heldOutput, sourceMap, seed, random,
                                     new ScriptModuleLoader(scriptPackage.getScripts(), heldOutput), scriptGame, stepLimit);
        } catch (ScriptException exception) {
            host.closeMachine(machine);

            throw Exceptions.newIllegalStateException(exception, "The script runtime cannot be set up: {0}", exception.getMessage());
        } catch (RuntimeException | Error failure) {
            host.closeMachine(machine);

            throw failure;
        }
    }

    /**
     * Adds a text and its length to a digest.
     */
    private static void updateIdentity(@NotNull MessageDigest digest, @NotNull String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        digest.update((byte) (bytes.length >>> Integer.SIZE - Byte.SIZE));
        digest.update((byte) (bytes.length >>> Short.SIZE));
        digest.update((byte) (bytes.length >>> Byte.SIZE));
        digest.update((byte) bytes.length);
        digest.update(bytes);
    }

    /**
     * Creates the settings of a machine whose {@code Math.random()} draws from the generator of the script RNG.
     */
    private static @NotNull ScriptMachineSettings createSettings(long seed, @NotNull ScriptRandom random, boolean debuggable) {
        return new ScriptMachineSettings.Builder(seed).setRandom(random.getGenerator())
                                                      .setRecoveryPointPerCall(false)
                                                      .setDebuggable(debuggable)
                                                      .build();
    }

    private static void writeToLogger(@NotNull LogLevel level, @NotNull String moduleName, @NotNull String message) {
        LOGGER.log(level, "{0}: {1}", moduleName, message);
    }

    /**
     * Reads the location of a frame of a script stack: {@code at name (file:line:column)} or {@code at file:line:column}.
     *
     * @return the location, or {@code null} if the line is no frame with a location
     */
    private static @Nullable StackLocation readStackLocation(@NotNull String stackLine) {
        String frame = stackLine.trim();

        if (!frame.startsWith(STACK_FRAME_PREFIX)) {
            return null;
        }

        String location = frame.substring(STACK_FRAME_PREFIX.length());
        int fileStart = location.lastIndexOf(STACK_FILE_START);

        if (location.endsWith(STACK_FILE_END) && fileStart >= 0) {
            location = location.substring(fileStart + STACK_FILE_START.length(), location.length() - STACK_FILE_END.length());
        }

        int columnSeparator = location.lastIndexOf(LOCATION_SEPARATOR);
        int lineSeparator = columnSeparator > 0 ? location.lastIndexOf(LOCATION_SEPARATOR, columnSeparator - 1) : -1;

        if (location.equals(NATIVE_FRAME) || lineSeparator <= 0) {
            return null;
        }

        try {
            return new StackLocation(location.substring(0, lineSeparator), Integer.parseInt(location.substring(lineSeparator + 1, columnSeparator)));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Reads the record argument of a host function: an object of {@code null}, boolean, number and string values.
     */
    private static @NotNull Map<String, Object> readRecord(@NotNull ScriptCall call) throws ScriptException {
        if (!(call.getPlainValue(0) instanceof Map<?, ?> values)) {
            throw new ScriptException(ScriptErrorType.TYPE_ERROR, "A record is no object.");
        }

        Map<String, Object> record = new LinkedHashMap<>();

        for (Map.Entry<?, ?> entry : values.entrySet()) {
            record.put((String) entry.getKey(), entry.getValue());
        }

        return record;
    }

    /**
     * Reads which decision kinds have hooks, by kind id.
     */
    private static boolean @NotNull [] readHookedDecisions(@Nullable Object value) throws ScriptException {
        if (!(value instanceof List<?> hooked)) {
            throw new ScriptException(ScriptErrorType.TYPE_ERROR, "The hooked decisions are no array.");
        }

        boolean[] decisions = new boolean[hooked.size()];

        for (int kind = 0; kind < decisions.length; kind++) {
            decisions[kind] = Boolean.TRUE.equals(hooked.get(kind));
        }

        return decisions;
    }


    private final @NotNull ScriptHost host;
    private @NotNull ScriptMachine machine;
    private final @NotNull ScriptSnapshot setupState;
    private final @NotNull String mainName;
    private final long seed;
    private final long stepLimit;

    private final @NotNull ScriptLogOutput logOutput;
    private final @NotNull ScriptSourceMap sourceMap;

    private @NotNull ScriptRandom random;
    private final @NotNull ScriptModuleLoader moduleLoader;
    private final @NotNull ScriptGame scriptGame;
    private @NotNull ScriptPrelude prelude;
    private @Nullable ScriptConsole console;
    /**
     * The signatures of the machine's host functions in definition order ({@link ScriptHostFunctions#getSignatures()}).
     */
    private @NotNull List<@NotNull String> functionSignatures;

    private boolean @Nullable [] hookedDecisions;
    private @Nullable Map<String, Object> decisionRecord;
    private @Nullable Map<String, Object> inputRecord;
    private boolean inputAdded;
    private int waitingInputCount;
    private int localFrameCount;

    private boolean started;
    private boolean stopped;
    private boolean closed;

    private final @NotNull Deque<GuardedCall> guardedCalls;
    private @NotNull String entryName;
    private int callDepth;
    private boolean local;
    private boolean overran;
    private boolean sharedSinceMark;

    private int frame;
    private final @NotNull Map<String, Integer> heavyCallWarningFrames;

    /**
     * Creates a {@link ScriptRuntime} instance: defines the host functions on the machine, runs the prelude, sets the limits of the calls and
     * marks the recovery point.
     *
     * @param host         the script host of the run, which creates the script machines
     * @param machine      the script machine, which the runtime holds from now on
     * @param mainName     the name of the script that runs first
     * @param logOutput    the output of the runtime's warnings and errors
     * @param sourceMap    the source map of the scripts, which gives the original locations of errors
     * @param seed         the seed of the script RNG
     * @param random       the script RNG, which the machine's settings name
     * @param moduleLoader the module loader
     * @param scriptGame   the game API
     * @param stepLimit    the step limit of one call
     * @throws ScriptException       if the prelude fails
     * @throws IllegalStateException if the prelude cannot be read
     */
    private ScriptRuntime(@NotNull ScriptHost host, @NotNull ScriptMachine machine, @NotNull String mainName,
                          @NotNull ScriptLogOutput logOutput, @NotNull ScriptSourceMap sourceMap,
                          long seed, @NotNull ScriptRandom random, @NotNull ScriptModuleLoader moduleLoader, @NotNull ScriptGame scriptGame,
                          long stepLimit) throws ScriptException {
        this.host       = host;
        this.machine    = machine;
        this.setupState = new ScriptSnapshot();
        this.mainName   = mainName;
        this.seed       = seed;
        this.stepLimit  = stepLimit;

        this.logOutput = logOutput;
        this.sourceMap = sourceMap;

        this.random       = random;
        this.moduleLoader = moduleLoader;
        this.scriptGame   = scriptGame;

        this.hookedDecisions   = null;
        this.decisionRecord    = null;
        this.inputRecord       = null;
        this.inputAdded        = false;
        this.waitingInputCount = 0;
        this.localFrameCount   = 0;

        this.started = false;
        this.stopped = false;
        this.closed  = false;

        this.guardedCalls    = new ArrayDeque<>();
        this.entryName       = LOAD_CALL_NAME;
        this.callDepth       = 0;
        this.local           = false;
        this.overran         = false;
        this.sharedSinceMark = false;

        this.frame                  = 0;
        this.heavyCallWarningFrames = new HashMap<>();

        this.setUpMachine();
    }

    /**
     * @return the script host that creates and closes the runtime's script machine
     */
    public @NotNull ScriptHost getHost() {
        return this.host;
    }

    /**
     * @return the console of a debuggable runtime, or {@code null} if the runtime is not debuggable
     */
    public @Nullable ScriptConsole getConsole() {
        return this.console;
    }

    /**
     * @return {@code true} if the script stopped and no entry point runs any more, {@code false} otherwise
     */
    public boolean isStopped() {
        return this.stopped;
    }

    /**
     * @return {@code true} if the runtime is closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return this.closed;
    }

    /**
     * @return {@code true} if the game API's functions that change the game state throw, {@code false} otherwise
     */
    public boolean isReadOnly() {
        return this.scriptGame.isReadOnly();
    }

    /**
     * Sets whether the game API's functions that change the game state throw a {@code TypeError}.
     *
     * @param readOnly {@code true} to make the game read-only
     */
    public void setReadOnly(boolean readOnly) {
        this.scriptGame.setReadOnly(readOnly);
    }

    /**
     * @return the image graphics the script replaces, the same instance for the whole game
     */
    public @NotNull ImageReplacements getImageReplacements() {
        return this.scriptGame.getImageReplacements();
    }

    /**
     * @return the terrain pictures the script replaces, the same instance for the whole game
     */
    public @NotNull TerrainReplacements getTerrainReplacements() {
        return this.scriptGame.getTerrainReplacements();
    }

    /**
     * @return the console settings of the script, the same instance for the whole game
     */
    public @NotNull ConsoleSettings getConsoleSettings() {
        return this.scriptGame.getConsoleSettings();
    }

    /**
     * @return the stats the script gives single units, the same instance for the whole game
     */
    public @NotNull ScriptUnitStats getUnitStats() {
        return this.scriptGame.getUnitStats();
    }

    /**
     * @return the fog level the script draws explored tiles that are not visible at ({@code core.vision.setExploredBrightness}), {@code 0} to {@code 255}, or {@value ScriptGame#NATIVE_EXPLORED_FOG_LEVEL} for the native level
     */
    public int getExploredFogLevel() {
        return this.scriptGame.getExploredFogLevel();
    }

    /**
     * @param input a kind of the local player's camera input
     * @return {@code true} if {@code core.local.setCameraInputEnabled} blocks the input, also after the script stopped, {@code false} otherwise
     */
    public boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        return this.scriptGame.isCameraInputBlocked(input);
    }

    /**
     * @return {@code true} if {@code core.local.setKeyInputWhilePaused} lets key presses reach the local input hooks while the triggers pause the game, also after the script stopped, {@code false} otherwise
     */
    public boolean isKeyInputWhilePaused() {
        return this.scriptGame.isKeyInputWhilePaused();
    }

    /**
     * @return {@code true} if the pointer moves to the middle of the game screen when the triggers resume the game, {@code false} if {@code core.local.setPointerRecentredAtResume} keeps it where it is, also after the script stopped
     */
    public boolean isPointerRecentredAtResume() {
        return this.scriptGame.isPointerRecentredAtResume();
    }

    /**
     * Finds what the last completed {@link #callRender} drew.
     *
     * @return the draw list, or {@code null} if it drew nothing
     */
    public @Nullable ScrDrawList findDrawList() {
        return this.scriptGame.findDrawList();
    }

    /**
     * Finds the sound file that a sound id of {@code core.sound.playResourceAt} plays.
     *
     * @param soundId the sound id of a played sound event
     * @return the sound file, or {@code null} for a sound id that no sound file took
     */
    public byte @Nullable [] findSoundFile(int soundId) {
        return this.scriptGame.findSoundFile(soundId);
    }

    /**
     * @return the script contents by name, as in the script package
     */
    public @NotNull Map<String, byte[]> getScripts() {
        return Collections.unmodifiableMap(this.moduleLoader.getScripts());
    }

    /**
     * @return the steps that the last call into the machine took ({@link ScriptMachine#getLastCallUsage()})
     */
    long getLastCallSteps() {
        return this.machine.getLastCallUsage().getSteps();
    }

    /**
     * @return the fuel that the last call into the machine used ({@link ScriptMachine#getLastCallUsage()})
     */
    long getLastCallFuel() {
        return this.machine.getLastCallUsage().getFuel();
    }


    /**
     * Moves the runtime to a new machine of the debug build of the script host, which gives it a console ({@link #getConsole()}): the prelude
     * runs again on the new machine, the script RNG starts again from its seed, and the previous machine closes. A debuggable runtime stays as
     * it is.
     *
     * @throws IllegalStateException if the runtime has started or is closed, or the new machine cannot be opened or set up
     */
    public void useDebugBuild() {
        this.checkNotClosed();

        if (this.started) {
            throw Exceptions.newIllegalStateException("The script runtime has started already.");
        }

        this.moveToDebugBuild();
    }

    /**
     * Moves the runtime to a new machine of the debug build as {@link #useDebugBuild()} does, whatever the state of the script: the state the
     * machine held is lost.
     *
     * @throws IllegalStateException if the new machine cannot be opened or set up
     */
    private void moveToDebugBuild() {
        if (this.console != null) {
            return;
        }

        ScriptMachine previousMachine = this.machine;
        ScriptRandom previousRandom = this.random;
        ScriptRandom random = new ScriptRandom(this.seed);

        this.machine = this.host.createMachine(createSettings(this.seed, random, true));
        this.random  = random;

        try {
            this.setUpMachine();
        } catch (ScriptException exception) {
            this.restoreMachine(previousMachine, previousRandom);

            throw Exceptions.newIllegalStateException(exception, "The script runtime cannot be set up: {0}", exception.getMessage());
        } catch (RuntimeException | Error failure) {
            this.restoreMachine(previousMachine, previousRandom);

            throw failure;
        }

        this.host.closeMachine(previousMachine);
    }

    /**
     * Closes the new machine that {@link #useDebugBuild()} could not set up and goes back to the previous machine and script RNG.
     */
    private void restoreMachine(@NotNull ScriptMachine previousMachine, @NotNull ScriptRandom previousRandom) {
        this.host.closeMachine(this.machine);

        this.machine = previousMachine;
        this.random  = previousRandom;
    }

    /**
     * Loads the main script within one step limit; the script may register types while it loads ({@link ScriptGame#isTypeRegistration()}).
     *
     * @throws IllegalStateException if the runtime has started already or is closed
     */
    public void start() {
        this.checkNotClosed();

        if (this.started) {
            throw Exceptions.newIllegalStateException("The script runtime has started already.");
        }

        this.started = true;

        this.scriptGame.setTypeRegistration(true);
        this.runEntry(LOAD_CALL_NAME, () -> this.prelude.loadMain(this.mainName));
    }

    /**
     * Adds an event to those of the next {@link #runFrame(int)} ({@code core.events}); an event is not added once the script stopped.
     *
     * @param event the event, whose values were captured when it happened
     * @param frame the frame it happened in
     * @throws IllegalStateException if the runtime is closed
     */
    public void queueEvent(@NotNull SimulationEvent event, int frame) {
        this.checkNotClosed();

        if (!this.stopped) {
            this.scriptGame.queueEvent(event, frame);
        }
    }

    /**
     * Reads a mod command of a player: a script command adds to the player's value ({@code core.command}), and the value it completes joins
     * the commands of the next {@link #runFrame(int)}. A value that does not decode is logged and dropped; no value is added once the script
     * stopped.
     *
     * @param player the player slot of the issuing player
     * @param data   the command data
     * @throws IllegalStateException if the runtime is closed
     */
    public void queueModCommand(int player, byte @NotNull [] data) {
        this.checkNotClosed();

        ScriptCommandMessage message = this.scriptGame.readModCommand(player, data);

        if (message == null || this.stopped) {
            return;
        }

        try {
            this.scriptGame.queueCommand(message);
        } catch (IllegalArgumentException exception) {
            this.logOutput.write(LogLevel.WARNING, this.mainName,
                                 Exceptions.format("A script command of player {0} whose value does not decode is dropped: {1}",
                                                   player, exception.getMessage()));
        }
    }

    /**
     * Starts a frame and calls the prelude's {@code frame(frame)} within one step limit: the hooks of the frame's events, timers, commands and
     * the frame. Does nothing once the script stopped.
     *
     * @param frame the frame number
     * @throws IllegalStateException if the runtime has not started or is closed
     */
    public void runFrame(int frame) {
        this.checkNotClosed();

        if (!this.started) {
            throw Exceptions.newIllegalStateException("The script runtime has not started.");
        }

        if (this.stopped) {
            return;
        }

        this.frame = frame;

        this.scriptGame.startFrame();
        this.runEntry(FRAME_CALL_NAME, () -> this.prelude.frame(frame));
    }

    /**
     * Calls the prelude's {@code decide(kind, record)} with the record of a decision and the game read-only, then copies what the decision
     * hooks that returned left in the record back into the decision. Does nothing before {@link #start()}, once the script stopped, for a
     * decision no script decides, or when the prelude reported that no hook takes the decision's kind and no module has loaded since.
     *
     * @param decision the decision
     * @throws IllegalStateException if the runtime is closed
     */
    public void decide(@NotNull SimulationDecision decision) {
        this.checkNotClosed();

        int kind = this.scriptGame.findDecisionKind(decision);
        boolean[] hooked = this.hookedDecisions;

        if (kind < 0 || !this.started || this.stopped || hooked != null && (kind >= hooked.length || !hooked[kind])) {
            return;
        }

        boolean readOnly = this.scriptGame.isReadOnly();
        Map<String, Object> outerRecord = this.decisionRecord;

        this.scriptGame.setReadOnly(true);

        this.decisionRecord = null;

        try {
            Map<String, Object> record = this.scriptGame.createDecisionRecord(decision);

            this.runEntry(DECIDE_CALL_NAME, () -> this.prelude.decide(kind, record));

            Map<String, Object> decided = this.decisionRecord;

            if (decided != null) {
                this.scriptGame.applyDecision(decided, decision);
            }
        } finally {
            this.scriptGame.setReadOnly(readOnly);

            this.decisionRecord = outerRecord;
        }
    }

    /**
     * Creates the local input of a command card button press or target in the values of the lower API ({@link ScriptGame#createButtonInput}).
     *
     * @param input the button input
     * @return the created {@link ScriptLocalInput} instance
     */
    public @NotNull ScriptLocalInput createButtonInput(@NotNull ScrButtonInput input) {
        return this.scriptGame.createButtonInput(input);
    }

    /**
     * Calls the prelude's {@code localInput(record)} with the record of a local input, the game read-only and local, and adds the record as the
     * hooks left it to the inputs of the next local frame. Does nothing before {@link #start()}, once the script stopped and while another
     * call runs.
     * <p>
     * The call runs as an action of the game's local action journal ({@link ScriptGame#getLocalActions()}): between ticks the journal keeps it,
     * and after a restore of the game to an earlier tick it runs it again before the run of the tick it came before, with its effects held back
     * ({@link ScriptGame#isEffectsHeldBack()}), which rebuilds the script's local state. The result is that of the first run.
     *
     * @param input the local input
     * @return {@code true} if a hook consumed the input, {@code false} otherwise
     * @throws IllegalStateException if the runtime is closed
     */
    public boolean callLocalInput(@NotNull ScriptLocalInput input) {
        this.checkNotClosed();

        LocalInputCall call = new LocalInputCall(this, input);

        this.scriptGame.getLocalActions().run(call);

        return call.consumed;
    }

    /**
     * Starts a local frame and calls the prelude's {@code localFrame(frame)} with the game read-only and local as for {@link #callLocalInput}.
     * Does nothing before {@link #start()}, once the script stopped and while another call runs. The call runs as an action of the game's local
     * action journal, as for {@link #callLocalInput}.
     *
     * @param frame the number of the frame the local machine played
     * @throws IllegalStateException if the runtime is closed
     */
    public void callLocalFrame(int frame) {
        this.checkNotClosed();
        this.scriptGame.getLocalActions().run(() -> this.runLocalFrame(frame));
    }

    /**
     * Calls the prelude's {@code render()} with the game read-only and local as for {@link #callLocalInput}, the drawing functions drawing into
     * a new list. The new list replaces the drawn one; a call that reaches the step limit or traps replaces it with nothing. Before
     * {@link #start()} and once the script stopped, nothing is drawn. Does nothing while another call runs.
     *
     * @throws IllegalStateException if the runtime is closed
     */
    public void callRender() {
        this.checkNotClosed();

        if (this.callDepth > 0) {
            return;
        }

        this.scriptGame.beginRender();

        try {
            this.callLocal(RENDER_CALL_NAME, () -> this.prelude.render(this.localFrameCount));
        } finally {
            this.scriptGame.endRender(!this.overran);
        }
    }

    /**
     * Hands the script commands that wait in the game's outbox to the local player's submitter, in order until the outgoing turn has no room;
     * the rest waits for the next call. Without a submitter, as in a replay or for an observer, the waiting commands are dropped.
     *
     * @param submitter the local player's mod command submitter, or {@code null} if the game has none
     * @throws IllegalStateException if the runtime is closed
     */
    public void submitCommands(@Nullable ScrModCommandSubmitter submitter) {
        this.checkNotClosed();
        this.scriptGame.getCommandOutbox().submit(submitter);
    }

    /**
     * Plays the sounds that local code played since the previous call ({@code core.sound.playAt}) with the sounds of the current game loop
     * iteration, which the client plays after it.
     *
     * @throws IllegalStateException if the runtime is closed
     */
    public void playLocalSounds() {
        this.checkNotClosed();
        this.scriptGame.playLocalSounds();
    }

    /**
     * Applies the map tile changes the script queued ({@code core.terrain}), as on a map that had the new tiles from the start.
     *
     * @throws IllegalStateException         if the runtime is closed or the tileset cannot be loaded
     * @throws UnsupportedOperationException if the contours of the changed map cannot be built
     */
    public void applyTerrainChanges() {
        this.checkNotClosed();
        this.scriptGame.applyTerrainChanges();
    }

    /**
     * Runs a local input call ({@link #callLocalInput}).
     *
     * @return {@code true} if a hook consumed the input, {@code false} otherwise
     */
    private boolean runLocalInput(@NotNull ScriptLocalInput input) {
        if (this.closed || this.callDepth > 0 || !this.started || this.stopped) {
            return false;
        }

        Map<String, Object> record = this.scriptGame.createInputRecord(input);
        boolean[] consumed = new boolean[1];

        this.inputRecord = null;
        this.inputAdded  = false;

        boolean completed = this.callLocal(LOCAL_INPUT_CALL_NAME, () -> consumed[0] = this.prelude.localInput(record, this.localFrameCount));
        Map<String, Object> reported = this.inputRecord != null ? this.inputRecord : record;

        if (!this.inputAdded) {
            this.addInput(reported);
        }

        this.inputRecord = null;

        return completed ? consumed[0] : Boolean.TRUE.equals(reported.get(CONSUMED_PROPERTY));
    }

    /**
     * Runs a local frame call ({@link #callLocalFrame}).
     */
    private void runLocalFrame(int frame) {
        if (this.closed) {
            return;
        }

        this.callLocal(LOCAL_FRAME_CALL_NAME, () -> {
            this.scriptGame.startLocalFrame();

            this.waitingInputCount = 0;
            this.localFrameCount++;

            this.prelude.localFrame(frame, this.localFrameCount);
        });
    }

    /**
     * Tests whether the state of the script can be written concurrently with the other parts of its game ({@link #writeSnapshot}): the write
     * reads the runtime's own state and the game binding's, and the machine's state on the machine's thread, so the answer is the machine's
     * ({@link ScriptMachine#canCaptureConcurrently()}).
     *
     * @return {@code true} if the state can be written concurrently with other parts, {@code false} otherwise
     */
    public boolean canCaptureConcurrently() {
        return this.machine.canCaptureConcurrently();
    }

    /**
     * Writes the state of the script into a state snapshot: whether it started and stopped and whether it runs the debug build; the state of the
     * machine while the script runs ({@link ScriptMachine#writeSnapshot}), which holds the state of shared and of local code; the state of the
     * script RNG; which decision kinds have hooks; the counts of the local inputs and frames; the frame; and the state of the game binding
     * ({@link ScriptGame#writeSnapshot}). A snapshot before the start holds no machine state: its read returns the machine to its state after
     * the set-up. A snapshot after the script stopped holds none either. The snapshot serves a restore of the same game in this process.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the runtime is closed
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.writeState(writer);
        this.scriptGame.writeSnapshot(writer);
    }

    /**
     * Writes the state of the script for a saved game: the state {@link #writeSnapshot} writes, with the state of the game binding in its save
     * form ({@link ScriptGame#writeSaveForm}). A saved game holds the graphics the state refers to as well ({@link #writeSavedGraphics}).
     *
     * @param writer the writer of the state
     * @throws IllegalStateException if the runtime is closed, a call runs, or the state refers to an object that cannot be saved
     */
    public void writeSaveForm(@NotNull StateSnapshotWriter writer) {
        if (this.callDepth > 0) {
            throw Exceptions.newIllegalStateException("The script runtime runs a call.");
        }

        this.writeState(writer);
        this.scriptGame.writeSaveForm(writer);
    }

    /**
     * Writes the graphics log of the script and the sound files it played for a saved game ({@link ScriptGame#writeSavedGraphics}).
     *
     * @param output the output
     * @throws IOException           if the output fails
     * @throws IllegalStateException if the runtime is closed or a played sound file is no logged resource
     */
    public void writeSavedGraphics(@NotNull DataOutputStream output) throws IOException {
        this.checkNotClosed();
        this.scriptGame.writeSavedGraphics(output);
    }

    /**
     * Replays the graphics log and the played sound files of a saved game ({@link ScriptGame#replaySavedGraphics}).
     *
     * @param input the input
     * @throws IOException           if the input ends early or an object is not created again
     * @throws IllegalStateException if the runtime is closed or the script created graphics already
     */
    public void replaySavedGraphics(@NotNull DataInputStream input) throws IOException {
        this.checkNotClosed();
        this.scriptGame.replaySavedGraphics(input);
    }

    /**
     * Reads the state of the script back from a saved game ({@link #writeSaveForm}) as {@link #readSnapshot} reads a snapshot, with the state
     * of the game binding in its save form ({@link ScriptGame#readSaveForm}).
     *
     * @param reader the reader of the state
     * @throws IOException           if the state ends early or does not fit the runtime
     * @throws IllegalStateException if the runtime is closed or a call runs
     */
    public void readSaveForm(@NotNull StateSnapshotReader reader) throws IOException {
        this.readState(reader);
        this.scriptGame.readSaveForm(reader);
    }

    /**
     * Computes the digest of what the machine's memory of a saved game depends on besides the engine and mod versions: the names and argument
     * counts of the machine's host functions in definition order, the sources of the prelude, the step limit and the machine's memory limit.
     *
     * @return the SHA-256 digest
     */
    public byte @NotNull [] computeSaveIdentity() {
        MessageDigest digest = ScriptResources.createDigest();

        for (String signature : this.functionSignatures) {
            updateIdentity(digest, signature);
        }

        updateIdentity(digest, ScriptPrelude.readFile(ScriptPrelude.BOOTSTRAP_FILE_NAME));

        for (String fileName : ScriptPrelude.FILE_NAMES) {
            updateIdentity(digest, ScriptPrelude.readFile(fileName));
        }

        updateIdentity(digest, Long.toString(this.stepLimit));
        updateIdentity(digest, Long.toString(this.machine.getSettings().getMemoryLimit()));

        return digest.digest();
    }

    /**
     * Writes the state of the script without the game binding's.
     */
    private void writeState(@NotNull StateSnapshotWriter writer) {
        this.checkNotClosed();

        writer.writeBoolean(this.started);
        writer.writeBoolean(this.stopped);
        writer.writeBoolean(this.console != null);

        if (this.started && !this.stopped) {
            this.machine.writeSnapshot(writer);
        }

        this.random.getGenerator().writeSnapshot(writer);

        boolean[] hooked = this.hookedDecisions;

        if (writer.writePresence(hooked)) {
            writer.writeInt(hooked.length);
            writer.writeBooleans(hooked);
        }

        writer.writeInt(this.waitingInputCount);
        writer.writeInt(this.localFrameCount);
        writer.writeInt(this.frame);
    }

    /**
     * Reads the state of the script back from a state snapshot that {@link #writeSnapshot} wrote for the same game in this process, replacing the
     * current state. A snapshot of the debug build moves a runtime of the release build to the debug build first ({@link #useDebugBuild()}).
     * The next local call marks the recovery point again.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early, is of the release build while the runtime runs the debug build, or its machine or game state do not fit the runtime
     * @throws IllegalStateException if the runtime is closed or a call runs
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.readState(reader);
        this.scriptGame.readSnapshot(reader);
    }

    /**
     * Reads the state of the script without the game binding's.
     */
    private void readState(@NotNull StateSnapshotReader reader) throws IOException {
        this.checkNotClosed();

        if (this.callDepth > 0) {
            throw Exceptions.newIllegalStateException("The script runtime runs a call.");
        }

        boolean readStarted = reader.readBoolean();
        boolean readStopped = reader.readBoolean();
        boolean debuggable = reader.readBoolean();

        if (debuggable && this.console == null) {
            this.moveToDebugBuild();
        } else if (!debuggable && this.console != null) {
            throw Exceptions.newIOException("The state snapshot holds a script of the release build; the runtime runs the debug build.");
        }

        if (readStarted && !readStopped) {
            this.machine.readSnapshot(reader);
        } else if (!readStarted) {
            try {
                this.setupState.restore(this.machine);
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "The script machine cannot return to its state after the set-up.");
            }
        }

        this.random.getGenerator().readSnapshot(reader);

        boolean[] hooked = null;

        if (reader.readBoolean()) {
            hooked = new boolean[reader.readCount(1)];

            reader.readBooleans(hooked);
        }

        this.hookedDecisions   = hooked;
        this.decisionRecord    = null;
        this.inputRecord       = null;
        this.inputAdded        = false;
        this.waitingInputCount = reader.readInt();
        this.localFrameCount   = reader.readInt();

        this.started = readStarted;
        this.stopped = readStopped;

        this.guardedCalls.clear();

        this.entryName       = LOAD_CALL_NAME;
        this.overran         = false;
        this.sharedSinceMark = true;

        this.frame = reader.readInt();
    }

    /**
     * Mixes the shared state of the script that the game's state hash does not cover into a state hash: whether it started and stopped, the
     * state of the script RNG, which decision kinds have hooks, and the shared state of the game binding ({@link ScriptGame#contributeStateHash}).
     * The memory of the machine is left out. Local code changes none of the mixed state.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     * @throws IllegalStateException if the runtime is closed
     */
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        this.checkNotClosed();

        hash.mixBoolean(this.started);
        hash.mixBoolean(this.stopped);

        this.random.getGenerator().contributeStateHash(hash, scope);

        boolean[] hooked = this.hookedDecisions;

        hash.mixBoolean(hooked != null);

        if (hooked != null) {
            for (boolean kindHooked : hooked) {
                hash.mixBoolean(kindHooked);
            }
        }

        this.scriptGame.contributeStateHash(hash);
    }

    /**
     * Sets up the machine: defines the host functions, runs the prelude, sets the limits of the calls, marks the recovery point and captures the
     * state of the set-up machine, to which a snapshot of the runtime before its start returns; the prelude, the console and the host function
     * signatures ({@link #computeSaveIdentity}) change only when it completes.
     *
     * @throws ScriptException       if the prelude fails
     * @throws IllegalStateException if the prelude cannot be read
     */
    private void setUpMachine() throws ScriptException {
        ScriptMachine current = this.machine;
        long limit = this.stepLimit;

        current.setBudget(ScriptBudget.UNLIMITED);

        ScriptHostFunctions functions = new ScriptHostFunctions(current);
        Map<String, Object> coreLayout = ScriptGlobalUtils.defineCore(functions, this.scriptGame.getCore());

        ScriptGlobalUtils.defineRandom(functions, this.random);
        this.defineHostFunctions(functions, coreLayout);
        this.moduleLoader.defineFunctions(functions);

        ScriptPrelude loaded = ScriptPrelude.load(functions);
        ScriptDebugger debugger = current.findDebugger();

        if (debugger != null) {
            debugger.setSkippedFiles(ScriptPrelude::isPreludeSource);
        }

        current.setBudget(ScriptBudget.of(limit, ScriptBudget.UNLIMITED_FUEL,
                                          limit > Long.MAX_VALUE / HARD_FUEL_PER_STEP ? ScriptBudget.UNLIMITED_FUEL : limit * HARD_FUEL_PER_STEP));
        current.markRecoveryPoint();
        this.setupState.capture(current);

        this.prelude            = loaded;
        this.console            = debugger != null ? new ScriptConsole(this, loaded, debugger) : null;
        this.functionSignatures = functions.getSignatures();
    }

    /**
     * Defines the runtime's host functions of the bootstrap: {@code sc4j.getSetup()} (the layout of {@code core}, the hook names and the DAT
     * tables of the prelude), {@code sc4j.enterCall(callName, moduleName, usageName)} (the usage name {@code null} for the call name) and
     * {@code sc4j.exitCall()} around a guarded call, which runs the promise jobs unless the guarded call runs inside a decision that a running
     * call caused and warns of a heavy call, {@code sc4j.reportError(text, stack, error)} of the innermost guarded call, the stack the one the
     * thrown value recorded when the given one is empty, {@code sc4j.setTypeRegistration(registration)}, {@code sc4j.setDecisionHooks(hooked)}
     * (which decision kinds have hooks, unknown without an argument), {@code sc4j.reportDecision(record)}, {@code sc4j.reportInput(record)} and
     * {@code sc4j.addInput(record)}, which adds a local input and returns its index among the waiting inputs.
     */
    private void defineHostFunctions(@NotNull ScriptHostFunctions functions, @NotNull Map<String, Object> coreLayout) throws ScriptException {
        Map<String, Object> setup = new LinkedHashMap<>();
        List<Object> hookNames = new ArrayList<>();

        for (ScriptHook hook : ScriptHook.values()) {
            hookNames.add(hook.getFunctionName());
        }

        setup.put(CORE_SETUP_KEY, coreLayout);
        setup.put(HOOK_NAMES_SETUP_KEY, hookNames);
        setup.put(DAT_TABLES_SETUP_KEY, ScriptDatTables.createPreludeTables());

        functions.define("sc4j.getSetup", 0, call -> setup);
        functions.define("sc4j.enterCall", 3, call -> {
            String callName = call.getString(0);
            String moduleName = call.isNull(1) ? null : call.getString(1);
            String usageName = call.isNull(2) ? callName : call.getString(2);

            this.guardedCalls.push(new GuardedCall(callName, moduleName, usageName, this.machine.getRunningCallUsage()));

            return null;
        });
        functions.define("sc4j.exitCall", 0, call -> {
            GuardedCall guardedCall = this.findInnermostCall();

            if (this.callDepth <= 1) {
                this.runJobs(guardedCall);
            }

            this.guardedCalls.poll();
            this.warnHeavyCall(guardedCall);

            return null;
        });
        functions.define("sc4j.reportError", 3, call -> {
            GuardedCall guardedCall = this.findInnermostCall();
            String stack = call.getString(1);

            this.writeFailure(guardedCall.callName, guardedCall.moduleName, call.getString(0), stack.isEmpty() ? call.findThrownStack(2) : stack);

            return null;
        });
        functions.define("sc4j.setTypeRegistration", 1, call -> {
            this.scriptGame.setTypeRegistration(call.getBoolean(0));

            return null;
        });
        functions.define("sc4j.setDecisionHooks", 1, call -> {
            this.hookedDecisions = call.isUndefined(0) ? null : readHookedDecisions(call.getPlainValue(0));

            return null;
        });
        functions.define("sc4j.reportDecision", 1, call -> {
            this.decisionRecord = readRecord(call);

            return null;
        });
        functions.define("sc4j.reportInput", 1, call -> {
            this.inputRecord = readRecord(call);

            return null;
        });
        functions.define("sc4j.addInput", 1, call -> {
            Map<String, Object> record = readRecord(call);

            this.inputRecord = record;

            return this.addInput(record);
        });
    }

    /**
     * Adds the record of a local input to the inputs of the next local frame.
     *
     * @return the index of the input among the waiting inputs
     */
    private int addInput(@NotNull Map<String, Object> record) {
        this.scriptGame.addInput(record);

        this.inputAdded = true;

        return this.waitingInputCount++;
    }

    /**
     * Runs the promise jobs that a guarded call queued; a job that fails is logged as a failure of the call and the next jobs run.
     *
     * @throws ScriptException if a job runs out of budget or memory, or traps
     */
    private void runJobs(@NotNull GuardedCall guardedCall) throws ScriptException {
        while (true) {
            try {
                this.machine.runPendingJobs();

                return;
            } catch (ScriptBudgetException | ScriptTrapException | ScriptMemoryException exception) {
                throw exception;
            } catch (ScriptException exception) {
                this.writeFailure(guardedCall.callName, guardedCall.moduleName, exception.getMessage(), exception.getScriptStack());
            }
        }
    }

    /**
     * @return the innermost running guarded call, or the running entry point of the main script when no guarded call runs
     */
    private @NotNull GuardedCall findInnermostCall() {
        GuardedCall guardedCall = this.guardedCalls.peek();

        return guardedCall != null ? guardedCall : new GuardedCall(this.entryName, null, this.entryName, null);
    }

    /**
     * Warns of a guarded call that ended and used more than {@link #HEAVY_CALL_SHARE} of the step limit or of the hard fuel limit.
     */
    private void warnHeavyCall(@NotNull GuardedCall guardedCall) {
        ScriptCallUsage startUsage = guardedCall.startUsage;

        if (startUsage == null) {
            return;
        }

        ScriptCallUsage usage = this.machine.getRunningCallUsage().subtract(startUsage);
        String moduleName = this.findModuleName(guardedCall);

        this.warnHeavyCall(moduleName, guardedCall.usageName, STEP_LIMIT_NAME, usage.computeStepShare());
        this.warnHeavyCall(moduleName, guardedCall.usageName, FUEL_LIMIT_NAME, usage.computeFuelShare());
    }

    /**
     * Writes a warning of a guarded call whose share of a limit is above {@link #HEAVY_CALL_SHARE}, unless a call of the same usage name and
     * module was warned of for the same limit in the same kind of code, shared or local, within the last {@link #HEAVY_CALL_WARNING_INTERVAL}
     * frames.
     */
    private void warnHeavyCall(@NotNull String moduleName, @NotNull String usageName, @NotNull String limitName, double share) {
        if (share <= HEAVY_CALL_SHARE) {
            return;
        }

        String key = String.valueOf(this.local) + WARNING_KEY_SEPARATOR + limitName + WARNING_KEY_SEPARATOR + moduleName + WARNING_KEY_SEPARATOR +
                     usageName;
        Integer warnedFrame = this.heavyCallWarningFrames.get(key);

        if (warnedFrame != null && this.frame - warnedFrame < HEAVY_CALL_WARNING_INTERVAL) {
            return;
        }

        this.heavyCallWarningFrames.put(key, this.frame);

        this.logOutput.write(LogLevel.WARNING, moduleName, Exceptions.format("{0} used {1}% of {2}.", usageName, (int) (share * PERCENT), limitName));
    }

    /**
     * Calls an entry point of local code within one step limit, the game read-only and local; the recovery point moves before the call when a
     * shared call ran since it was marked.
     *
     * @return {@code true} if the call ran and completed, {@code false} otherwise
     */
    private boolean callLocal(@NotNull String callName, @NotNull EntryCall call) {
        if (this.callDepth > 0) {
            return false;
        }

        this.overran = false;

        if (!this.started || this.stopped) {
            return false;
        }

        if (this.sharedSinceMark) {
            this.machine.markRecoveryPoint();

            this.sharedSinceMark = false;
        }

        boolean readOnly = this.scriptGame.isReadOnly();

        this.setLocal(true);

        try {
            return this.runEntry(callName, call);
        } finally {
            this.setLocal(false);
            this.scriptGame.setReadOnly(readOnly);
        }
    }

    /**
     * Runs a call of the console as shared or local code, the game read-only in local code; afterwards the code that ran before runs as it
     * did. Shared console code moves the recovery point of the next local call after it.
     *
     * @param <T>   the type of the result
     * @param local {@code true} to run the call as local code
     * @param body  the call
     * @return the result of the call
     * @throws ScriptException       if the call runs out of memory or budget
     * @throws IllegalStateException if the runtime is closed
     */
    <T> @Nullable T runConsole(boolean local, @NotNull ConsoleBody<T> body) throws ScriptException {
        this.checkNotClosed();

        boolean previousLocal = this.local;
        boolean readOnly = this.scriptGame.isReadOnly();

        this.setLocal(local);

        if (!local) {
            this.sharedSinceMark = true;
        }

        try {
            return body.run();
        } finally {
            this.setLocal(previousLocal);
            this.scriptGame.setReadOnly(readOnly);
        }
    }

    private void setLocal(boolean local) {
        this.local = local;

        this.scriptGame.setReadOnly(local);
        this.scriptGame.setLocal(local);
        this.random.setLocked(local);
        this.moduleLoader.setLocal(local);
    }

    /**
     * Runs a call of an entry point. A call that runs inside another call, as a decision that a hook causes, leaves an exceeded budget, a
     * lack of memory and a trap to the outer call, which they end too. A call from outside handles them: it stops the script in shared code,
     * and in local code ends the call, or stops the script when the machine could not recover. Any other failure that the prelude did not catch
     * is logged.
     *
     * @return {@code true} if the call completed, {@code false} otherwise
     */
    private boolean runEntry(@NotNull String callName, @NotNull EntryCall call) {
        if (this.callDepth > 0) {
            return this.runNestedEntry(callName, call);
        }

        this.callDepth = 1;
        this.entryName = callName;

        if (!this.local) {
            this.sharedSinceMark = true;
        }

        try {
            call.run();

            return true;
        } catch (ScriptBudgetException exception) {
            this.handleOverrun();
        } catch (ScriptMemoryException exception) {
            this.handleOutOfMemory(exception);
        } catch (ScriptTrapException exception) {
            this.handleTrap(exception);
        } catch (ScriptException exception) {
            this.writeFailure(callName, null, exception.getMessage(), exception.getScriptStack());
        } finally {
            this.callDepth = 0;

            this.guardedCalls.clear();
            this.scriptGame.setTypeRegistration(false);
        }

        return false;
    }

    private boolean runNestedEntry(@NotNull String callName, @NotNull EntryCall call) {
        this.callDepth++;

        try {
            call.run();

            return true;
        } catch (ScriptBudgetException | ScriptTrapException | ScriptMemoryException exception) {
            return false;
        } catch (ScriptException exception) {
            this.writeFailure(callName, null, exception.getMessage(), exception.getScriptStack());

            return false;
        } finally {
            this.callDepth--;
        }
    }

    /**
     * Handles a call that reached the step limit: the innermost guarded call names the call and the module.
     */
    private void handleOverrun() {
        GuardedCall guardedCall = this.findInnermostCall();

        this.resetCalls();
        this.writeOverrun(this.findModuleName(guardedCall), guardedCall.callName, STEP_LIMIT_NAME, this.local);
    }

    /**
     * Handles a call that ran out of memory: it stops the script in shared code and is logged as a failure of the innermost guarded call in
     * local code, which it ends.
     */
    private void handleOutOfMemory(@NotNull ScriptMemoryException exception) {
        GuardedCall guardedCall = this.findInnermostCall();

        if (!this.local) {
            this.stop(this.findModuleName(guardedCall), Exceptions.format("{0} ran out of memory; the script stopped.", guardedCall.callName));

            return;
        }

        this.overran = true;

        this.resetCalls();
        this.writeFailure(guardedCall.callName, guardedCall.moduleName, exception.getMessage(), exception.getScriptStack());
    }

    /**
     * Clears the state of the guarded calls that an ended call left in the prelude.
     */
    private void resetCalls() {
        IgnoreException.execute(this.prelude::resetCalls);
    }

    private @NotNull String findModuleName(@NotNull GuardedCall guardedCall) {
        return guardedCall.moduleName != null ? guardedCall.moduleName : this.mainName;
    }

    /**
     * Logs a call that reached a limit and ends it in local code or stops the script.
     */
    private void writeOverrun(@NotNull String moduleName, @NotNull String callName, @NotNull String limitName, boolean ended) {
        if (ended) {
            this.overran = true;

            this.logOutput.write(LogLevel.ERROR, moduleName, Exceptions.format("{0} reached {1}.", callName, limitName));
        } else {
            this.stop(moduleName, Exceptions.format("{0} reached {1}; the script stopped.", callName, limitName));
        }
    }

    /**
     * Handles a call whose machine trapped: a trap out of fuel as an exceeded budget, any other trap as a failure. A local call that the
     * machine recovered from ends; any other call stops the script.
     */
    private void handleTrap(@NotNull ScriptTrapException exception) {
        GuardedCall guardedCall = this.findInnermostCall();
        String moduleName = this.findModuleName(guardedCall);
        boolean ended = this.local && exception.isRecovered();

        if (exception.isOutOfFuel()) {
            this.writeOverrun(moduleName, guardedCall.callName, FUEL_LIMIT_NAME, ended);

            return;
        }

        Throwable cause = exception.getCause();
        String message = Exceptions.format("{0} failed: {1}", guardedCall.callName, cause != null ? cause : exception.getMessage());

        if (ended) {
            this.overran = true;

            this.logOutput.write(LogLevel.ERROR, moduleName, message);
        } else {
            this.stop(moduleName, Exceptions.format("{0}; the script stopped.", message));
        }
    }

    /**
     * Logs a script error that ended a call: the module is the given one, else the outermost module on the stack, else the main script; the
     * location is the innermost location of a module on the stack, the original one of the source map when it has one.
     *
     * @param callName   the name of the call for the log
     * @param moduleName the module the call belongs to, or {@code null} if it is not known
     * @param text       the error as text
     * @param stack      the script stack of the error, or {@code null} if it has none
     */
    private void writeFailure(@NotNull String callName, @Nullable String moduleName, @NotNull String text, @Nullable String stack) {
        String location = "";
        String outerFileName = null;

        if (stack != null) {
            for (String stackLine : stack.split("\n")) {
                StackLocation frame = readStackLocation(stackLine);

                if (frame == null || ScriptPrelude.isPreludeSource(frame.fileName)) {
                    continue;
                }

                if (outerFileName == null) {
                    String originalLocation = this.sourceMap.findOriginalLocation(frame.fileName, frame.line);

                    location = originalLocation == null ? Exceptions.format(" ({0}:{1})", frame.fileName, frame.line)
                                                        : Exceptions.format(" ({0})", originalLocation);
                }

                outerFileName = frame.fileName;
            }
        }

        String logModuleName = moduleName != null ? moduleName : outerFileName != null ? outerFileName : this.mainName;

        this.logOutput.writeScriptError(logModuleName, Exceptions.format("{0} failed: {1}{2}", callName, text, location), text, stack);
    }

    /**
     * Stops the script and logs why, once.
     */
    private void stop(@NotNull String moduleName, @NotNull String message) {
        if (this.stopped) {
            return;
        }

        this.stopped = true;

        this.logOutput.write(LogLevel.ERROR, moduleName, message);
    }

    private void checkNotClosed() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The script runtime is closed.");
        }
    }

    /**
     * Closes resources.
     * <p>
     * The runtime closes its script machine and forgets its events, inputs and waiting script commands; later calls of {@link #start()},
     * {@link #runFrame(int)}, {@link #queueEvent}, {@link #queueModCommand}, {@link #decide}, {@link #callLocalInput}, {@link #callLocalFrame},
     * {@link #callRender}, {@link #submitCommands}, {@link #playLocalSounds()} and {@link #applyTerrainChanges()} fail. A second call does
     * nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed  = true;
        this.stopped = true;

        this.scriptGame.clear();
        this.host.closeMachine(this.machine);
    }
}
