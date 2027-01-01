package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageFileScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.*;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptLogOutput;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates a map script with the game API of a game from the text of its main script and records its log output as lines
 * {@code LEVEL module: message}. Closing the scenario closes the map script.
 */
final class ScriptGameScenario implements ScriptLogOutput, AutoCloseable {
    static final long SEED = 0x5C4E5L;
    /**
     * Defines {@code error(fn)}, which returns the name of the error {@code fn} throws, or {@code "none"}.
     */
    static final @NotNull String ERROR_FUNCTION = """
                                                  function error(fn) {
                                                      try {
                                                          fn();
                                                          return 'none';
                                                      } catch (e) {
                                                          return e.name;
                                                      }
                                                  }
                                                  """;

    /**
     * The files of {@link #createGraphicsResources()}.
     */
    static final @NotNull String GRP_NAME = "units/marine.grp";
    static final @NotNull String HD_ANIM_NAME = "units/marine.anim";
    static final @NotNull String HD2_ANIM_NAME = "units/marine-hd2.anim";

    private static final @NotNull String MAIN_NAME = "main.js";
    private static final @NotNull String MANIFEST = "{\"name\": \"Test\", \"main\": \"" + MAIN_NAME + "\", \"api\": \"1\"}";

    /**
     * Creates the resources of a GRP, an HD anim and an HD2 anim.
     */
    static @NotNull ScriptResources createGraphicsResources() throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();

        files.put(GRP_NAME, ImageFileScenario.createGrp(0));
        files.put(HD_ANIM_NAME, ImageFileScenario.createAnim(ImageFileScenario.HD_SCALE));
        files.put(HD2_ANIM_NAME, ImageFileScenario.createAnim(ImageFileScenario.HD2_SCALE));

        return ScriptMapScenario.createResources(files);
    }

    /**
     * Creates a {@link ScriptGameScenario} instance whose map script runs on the debug build from its creation and is not started.
     */
    static @NotNull ScriptGameScenario createDebuggable(@NotNull Game game, @NotNull String mainSource) throws IOException {
        return new ScriptGameScenario(game, mainSource, ScriptResources.EMPTY, MapScript.STEP_LIMIT, true);
    }


    private final @NotNull List<String> lines;

    private final @NotNull MapScript script;

    /**
     * Creates a {@link ScriptGameScenario} instance on a new game without game data, with a map script that is not started.
     */
    ScriptGameScenario(@NotNull String mainSource) throws IOException {
        this(mainSource, ScriptResources.EMPTY);
    }

    /**
     * Creates a {@link ScriptGameScenario} instance with resources on a new game without game data, with a map script that is not started.
     */
    ScriptGameScenario(@NotNull String mainSource, @NotNull ScriptResources resources) throws IOException {
        this(TestGameUtils.createGame(), mainSource, resources);
    }

    /**
     * Creates a {@link ScriptGameScenario} instance without resources, with a map script that is not started.
     */
    ScriptGameScenario(@NotNull Game game, @NotNull String mainSource) throws IOException {
        this(game, mainSource, ScriptResources.EMPTY);
    }

    /**
     * Creates a {@link ScriptGameScenario} instance with the map script's default step limit, with a map script that is not started.
     */
    ScriptGameScenario(@NotNull Game game, @NotNull String mainSource, @NotNull ScriptResources resources) throws IOException {
        this(game, mainSource, resources, MapScript.STEP_LIMIT);
    }

    /**
     * Creates a {@link ScriptGameScenario} instance with a map script that is not started.
     */
    ScriptGameScenario(@NotNull Game game, @NotNull String mainSource, @NotNull ScriptResources resources, long stepLimit) throws IOException {
        this(game, mainSource, resources, stepLimit, false);
    }

    private ScriptGameScenario(@NotNull Game game, @NotNull String mainSource, @NotNull ScriptResources resources, long stepLimit,
                               boolean debuggable) throws IOException {
        ScriptPackage scriptPackage = ScriptPackage.create(ScriptManifest.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)),
                                                           Map.of(MAIN_NAME, mainSource.getBytes(StandardCharsets.UTF_8)), Map.of());

        this.lines = new ArrayList<>();

        this.script = MapScript.create(TestScriptHostUtils.getHost(), scriptPackage, game, resources, SEED, stepLimit, this, debuggable);
    }

    /**
     * @return the map script
     */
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
        return this.getInfoMessages(0);
    }

    /**
     * @param first the index of the first message returned
     * @return the messages of the info lines so far from an index on, without level and module
     */
    @NotNull List<@NotNull String> getInfoMessages(int first) {
        List<String> messages = new ArrayList<>();
        String prefix = LogLevel.INFO.getTitle() + ' ';

        for (String line : this.lines) {
            if (line.startsWith(prefix)) {
                messages.add(line.substring(line.indexOf(": ") + 2));
            }
        }

        return messages.subList(first, messages.size());
    }


    /**
     * Runs frames of the started map script.
     *
     * @param first the number of the first frame
     * @param count the number of frames
     */
    void runFrames(int first, int count) {
        for (int frame = first; frame < first + count; frame++) {
            this.script.runFrame(frame);
        }
    }


    @Override
    public void write(@NotNull LogLevel level, @NotNull String moduleName, @NotNull String message) {
        this.lines.add(level.getTitle() + ' ' + moduleName + ": " + message);
    }


    @Override
    public void close() {
        this.script.close();
    }
}
