package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptStorageUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptTrailer;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;

/**
 * Writes the script package of a map to a folder, which must be absent or hold only hidden entries. A protected map is refused.
 */
public final class ScriptUnpackTool extends ScriptTool {
    /**
     * The id of the tool in the mod's manifest.
     */
    public static final @NotNull String ID = "unpack";

    /**
     * Creates a {@link ScriptUnpackTool} instance.
     */
    public ScriptUnpackTool() {
        super(ID, "<map> -o <folder>", ScriptToolOption.ofRequiredValue(OUTPUT_OPTION));
    }


    /**
     * Does the work of the tool.
     *
     * @param context the context of the tool's run, which holds the tool's arguments
     * @param path    the first argument, the map
     * @param output  the stream of the result lines
     * @param errors  the stream of the failure messages that do not end the tool
     * @return {@code true} if the tool succeeded, {@code false} otherwise
     * @throws IllegalArgumentException if an argument is wrong
     * @throws IOException              if the map has no script package or is protected, or a file cannot be read or written
     */
    @Override
    boolean execute(@NotNull ModContext context, @NotNull String path, @NotNull PrintStream output, @NotNull PrintStream errors) throws IOException {
        ProgramArguments arguments = context.getArguments();
        LocalFile map = requireMap(arguments, path);
        LocalFolder outputFolder = arguments.getSaveFolder(this.readOptions(arguments).get(OUTPUT_OPTION));
        ScriptTrailer trailer = ScriptStorageUtils.readTrailer(map.readAllBytes(), map.getLocation());

        if (trailer == null) {
            throw Exceptions.newIOException("The map {0} has no script package.", map);
        }

        if (trailer.isProtected()) {
            throw Exceptions.newIOException("The map {0} is protected; its scripts and resources are not unpacked.", map);
        }

        ScriptPackage scriptPackage = trailer.createPackage();

        scriptPackage.writeFolder(outputFolder);
        output.println(Exceptions.format("Unpacked {0} scripts and {1} resources into {2}.", scriptPackage.getScripts().size(),
                                         scriptPackage.getResources().size(), outputFolder));

        return true;
    }
}
