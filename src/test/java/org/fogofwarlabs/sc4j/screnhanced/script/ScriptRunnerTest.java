package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.RuntimeStarter;
import org.fogofwarlabs.sc4j.engine.mod.StartedRuntime;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.screnhanced.TestModContextUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptRunTool;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptTool;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.TestScriptToolUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests that {@link ScriptRunner} packs a map into the storage of the mod, starts the mod again on it and repacks on change.
 */
final class ScriptRunnerTest {
    private static final byte @NotNull [] VERSION_PAYLOAD = {(byte) 0xCD, 0x00};
    private static final @NotNull String MAP_NAME = "Arena.scx";
    private static final @NotNull String PACKED_FOLDER = "storage/script-run";
    private static final @NotNull Map<String, String> SCRIPT_FOLDER = Map.of(
            ScriptManifest.FILE_NAME, "{\"name\": \"Arena\", \"main\": \"main.js\", \"api\": \"1\"}",
            "main.js", "function onStart() {\n    game.print('first');\n}\n",
            "jsconfig.json", "{}"
    );
    private static final long MODIFIED_TIME = 1_700_000_000_000L;

    /**
     * Records the arguments of the runs it starts, which have ended with an exit value.
     */
    private static final class RecordingStarter implements RuntimeStarter {
        private final int exitValue;

        private final @NotNull List<@NotNull List<@NotNull String>> runs;

        private RecordingStarter(int exitValue) {
            this.exitValue = exitValue;

            this.runs = new ArrayList<>();
        }

        @Override
        public @NotNull StartedRuntime start(@NotNull List<@NotNull String> modArguments) {
            this.runs.add(List.copyOf(modArguments));

            return new EndedRuntime(this.exitValue);
        }
    }

    /**
     * A run that has ended.
     */
    private static final class EndedRuntime implements StartedRuntime {
        private final int exitValue;

        private EndedRuntime(int exitValue) {
            this.exitValue = exitValue;
        }

        @Override
        public int waitFor() {
            return this.exitValue;
        }

        @Override
        public boolean waitFor(@NotNull Duration timeout) {
            return true;
        }

        @Override
        public void stop() {
        }
    }

    /**
     * Creates a runner of the map and the script folder of a test folder, whose storage folder is {@code storage}.
     */
    private static @NotNull ScriptRunner createRunner(@NotNull Path folder, @NotNull RuntimeStarter starter, boolean melee, boolean lan,
                                                      int inspectPort) throws IOException {
        Path scriptFolder = folder.resolve("script");

        ScriptMapScenario.writeFolder(scriptFolder, SCRIPT_FOLDER);

        return new ScriptRunner(TestModContextUtils.create(folder.resolve("storage"), starter), LocalFile.of(writeMap(folder)),
                                LocalFolder.of(scriptFolder), melee, lan, inspectPort);
    }

    private static int runTool(@NotNull Path folder, @NotNull RuntimeStarter starter, @NotNull String @NotNull ... arguments) {
        return TestScriptToolUtils.run(new ScriptRunTool(), TestModContextUtils.create(folder.resolve("storage"), starter, arguments),
                                       OutputStream.nullOutputStream(), OutputStream.nullOutputStream());
    }

    private static @NotNull Path writeMap(@NotNull Path folder) throws IOException {
        Path map = folder.resolve(MAP_NAME);

        Files.write(map, ScriptMapScenario.createMap(ScriptMapScenario.createSection(ChkFile.VERSION_SECTION, VERSION_PAYLOAD)));

        return map;
    }

    private static @NotNull ScriptPackage readPackedPackage(@NotNull Path packedMap) throws IOException {
        ScriptPackage scriptPackage = ScriptStorageUtils.readPackage(Files.readAllBytes(packedMap), packedMap.toString());

        Assertions.assertNotNull(scriptPackage);

        return scriptPackage;
    }


    @Test
    void pack_should_write_the_map_copy_into_the_mod_storage(@TempDir @NotNull Path folder) throws IOException {
        ScriptRunner runner = createRunner(folder, new RecordingStarter(0), false, false, ScriptRunner.NO_INSPECT_PORT);
        byte[] original = Files.readAllBytes(folder.resolve(MAP_NAME));
        ScriptPackage packed = runner.pack();
        Path packedMap = folder.resolve(PACKED_FOLDER).resolve(MAP_NAME);
        ScriptPackage read = readPackedPackage(packedMap);

        Assertions.assertEquals(LocalFile.of(packedMap), runner.getPackedMap());
        Assertions.assertEquals(packed.getScripts().keySet(), read.getScripts().keySet());
        Assertions.assertArrayEquals(original, Files.readAllBytes(folder.resolve(MAP_NAME)));
    }

    @Test
    void start_should_run_the_packed_map_with_the_arguments_of_its_game(@TempDir @NotNull Path folder) throws IOException {
        String packedMap = folder.resolve(PACKED_FOLDER).resolve(MAP_NAME).toAbsolutePath().toString();
        RecordingStarter starter = new RecordingStarter(0);

        for (boolean lan : new boolean[]{false, true}) {
            for (boolean melee : new boolean[]{false, true}) {
                createRunner(folder, starter, melee, lan, ScriptRunner.NO_INSPECT_PORT).start();
            }
        }

        createRunner(folder, starter, false, false, 9400).start();

        Assertions.assertEquals(List.of(List.of("--ums", packedMap, "--skip-briefing"),
                                        List.of("--melee", packedMap, "--computer", "random"),
                                        List.of("--ums", packedMap, "--skip-briefing", "--lan"),
                                        List.of("--melee", packedMap, "--computer", "random", "--lan"),
                                        List.of("--ums", packedMap, "--skip-briefing", "--inspect", "9400")), starter.runs);
    }

    @Test
    void repack_if_changed_should_pack_after_a_change_of_the_script_folder_only(@TempDir @NotNull Path folder) throws IOException {
        ScriptRunner runner = createRunner(folder, new RecordingStarter(0), false, false, ScriptRunner.NO_INSPECT_PORT);
        Path packedMap = folder.resolve(PACKED_FOLDER).resolve(MAP_NAME);
        Path scriptFolder = folder.resolve("script");
        Path main = scriptFolder.resolve("main.js");

        Files.setLastModifiedTime(main, FileTime.fromMillis(MODIFIED_TIME));
        runner.pack();

        Assertions.assertFalse(runner.repackIfChanged());

        Files.writeString(scriptFolder.resolve("jsconfig.json"), "{\"changed\": true}");

        Assertions.assertFalse(runner.repackIfChanged());

        Files.writeString(scriptFolder.resolve("._main.js"), "-");

        Assertions.assertFalse(runner.repackIfChanged());

        Files.writeString(main, "function onStart() {\n    game.print('second');\n}\n");
        Files.setLastModifiedTime(main, FileTime.fromMillis(MODIFIED_TIME + 1));

        Assertions.assertTrue(runner.repackIfChanged());

        ScriptPackage read = readPackedPackage(packedMap);

        Assertions.assertEquals("function onStart() {\n    game.print('second');\n}\n",
                                new String(read.getScripts().get("main.js"), StandardCharsets.UTF_8));
        Assertions.assertFalse(runner.repackIfChanged());

        Files.writeString(scriptFolder.resolve("lib.js"), "exports.size = 1;\n");

        Assertions.assertTrue(runner.repackIfChanged());
        Assertions.assertEquals(2, readPackedPackage(packedMap).getScripts().size());
    }

    @Test
    void run_command_should_pack_start_and_wait_for_the_game(@TempDir @NotNull Path folder) throws IOException {
        Path map = writeMap(folder);
        Path scriptFolder = folder.resolve("script");
        Path packedMap = folder.resolve(PACKED_FOLDER).resolve(MAP_NAME);
        RecordingStarter starter = new RecordingStarter(0);

        ScriptMapScenario.writeFolder(scriptFolder, SCRIPT_FOLDER);

        Assertions.assertEquals(0, runTool(folder, starter, map.toString(), ScriptTool.SCRIPT_OPTION, scriptFolder.toString(),
                                           ScriptRunTool.WATCH_OPTION));
        Assertions.assertTrue(Files.isRegularFile(packedMap));
        Assertions.assertEquals(0, runTool(folder, starter, map.toString(), ScriptTool.SCRIPT_OPTION, scriptFolder.toString(),
                                           ScriptRunTool.MELEE_OPTION));
        Assertions.assertEquals(List.of(List.of("--ums", packedMap.toAbsolutePath().toString(), "--skip-briefing"),
                                        List.of("--melee", packedMap.toAbsolutePath().toString(), "--computer", "random")), starter.runs);
        Assertions.assertEquals(1, runTool(folder, new RecordingStarter(1), map.toString(), ScriptTool.SCRIPT_OPTION, scriptFolder.toString()));
    }

    @Test
    void run_command_should_pass_the_port_of_the_devtools_console_to_the_game(@TempDir @NotNull Path folder) throws IOException {
        String map = writeMap(folder).toString();
        String packedMap = folder.resolve(PACKED_FOLDER).resolve(MAP_NAME).toAbsolutePath().toString();
        String scriptFolder = folder.resolve("script").toString();
        RecordingStarter starter = new RecordingStarter(0);

        ScriptMapScenario.writeFolder(folder.resolve("script"), SCRIPT_FOLDER);

        for (String option : List.of("--inspect", "--inspect=9400")) {
            Assertions.assertEquals(0, runTool(folder, starter, map, ScriptTool.SCRIPT_OPTION, scriptFolder, option));
        }

        for (String option : List.of("--inspect=0", "--inspect=65536", "--inspect=x", ScriptRunTool.LAN_OPTION)) {
            Assertions.assertEquals(1, runTool(folder, starter, map, ScriptTool.SCRIPT_OPTION, scriptFolder,
                                               option.equals(ScriptRunTool.LAN_OPTION) ? ScriptRunTool.INSPECT_OPTION : ScriptRunTool.WATCH_OPTION,
                                               option),
                                    option);
        }

        Assertions.assertEquals(List.of(List.of("--ums", packedMap, "--skip-briefing", "--inspect", "9339"),
                                        List.of("--ums", packedMap, "--skip-briefing", "--inspect", "9400")), starter.runs);
    }

    @Test
    void run_command_should_accept_an_enhanced_only_map(@TempDir @NotNull Path folder) throws IOException {
        Path map = Files.move(writeMap(folder), folder.resolve("Arena.sce"));
        Path scriptFolder = folder.resolve("script");
        Path packedMap = folder.resolve(PACKED_FOLDER).resolve("Arena.sce");
        RecordingStarter starter = new RecordingStarter(0);

        ScriptMapScenario.writeFolder(scriptFolder, SCRIPT_FOLDER);

        Assertions.assertEquals(0, runTool(folder, starter, map.toString(), ScriptTool.SCRIPT_OPTION, scriptFolder.toString()));
        Assertions.assertNotNull(readPackedPackage(packedMap));
        Assertions.assertEquals(List.of(List.of("--ums", packedMap.toAbsolutePath().toString(), "--skip-briefing")), starter.runs);
    }
}
