package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.RuntimeStarter;
import org.fogofwarlabs.sc4j.screnhanced.TestModContextUtils;
import org.jetbrains.annotations.NotNull;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Runs the script tools ({@link ScriptTool}) with typed arguments and captured output.
 */
public final class TestScriptToolUtils {
    /**
     * Runs a tool that starts no game.
     *
     * @param tool      the tool
     * @param output    receives the result lines
     * @param errors    receives the failure messages
     * @param arguments the arguments of the tool
     * @return the exit status of the tool
     */
    public static int run(@NotNull ScriptTool tool, @NotNull OutputStream output, @NotNull OutputStream errors,
                          @NotNull String @NotNull ... arguments) {
        Path storageFolder = Path.of(TestModContextUtils.getShared().getFiles().getStorageFolder().getLocation());

        return run(tool, TestModContextUtils.create(storageFolder, RuntimeStarter.unavailable(), arguments), output, errors);
    }

    /**
     * Runs a tool in a context.
     *
     * @param tool    the tool
     * @param context the context of the run, which holds the arguments of the tool
     * @param output  receives the result lines
     * @param errors  receives the failure messages
     * @return the exit status of the tool
     */
    public static int run(@NotNull ScriptTool tool, @NotNull ModContext context, @NotNull OutputStream output, @NotNull OutputStream errors) {
        return tool.run(context, new PrintStream(output, true, StandardCharsets.UTF_8), new PrintStream(errors, true, StandardCharsets.UTF_8));
    }


    private TestScriptToolUtils() {
    }
}
