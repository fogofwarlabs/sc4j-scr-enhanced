package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.engine.script.ScriptErrorType;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Gives the bootstrap of the prelude ({@link ScriptPrelude}) the scripts of a script runtime to load as CommonJS-style modules, as the host
 * functions {@code sc4j.resolveModule(requiringName, id)}, {@code sc4j.loadModule(name, globalNames)} ({@link ScriptModule#evaluate}) and
 * {@code sc4j.log(level, moduleName, message)}.
 * <p>
 * {@code require(id)} returns the {@code module.exports} of a script: an id that starts with {@code ./} or {@code ../} names a script relative
 * to the folder of the requiring script, any other id a script relative to the package root, and {@value ScriptPackage#SCRIPT_EXTENSION} is
 * added when the id does not end with it. Local code ({@link #setLocal}) loads no new module.
 */
final class ScriptModuleLoader {
    private static final char NAME_SEPARATOR = '/';
    private static final @NotNull String CURRENT_FOLDER_SEGMENT = ".";
    private static final @NotNull String PARENT_FOLDER_SEGMENT = "..";

    private static final @NotNull String RESOLVE_FUNCTION_NAME = "sc4j.resolveModule";
    private static final @NotNull String LOAD_FUNCTION_NAME = "sc4j.loadModule";
    private static final @NotNull String LOG_FUNCTION_NAME = "sc4j.log";

    /**
     * The log levels of {@code sc4j.log} by their number.
     */
    private static final @NotNull List<@NotNull LogLevel> LOG_LEVELS = List.of(LogLevel.INFO, LogLevel.WARNING, LogLevel.ERROR);

    /**
     * Resolves a {@code require} id to a script name.
     *
     * @param requiringName the name of the requiring script
     * @param id            the id
     * @return the script name, or {@code null} if the id is empty, starts with {@code /}, has an empty segment or leaves the package root
     */
    static @Nullable String resolveName(@NotNull String requiringName, @NotNull String id) {
        if (id.isEmpty() || id.charAt(0) == NAME_SEPARATOR) {
            return null;
        }

        List<String> segments = new ArrayList<>();

        if (id.startsWith(CURRENT_FOLDER_SEGMENT + NAME_SEPARATOR) || id.startsWith(PARENT_FOLDER_SEGMENT + NAME_SEPARATOR)) {
            String[] requiringSegments = requiringName.split(String.valueOf(NAME_SEPARATOR));

            segments.addAll(Arrays.asList(requiringSegments).subList(0, requiringSegments.length - 1));
        }

        for (String segment : id.split(String.valueOf(NAME_SEPARATOR), -1)) {
            if (segment.equals(CURRENT_FOLDER_SEGMENT)) {
                continue;
            }

            if (segment.equals(PARENT_FOLDER_SEGMENT)) {
                if (segments.isEmpty()) {
                    return null;
                }

                segments.removeLast();

                continue;
            }

            if (segment.isEmpty()) {
                return null;
            }

            segments.add(segment);
        }

        if (segments.isEmpty()) {
            return null;
        }

        String name = String.join(String.valueOf(NAME_SEPARATOR), segments);

        return name.endsWith(ScriptPackage.SCRIPT_EXTENSION) ? name : name + ScriptPackage.SCRIPT_EXTENSION;
    }


    private final @NotNull Map<String, byte[]> scripts;
    private final @NotNull ScriptLogOutput logOutput;

    private boolean local;

    /**
     * Creates a {@link ScriptModuleLoader} instance.
     *
     * @param scripts   the script contents by name
     * @param logOutput the output of {@code log}
     */
    ScriptModuleLoader(@NotNull Map<String, byte[]> scripts, @NotNull ScriptLogOutput logOutput) {
        this.scripts   = scripts;
        this.logOutput = logOutput;

        this.local = false;
    }

    /**
     * @return the script contents by name, as in the script package
     */
    @NotNull Map<String, byte[]> getScripts() {
        return this.scripts;
    }

    /**
     * Sets whether local code runs: loading a module then throws a {@code TypeError}.
     *
     * @param local {@code true} while local code runs
     */
    void setLocal(boolean local) {
        this.local = local;
    }

    /**
     * Defines the host functions of the module loading.
     *
     * @param machine the script machine
     * @throws ScriptException if the machine refuses a global name
     */
    void defineFunctions(@NotNull ScriptMachine machine) throws ScriptException {
        machine.defineFunction(RESOLVE_FUNCTION_NAME, 2, call -> {
            String id = call.getString(1);
            String name = resolveName(call.getString(0), id);

            if (name == null) {
                throw new ScriptException(ScriptErrorType.ERROR, Exceptions.format("The script name {0} is not valid.", id));
            }

            return name;
        });
        machine.defineFunction(LOAD_FUNCTION_NAME, 2, call -> {
            String name = call.getString(0);

            if (this.local) {
                throw new ScriptException(ScriptErrorType.TYPE_ERROR, Exceptions.format("Local code cannot load the module {0}.", name));
            }

            byte[] source = this.scripts.get(name);

            if (source == null) {
                throw new ScriptException(ScriptErrorType.ERROR, Exceptions.format("The script package has no script {0}.", name));
            }

            Set<String> globalNames = new HashSet<>();

            if (call.getPlainValue(1) instanceof List<?> names) {
                for (Object globalName : names) {
                    globalNames.add(String.valueOf(globalName));
                }
            }

            return new ScriptModule(name, new String(source, StandardCharsets.UTF_8)).evaluate(call.getMachine(), globalNames);
        });
        machine.defineFunction(LOG_FUNCTION_NAME, 3, call -> {
            this.logOutput.write(LOG_LEVELS.get(call.getInt(0)), call.getString(1), call.getString(2));

            return null;
        });
    }
}
