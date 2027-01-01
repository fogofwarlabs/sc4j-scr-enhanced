package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptCheckUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptFinding;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptHost;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;
import java.util.List;

/**
 * Checks a script folder ({@link ScriptCheckUtils}) and prints one line per finding. The tool succeeds if no finding is an error.
 * <p>
 * The script machines of the check come from a script host of the tool's own in the run's work scope, closed with the check.
 */
public final class ScriptCheckTool extends ScriptTool {
    /**
     * The id of the tool in the mod's manifest.
     */
    public static final @NotNull String ID = "check";

    /**
     * Creates a {@link ScriptCheckTool} instance.
     */
    public ScriptCheckTool() {
        super(ID, "<folder>");
    }


    /**
     * Does the work of the tool.
     *
     * @param context the context of the tool's run, which holds the tool's arguments
     * @param path    the first argument, the script folder
     * @param output  the stream of the result lines
     * @param errors  the stream of the failure messages that do not end the tool
     * @return {@code true} if the tool succeeded, {@code false} otherwise
     * @throws IllegalArgumentException if an argument is wrong
     * @throws IOException              if the folder cannot be read
     */
    @Override
    boolean execute(@NotNull ModContext context, @NotNull String path, @NotNull PrintStream output, @NotNull PrintStream errors) throws IOException {
        ProgramArguments arguments = context.getArguments();
        LocalFolder folder = arguments.getFolder(path);

        this.readOptions(arguments);

        List<ScriptFinding> findings;

        try (ScriptHost host = new ScriptHost(context.getWork(), context.getManifest().getVersion().toString())) {
            findings = ScriptCheckUtils.check(host, folder);
        }

        for (ScriptFinding finding : findings) {
            output.println(finding);
        }

        if (findings.isEmpty()) {
            output.println(Exceptions.format("No problems in {0}.", folder));
        }

        return ScriptCheckUtils.countErrors(findings) == 0;
    }
}
