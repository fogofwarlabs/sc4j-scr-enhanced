package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptSourceMap;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;
import java.util.Map;

/**
 * Maps locations of protected scripts back to the original ones with a source map ({@link ScriptSourceMap}): with {@value #AT_OPTION} it
 * prints the original location of one location, with {@value #LOG_OPTION} a file, such as a player's log, with the original locations.
 */
public final class ScriptTraceTool extends ScriptTool {
    /**
     * The id of the tool in the mod's manifest.
     */
    public static final @NotNull String ID = "trace";
    /**
     * The option that names one location {@code <script>:<line>}.
     */
    public static final @NotNull String AT_OPTION = "--at";
    /**
     * The option that names a file whose locations are mapped.
     */
    public static final @NotNull String LOG_OPTION = "--log";

    private static final char LOCATION_SEPARATOR = ':';

    /**
     * Creates a {@link ScriptTraceTool} instance.
     */
    public ScriptTraceTool() {
        super(ID, "<source map> (--at <script>:<line> | --log <file>)", ScriptToolOption.ofValue(AT_OPTION), ScriptToolOption.ofValue(LOG_OPTION));
    }


    /**
     * Does the work of the tool.
     *
     * @param context the context of the tool's run, which holds the tool's arguments
     * @param path    the first argument, the source map
     * @param output  the stream of the result lines
     * @param errors  the stream of the failure messages that do not end the tool
     * @return {@code true} if the tool succeeded, {@code false} otherwise
     * @throws IllegalArgumentException if an argument is wrong
     * @throws IOException              if a file cannot be read or the source map does not have the location
     */
    @Override
    boolean execute(@NotNull ModContext context, @NotNull String path, @NotNull PrintStream output, @NotNull PrintStream errors) throws IOException {
        ProgramArguments arguments = context.getArguments();
        LocalFile sourceMapFile = arguments.getFile(path);
        Map<String, String> values = this.readOptions(arguments);

        if (values.size() != 1) {
            throw Exceptions.newIllegalArgumentException("The command {0} needs {1} or {2}.", ID, AT_OPTION, LOG_OPTION);
        }

        if (!sourceMapFile.exists()) {
            throw Exceptions.newIOException("The source map {0} is not a file.", sourceMapFile);
        }

        ScriptSourceMap sourceMap = ScriptSourceMap.read(sourceMapFile);
        String location = values.get(AT_OPTION);

        if (location == null) {
            output.print(sourceMap.translate(arguments.getFile(values.get(LOG_OPTION)).readText()));

            return true;
        }

        int separator = location.lastIndexOf(LOCATION_SEPARATOR);
        String scriptName = location.substring(0, Math.max(separator, 0));
        int line;

        try {
            line = Integer.parseInt(location.substring(separator + 1));
        } catch (NumberFormatException exception) {
            throw Exceptions.newIllegalArgumentException("The location {0} is not <script>:<line>.", location);
        }

        String originalLocation = sourceMap.findOriginalLocation(scriptName, line);

        if (originalLocation == null) {
            throw Exceptions.newIOException("The source map {0} has no line {1} of {2}.", sourceMapFile, line, scriptName);
        }

        output.println(originalLocation);

        return true;
    }
}
