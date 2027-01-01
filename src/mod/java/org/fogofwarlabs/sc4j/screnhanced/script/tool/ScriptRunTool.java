package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.engine.mod.StartedRuntime;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptRunner;
import org.fogofwarlabs.sc4j.screnhanced.script.inspector.ScriptGameInspector;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;
import java.time.Duration;
import java.util.Map;

/**
 * Packs a script folder, with whole source maps, into a copy of a map and starts a new run of SC:R Enhanced on it until the game ends
 * ({@link ScriptRunner}). The tool succeeds if the game ended normally.
 * <p>
 * The game is a Use Map Settings game without the briefing of the map, or a melee game with {@value #MELEE_OPTION}; {@value #LAN_OPTION} hosts it
 * as a LAN game. {@value #WATCH_OPTION} packs again on every change of the folder. {@value #INSPECT_OPTION} switches the DevTools console on, by
 * default at the port {@value ScriptGameInspector#DEFAULT_PORT}; it excludes {@value #LAN_OPTION}.
 */
public final class ScriptRunTool extends ScriptTool {
    /**
     * The id of the tool in the mod's manifest.
     */
    public static final @NotNull String ID = "run";
    /**
     * The option that starts the map as a melee game instead of a Use Map Settings game.
     */
    public static final @NotNull String MELEE_OPTION = "--melee";
    /**
     * The option that hosts the game as a LAN game, which runs with the rules of a network game.
     */
    public static final @NotNull String LAN_OPTION = "--lan";
    /**
     * The option that packs again on every change of the script folder.
     */
    public static final @NotNull String WATCH_OPTION = "--watch";
    /**
     * The option that switches the DevTools console on, at the default port or, as {@code --inspect=<port>}, at a port; a LAN run refuses it.
     */
    public static final @NotNull String INSPECT_OPTION = "--inspect";

    /**
     * The milliseconds between two looks at the script folder while the game runs.
     */
    private static final long WATCH_INTERVAL_MILLISECONDS = 500;

    /**
     * Reads the port of {@value #INSPECT_OPTION}.
     *
     * @param text the value of the option, empty for the option alone
     * @return the port, {@link ScriptGameInspector#DEFAULT_PORT} for the option alone
     * @throws IllegalArgumentException if the text is not a port number
     */
    private static int parsePort(@NotNull String text) {
        if (text.isEmpty()) {
            return ScriptGameInspector.DEFAULT_PORT;
        }

        try {
            int port = Integer.parseInt(text);

            if (port > 0 && port <= ScriptGameInspector.LARGEST_PORT) {
                return port;
            }
        } catch (NumberFormatException exception) {
            // The text is no number.
        }

        throw Exceptions.newIllegalArgumentException("The port {0} of {1} is not a port number.", text, INSPECT_OPTION);
    }


    /**
     * Creates a {@link ScriptRunTool} instance.
     */
    public ScriptRunTool() {
        super(ID, "<map> --script <folder> [--melee] [--lan] [--watch] [--inspect[=<port>]]",
              ScriptToolOption.ofRequiredValue(SCRIPT_OPTION),
              ScriptToolOption.ofFlag(MELEE_OPTION), ScriptToolOption.ofFlag(LAN_OPTION),
              ScriptToolOption.ofFlag(WATCH_OPTION), ScriptToolOption.ofAttachedValue(INSPECT_OPTION));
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
     * @throws IOException              if the script folder cannot be packed or the game cannot be started
     * @throws InterruptedException     if the tool is interrupted while it waits
     */
    @Override
    boolean execute(@NotNull ModContext context, @NotNull String path, @NotNull PrintStream output, @NotNull PrintStream errors) throws IOException,
                                                                                                                                        InterruptedException {
        ProgramArguments arguments = context.getArguments();
        LocalFile map = requireMap(arguments, path);
        Map<String, String> values = this.readOptions(arguments);
        int inspectPort = values.containsKey(INSPECT_OPTION) ? parsePort(values.get(INSPECT_OPTION)) : ScriptRunner.NO_INSPECT_PORT;

        if (inspectPort != ScriptRunner.NO_INSPECT_PORT && values.containsKey(LAN_OPTION)) {
            throw Exceptions.newIllegalArgumentException("The options {0} and {1} exclude each other.", INSPECT_OPTION, LAN_OPTION);
        }

        LocalFolder scriptFolder = arguments.getFolder(values.get(SCRIPT_OPTION));
        ScriptRunner runner = new ScriptRunner(context, map, scriptFolder, values.containsKey(MELEE_OPTION), values.containsKey(LAN_OPTION),
                                               inspectPort);
        boolean watching = values.containsKey(WATCH_OPTION);

        printPacked(output, runner.pack(), runner.getPackedMap());

        StartedRuntime started = runner.start();

        if (inspectPort != ScriptRunner.NO_INSPECT_PORT) {
            output.println(Exceptions.format("DevTools console on {0}:{1} once the game runs: open chrome://inspect and add {0}:{1} to its targets.",
                                             ScriptInspector.HOST, Integer.toString(inspectPort)));
        }

        if (watching) {
            output.println("Watching the script folder: a change is packed again and loads when the map starts again.");
        }

        while (!started.waitFor(Duration.ofMillis(WATCH_INTERVAL_MILLISECONDS))) {
            if (!watching) {
                continue;
            }

            try {
                if (runner.repackIfChanged()) {
                    output.println("Packed the changed script folder; restart the map to load it.");
                }
            } catch (IOException exception) {
                errors.println(exception.getMessage());
            }
        }

        return started.waitFor() == 0;
    }
}
