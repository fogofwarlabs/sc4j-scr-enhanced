package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptManifest;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptPackage;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.TestScriptHostUtils;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates map scripts from script texts on a game without game data and records their log output as lines {@code LEVEL module: message}.
 * <p>
 * Closing the scenario closes its map script.
 */
final class MapScriptScenario implements ScriptLogOutput, AutoCloseable {
    static final @NotNull String MAIN_NAME = "main.js";
    static final long SEED = 0x5C4E5L;

    private static final @NotNull String MANIFEST = "{\"name\": \"Test\", \"main\": \"" + MAIN_NAME + "\", \"api\": \"1\"}";

    /**
     * Creates a script package.
     *
     * @param namesAndSources the script names and texts, alternating; the main script is {@value #MAIN_NAME}
     * @return the created {@link ScriptPackage} instance
     * @throws IOException if the package cannot be created
     */
    static @NotNull ScriptPackage createPackage(@NotNull String @NotNull ... namesAndSources) throws IOException {
        Map<String, byte[]> scripts = new LinkedHashMap<>();

        for (int index = 0; index < namesAndSources.length; index += 2) {
            scripts.put(namesAndSources[index], namesAndSources[index + 1].getBytes(StandardCharsets.UTF_8));
        }

        return ScriptPackage.create(ScriptManifest.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)), scripts, Map.of());
    }

    /**
     * Creates a {@link MapScriptScenario} instance whose main script is the given text, with {@link #SEED} and the default step limit,
     * and starts its map script.
     */
    static @NotNull MapScriptScenario start(@NotNull String mainSource) throws IOException {
        MapScriptScenario scenario = new MapScriptScenario(createPackage(MAIN_NAME, mainSource), SEED, MapScript.STEP_LIMIT);

        scenario.getScript().start();

        return scenario;
    }

    /**
     * Runs a package with a seed for a number of frames and returns the log lines.
     */
    static @NotNull List<@NotNull String> run(@NotNull ScriptPackage scriptPackage, long seed, int frameCount) {
        try (MapScriptScenario scenario = new MapScriptScenario(scriptPackage, seed, MapScript.STEP_LIMIT)) {
            scenario.getScript().start();
            scenario.runFrames(frameCount);

            return scenario.getLines();
        }
    }


    private final @NotNull List<String> lines;
    private final @NotNull MapScript script;

    /**
     * Creates a {@link MapScriptScenario} instance on a new game without game data, with a map script that is not started.
     */
    MapScriptScenario(@NotNull ScriptPackage scriptPackage, long seed, long stepLimit) {
        this(scriptPackage, TestGameUtils.createGame(), seed, stepLimit);
    }

    /**
     * Creates a {@link MapScriptScenario} instance on a game, with a map script that is not started.
     */
    MapScriptScenario(@NotNull ScriptPackage scriptPackage, @NotNull Game game, long seed, long stepLimit) {
        this.lines  = new ArrayList<>();
        this.script = MapScript.create(TestScriptHostUtils.getHost(), scriptPackage, game, ScriptResources.EMPTY, seed, stepLimit, this);
    }

    @NotNull MapScript getScript() {
        return this.script;
    }

    /**
     * @return the log lines so far
     */
    @NotNull List<@NotNull String> getLines() {
        return List.copyOf(this.lines);
    }

    /**
     * @return the messages of the info lines so far, without level and module
     */
    @NotNull List<@NotNull String> getInfoMessages() {
        List<String> messages = new ArrayList<>();
        String prefix = LogLevel.INFO.getTitle() + ' ';

        for (String line : this.lines) {
            if (line.startsWith(prefix)) {
                messages.add(line.substring(line.indexOf(": ") + 2));
            }
        }

        return messages;
    }


    /**
     * Runs the first frames of the started map script, from frame {@code 0}.
     *
     * @param count the number of frames
     */
    void runFrames(int count) {
        for (int frame = 0; frame < count; frame++) {
            this.script.runFrame(frame);
        }
    }


    /**
     * Writes one message.
     *
     * @param level      the message level
     * @param moduleName the name of the module that the message belongs to
     * @param message    the message
     */
    @Override
    public void write(@NotNull LogLevel level, @NotNull String moduleName, @NotNull String message) {
        this.lines.add(level.getTitle() + ' ' + moduleName + ": " + message);
    }

    /**
     * Closes the map script.
     */
    @Override
    public void close() {
        this.script.close();
    }
}
