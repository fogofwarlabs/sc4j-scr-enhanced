package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptPackTool;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptTool;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptUnpackTool;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.TestScriptToolUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests the compatibility mark of {@link ScriptPackTool}: the mark of the option, the manifest or the scan, and the extension of the written
 * map, {@value ScriptCompatibility#ENHANCED_MAP_EXTENSION} for a map that needs SC:R Enhanced; and that {@link ScriptUnpackTool} accepts such a
 * map.
 */
final class ScriptCompatibilityTest {
    private static final byte @NotNull [] EXPANSION_VERSION_PAYLOAD = {(byte) 0xCD, 0x00};
    private static final @NotNull String GAMEPLAY_SCRIPT = "function onStart() {\n    game.players.get(0).setMinerals(50);\n}\n";
    private static final @NotNull String DISPLAY_SCRIPT = "function onStart() {\n    game.print('Welcome');\n}\n";

    private static @NotNull String createManifest(@NotNull String compatibility) {
        String field = compatibility.isEmpty() ? "" : ", \"compatibility\": \"" + compatibility + "\"";

        return "{\"name\": \"Mark\", \"main\": \"main.js\", \"api\": \"1\"" + field + "}";
    }

    private static @NotNull Path writeFolder(@NotNull Path folder, @NotNull String compatibility, @NotNull String script) throws IOException {
        Path scriptFolder = folder.resolve("script");

        ScriptMapScenario.writeFolder(scriptFolder, Map.of(ScriptManifest.FILE_NAME, createManifest(compatibility), "main.js", script));

        return scriptFolder;
    }

    private static @NotNull Path writeMap(@NotNull Path folder, @NotNull String fileName) throws IOException {
        Path map = folder.resolve(fileName);

        Files.write(map, ScriptMapScenario.createMap(ScriptMapScenario.createSection(ChkFile.VERSION_SECTION, EXPANSION_VERSION_PAYLOAD)));

        return map;
    }

    /**
     * Packs a map and returns the printed lines; the command must succeed.
     */
    private static @NotNull String pack(@NotNull Path map, @NotNull Path scriptFolder, @NotNull Path output, @NotNull String @NotNull ... options) {
        ByteArrayOutputStream lines = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int exit = runPack(lines, errors, map, scriptFolder, output, options);

        Assertions.assertEquals(0, exit, errors.toString(StandardCharsets.UTF_8));
        Assertions.assertTrue(Files.isRegularFile(output));

        return lines.toString(StandardCharsets.UTF_8);
    }

    /**
     * Packs a map and returns the failure messages; the command must fail and write no map.
     */
    private static @NotNull String packRefused(@NotNull Path map, @NotNull Path scriptFolder, @NotNull Path output,
                                               @NotNull String @NotNull ... options) {
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        Assertions.assertEquals(1, runPack(new ByteArrayOutputStream(), errors, map, scriptFolder, output, options));
        Assertions.assertFalse(Files.exists(output));

        return errors.toString(StandardCharsets.UTF_8);
    }

    private static int runPack(@NotNull OutputStream lines, @NotNull OutputStream errors, @NotNull Path map, @NotNull Path scriptFolder,
                               @NotNull Path output, @NotNull String @NotNull [] options) {
        List<String> arguments = new ArrayList<>(List.of(map.toString(), ScriptTool.SCRIPT_OPTION, scriptFolder.toString(),
                                                         ScriptTool.OUTPUT_OPTION, output.toString()));

        arguments.addAll(List.of(options));

        return TestScriptToolUtils.run(new ScriptPackTool(), lines, errors, arguments.toArray(String[]::new));
    }


    @Test
    void pack_writes_a_map_whose_scripts_change_the_game_as_an_enhanced_only_map(@TempDir @NotNull Path folder) throws IOException {
        Path map = writeMap(folder, "map.scx");
        Path scriptFolder = writeFolder(folder, "", GAMEPLAY_SCRIPT);
        String lines = pack(map, scriptFolder, folder.resolve("Out.sce"));

        Assertions.assertTrue(lines.contains(folder.resolve("Out.sce").toString()), lines);
        Assertions.assertTrue(lines.contains("The map is enhanced-only"), lines);
        Assertions.assertTrue(lines.contains("main.js:2: Player.setMinerals"), lines);
    }

    @Test
    void pack_keeps_a_map_whose_scripts_do_not_change_the_game_compatible(@TempDir @NotNull Path folder) throws IOException {
        Path map = writeMap(folder, "map.scx");
        Path scriptFolder = writeFolder(folder, "", DISPLAY_SCRIPT);
        String lines = pack(map, scriptFolder, folder.resolve("Out.scm"));

        Assertions.assertTrue(lines.contains("The map is compatible"), lines);
    }

    @Test
    void the_option_wins_over_the_manifest_and_the_manifest_over_the_scan(@TempDir @NotNull Path folder) throws IOException {
        Path map = writeMap(folder, "map.scx");
        Path compatibleFolder = writeFolder(folder.resolve("compatible"), ScriptCompatibility.COMPATIBLE.getName(), GAMEPLAY_SCRIPT);
        Path enhancedFolder = writeFolder(folder.resolve("enhanced"), ScriptCompatibility.ENHANCED_ONLY.getName(), DISPLAY_SCRIPT);
        String manifestLines = pack(map, compatibleFolder, folder.resolve("First.scx"));

        Assertions.assertTrue(manifestLines.contains("The map is compatible, as the manifest says."), manifestLines);
        Assertions.assertTrue(manifestLines.contains("Warning: the scripts may change the game (main.js:2: Player.setMinerals)"), manifestLines);

        pack(map, enhancedFolder, folder.resolve("Second.sce"));
        pack(map, enhancedFolder, folder.resolve("Third.scx"), ScriptPackTool.COMPATIBILITY_OPTION, ScriptCompatibility.AUTO.getName());
        pack(map, compatibleFolder, folder.resolve("Fourth.sce"), ScriptPackTool.COMPATIBILITY_OPTION, ScriptCompatibility.ENHANCED_ONLY.getName());
    }

    @Test
    void pack_refuses_an_output_name_that_does_not_fit_the_mark(@TempDir @NotNull Path folder) throws IOException {
        Path map = writeMap(folder, "map.sce");
        Path gameplayFolder = writeFolder(folder.resolve("gameplay"), "", GAMEPLAY_SCRIPT);
        Path displayFolder = writeFolder(folder.resolve("display"), "", DISPLAY_SCRIPT);

        for (String name : List.of("plain", "Out.scx", "Out.scm")) {
            String errors = packRefused(map, gameplayFolder, folder.resolve(name));

            Assertions.assertTrue(errors.startsWith("The map is enhanced-only; the name of the -o file has to end with .sce."), errors);
        }

        for (String name : List.of("plain", "Out.sce")) {
            String errors = packRefused(map, displayFolder, folder.resolve(name));

            Assertions.assertTrue(errors.startsWith("The map is compatible; the name of the -o file has to end with .scm or .scx."), errors);
        }

        pack(map, gameplayFolder, folder.resolve("Upper.SCE"));
        pack(map, displayFolder, folder.resolve("Upper.SCX"));
    }

    @Test
    void pack_should_fail_when_the_mark_is_unknown(@TempDir @NotNull Path folder) throws IOException {
        Path map = writeMap(folder, "map.scx");
        Path badManifestFolder = writeFolder(folder.resolve("bad"), "maybe", DISPLAY_SCRIPT);
        Path scriptFolder = writeFolder(folder, "", DISPLAY_SCRIPT);

        packRefused(map, badManifestFolder, folder.resolve("Out.scx"));
        packRefused(map, scriptFolder, folder.resolve("Out.scx"), ScriptPackTool.COMPATIBILITY_OPTION, "maybe");
    }

    @Test
    void unpack_accepts_an_enhanced_only_map(@TempDir @NotNull Path folder) throws IOException {
        Path map = writeMap(folder, "map.sce");
        Path scriptFolder = writeFolder(folder, "", GAMEPLAY_SCRIPT);
        Path unpackedFolder = folder.resolve("unpacked");

        pack(map, scriptFolder, folder.resolve("Packed.sce"));

        Assertions.assertEquals(0, TestScriptToolUtils.run(new ScriptUnpackTool(), OutputStream.nullOutputStream(), OutputStream.nullOutputStream(),
                                                           folder.resolve("Packed.sce").toString(),
                                                           ScriptTool.OUTPUT_OPTION, unpackedFolder.toString()));
        Assertions.assertEquals(ScriptMapScenario.readFolder(scriptFolder), ScriptMapScenario.readFolder(unpackedFolder));
    }
}
