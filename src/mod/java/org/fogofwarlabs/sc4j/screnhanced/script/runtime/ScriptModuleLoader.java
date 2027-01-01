package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.engine.script.ScriptApiDefinition;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Gives the bootstrap of the prelude ({@link ScriptPrelude}) the scripts of a map script to load as CommonJS-style modules, in the functions
 * {@code resolveModule(requiringName, id)}, {@code loadModule(name, globalNames)} ({@link ScriptModule#evaluate}) and
 * {@code log(level, moduleName, message)} of the host namespace {@value #NAMESPACE_NAME}.
 * <p>
 * {@code require(id)} returns the {@code module.exports} of a script: an id that starts with {@code ./} or {@code ../} names a script relative
 * to the folder of the requiring script, any other id a script relative to the package root, and {@value ScriptPackage#SCRIPT_EXTENSION} is
 * added when the id does not end with it. Local code ({@link #setLocal}) loads no new module.
 */
final class ScriptModuleLoader {
    private static final char NAME_SEPARATOR = '/';
    private static final @NotNull String CURRENT_FOLDER_SEGMENT = ".";
    private static final @NotNull String PARENT_FOLDER_SEGMENT = "..";

    private static final @NotNull String NAMESPACE_NAME = "modules";

    /**
     * The log levels of the function {@code log} by their number.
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
     * Defines the functions of the module loading in a host namespace.
     *
     * @param definition the script API
     */
    void defineFunctions(@NotNull ScriptApiDefinition definition) {
        ScriptNamespace namespace = definition.createHostNamespace(NAMESPACE_NAME);

        namespace.defineFunction("resolveModule", 2, call -> {
            String id = call.getString(1);
            String name = resolveName(call.getString(0), id);

            if (name == null) {
                throw ScriptException.newError("The script name {0} is not valid.", id);
            }

            return name;
        });
        namespace.defineFunction("loadModule", 2, call -> {
            String name = call.getString(0);

            if (this.local) {
                throw ScriptException.newTypeError("Local code cannot load the module {0}.", name);
            }

            byte[] source = this.scripts.get(name);

            if (source == null) {
                throw ScriptException.newError("The script package has no script {0}.", name);
            }

            Set<String> globalNames = new HashSet<>();

            if (call.findPlainValue(1) instanceof List<?> names) {
                for (Object globalName : names) {
                    globalNames.add(String.valueOf(globalName));
                }
            }

            return new ScriptModule(name, new String(source, StandardCharsets.UTF_8)).evaluate(call.getMachine(), globalNames);
        });
        namespace.defineFunction("log", 3, call -> {
            this.logOutput.write(LOG_LEVELS.get(call.getInt(0)), call.getString(1), call.getString(2));

            return null;
        });
    }
}
