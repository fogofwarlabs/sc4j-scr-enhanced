package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs one command line tool of SC:R Enhanced Script ({@code SC4J tool scr-enhanced <id> <path> [<options>]}).
 * <p>
 * The first argument is the path the tool works on; the options that the tool declares follow it in any order, each once. The result lines go
 * to the standard output and the failure messages to the standard error, for wrong arguments with the usage of the tool. The exit status is
 * {@code 0} if the tool succeeded, {@code 1} otherwise.
 */
public abstract class ScriptTool implements ModTool {
    /**
     * The option that names the script folder of {@value ScriptPackTool#ID} and {@value ScriptRunTool#ID}.
     */
    public static final @NotNull String SCRIPT_OPTION = "--script";
    /**
     * The option that names the output file of {@value ScriptPackTool#ID} and the output folder of {@value ScriptUnpackTool#ID}.
     */
    public static final @NotNull String OUTPUT_OPTION = "-o";

    private static final int PATH_ARGUMENT = 0;
    private static final int FIRST_OPTION_ARGUMENT = 1;
    private static final int SUCCESS_EXIT = 0;
    private static final int FAILURE_EXIT = 1;

    /**
     * Returns the map file that an argument names.
     *
     * @param arguments the arguments of the tool
     * @param path      the argument
     * @return the map file
     * @throws IllegalArgumentException if the argument is no path
     * @throws IOException              if the path names no file
     */
    static @NotNull LocalFile requireMap(@NotNull ProgramArguments arguments, @NotNull String path) throws IOException {
        LocalFile map = arguments.getFile(path);

        if (!map.exists()) {
            throw Exceptions.newIOException("The map {0} is not a file.", map);
        }

        return map;
    }

    /**
     * Prints what a map was packed with.
     *
     * @param output        the stream of the result lines
     * @param scriptPackage the package in the map
     * @param packedMap     the map with the package
     */
    static void printPacked(@NotNull PrintStream output, @NotNull ScriptPackage scriptPackage, @NotNull LocalFile packedMap) {
        output.println(Exceptions.format("Packed into {0}: scripts {1}, resources {2}.", packedMap, scriptPackage.getScripts().size(),
                                         scriptPackage.getResources().size()));
    }


    private final @NotNull String id;
    private final @NotNull String usage;
    private final @NotNull List<@NotNull ScriptToolOption> options;

    /**
     * Creates a {@link ScriptTool} instance.
     *
     * @param id      the id of the tool in the mod's manifest
     * @param usage   the arguments of the tool as its usage shows them
     * @param options the options of the tool
     */
    ScriptTool(@NotNull String id, @NotNull String usage, @NotNull ScriptToolOption @NotNull ... options) {
        this.id      = id;
        this.usage   = usage;
        this.options = List.of(options);
    }


    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value, and changed settings are not saved.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return the tool's exit status, {@code 0} for success
     */
    @Override
    public final int run(@NotNull ModContext context) {
        return this.run(context, System.out, System.err);
    }

    /**
     * Runs the tool to its end and prints to the given streams.
     *
     * @param context the context of the tool's run, which holds the tool's arguments
     * @param output  the stream of the result lines
     * @param errors  the stream of the failure messages
     * @return the tool's exit status, {@code 0} for success
     */
    public final int run(@NotNull ModContext context, @NotNull PrintStream output, @NotNull PrintStream errors) {
        List<String> texts = context.getArguments().getTexts();

        try {
            if (texts.isEmpty()) {
                throw Exceptions.newIllegalArgumentException("A path is needed.");
            }

            return this.execute(context, texts.get(PATH_ARGUMENT), output, errors) ? SUCCESS_EXIT : FAILURE_EXIT;
        } catch (IllegalArgumentException exception) {
            errors.println(exception.getMessage());
            errors.println(Exceptions.format("Usage: {0} {1}", this.id, this.usage));

            return FAILURE_EXIT;
        } catch (IOException exception) {
            errors.println(exception.getMessage());

            return FAILURE_EXIT;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            errors.println("The run was interrupted.");

            return FAILURE_EXIT;
        }
    }

    /**
     * Does the work of the tool.
     *
     * @param context the context of the tool's run, which holds the tool's arguments
     * @param path    the first argument
     * @param output  the stream of the result lines
     * @param errors  the stream of the failure messages that do not end the tool
     * @return {@code true} if the tool succeeded, {@code false} otherwise
     * @throws IllegalArgumentException if an argument is wrong
     * @throws IOException              if a file cannot be used
     * @throws InterruptedException     if the tool is interrupted while it waits
     */
    abstract boolean execute(@NotNull ModContext context, @NotNull String path, @NotNull PrintStream output, @NotNull PrintStream errors) throws IOException,
                                                                                                                                                 InterruptedException;


    /**
     * Reads the options after the path.
     *
     * @param arguments the arguments of the tool
     * @return the option values by option name, an empty value for an option without one
     * @throws IllegalArgumentException if an option is unknown, repeated, without its value or missing
     */
    final @NotNull Map<@NotNull String, @NotNull String> readOptions(@NotNull ProgramArguments arguments) {
        List<String> texts = arguments.getTexts();
        Map<String, String> values = new HashMap<>();
        int index = FIRST_OPTION_ARGUMENT;

        while (index < texts.size()) {
            String text = texts.get(index);
            ScriptToolOption option = this.options.stream().filter(declared -> declared.matches(text)).findFirst().orElse(null);

            if (option == null || option.isValueNextArgument() && index + 1 == texts.size()) {
                throw Exceptions.newIllegalArgumentException("Unknown option or missing value: {0}", text);
            }

            String value = option.isValueNextArgument() ? texts.get(index + 1) : option.readAttachedValue(text);

            if (values.putIfAbsent(option.getName(), value) != null) {
                throw Exceptions.newIllegalArgumentException("Repeated option: {0}", option.getName());
            }

            index += option.isValueNextArgument() ? 2 : 1;
        }

        for (ScriptToolOption option : this.options) {
            if (option.isRequired() && !values.containsKey(option.getName())) {
                throw Exceptions.newIllegalArgumentException("The command {0} needs {1}.", this.id, option.getName());
            }
        }

        return values;
    }
}
