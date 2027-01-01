package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptProjectUtils;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;

/**
 * Writes a new script folder, or with {@value #TYPESCRIPT_OPTION} a TypeScript project ({@link ScriptProjectUtils}).
 */
public final class ScriptInitTool extends ScriptTool {
    /**
     * The id of the tool in the mod's manifest.
     */
    public static final @NotNull String ID = "init";
    /**
     * The option that writes a TypeScript project.
     */
    public static final @NotNull String TYPESCRIPT_OPTION = "--ts";

    /**
     * Creates a {@link ScriptInitTool} instance.
     */
    public ScriptInitTool() {
        super(ID, "<folder> [--ts]", ScriptToolOption.ofFlag(TYPESCRIPT_OPTION));
    }


    /**
     * Does the work of the tool.
     *
     * @param context the context of the tool's run, which holds the tool's arguments
     * @param path    the first argument, the folder to write
     * @param output  the stream of the result lines
     * @param errors  the stream of the failure messages that do not end the tool
     * @return {@code true} if the tool succeeded, {@code false} otherwise
     * @throws IllegalArgumentException if an argument is wrong
     * @throws IOException              if the folder is not empty or cannot be written
     */
    @Override
    boolean execute(@NotNull ModContext context, @NotNull String path, @NotNull PrintStream output, @NotNull PrintStream errors) throws IOException {
        ProgramArguments arguments = context.getArguments();
        LocalFolder folder = arguments.getSaveFolder(path);

        if (this.readOptions(arguments).containsKey(TYPESCRIPT_OPTION)) {
            ScriptProjectUtils.writeTypeScriptProject(folder);
            output.println(Exceptions.format("Wrote the TypeScript project {0}; its script folder is {1}.", folder,
                                             folder.getFolder(ScriptProjectUtils.SCRIPT_FOLDER)));

            return true;
        }

        ScriptProjectUtils.writeProject(folder);
        output.println(Exceptions.format("Wrote the script folder {0}.", folder));

        return true;
    }
}
