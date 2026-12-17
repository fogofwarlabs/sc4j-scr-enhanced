package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.scr.extension.ScrToolExtension;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Registers the command line tool of SC:R Enhanced Script ({@link ScriptTool}) as the mod's tool {@value #TOOL_ID}
 * ({@code SC4J tool scr-enhanced script <command>}); its result lines go to the standard output and its failure messages to the standard error.
 */
public final class ScriptToolExtension implements ScrToolExtension {
    /**
     * The id of the tool in the mod's manifest.
     */
    public static final @NotNull String TOOL_ID = "script";

    /**
     * @return the tool id, an entry of the manifest's {@code tools}
     */
    @Override
    public @NotNull String getToolId() {
        return TOOL_ID;
    }

    /**
     * Runs the tool to its end.
     * <p>
     * The tool's script machines come from a script host in the run's work scope, closed when the tool ends.
     *
     * @param run       the mod's run: context, game definition, resources, formats and services
     * @param arguments the tool's arguments
     * @return the tool's exit status, {@code 0} for success
     */
    @Override
    public int run(@NotNull ModRun run, @NotNull List<@NotNull String> arguments) {
        try (ScriptHost host = new ScriptHost(run.getContext().getWork())) {
            return ScriptTool.run(host, arguments.toArray(String[]::new), System.out, System.err);
        }
    }
}
