package org.fogofwarlabs.sc4j.screnhanced;

import org.fogofwarlabs.sc4j.base.log.RollingLogFile;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.install.test.FakeInstallationRecords;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeExitCode;
import org.fogofwarlabs.sc4j.scr.ScrMod;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptManifest;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptMapScenario;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptStorageUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptTrailer;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptCheckTool;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptPackTool;
import org.fogofwarlabs.sc4j.screnhanced.script.tool.ScriptTool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks that the SC:R mod and SC:R Enhanced in one install keep their own ids, names and settings files, share one StarCraft: Remastered
 * installation, and start in the runtime with their own settings file, storage folder and log folder; and that the script tools of SC:R
 * Enhanced run without an installation.
 */
final class ScrEnhancedInstallTest {
    private static final @NotNull String SCR_JAR = "scr.jar";
    private static final @NotNull String ENHANCED_JAR = "scr-enhanced.jar";
    private static final @NotNull String SCR_ID = "scr";
    private static final @NotNull String ENHANCED_ID = "scr-enhanced";
    private static final @NotNull String SHARED_GAME_FOLDER = "starcraft-remastered";
    /**
     * A task that the mods do not have.
     */
    private static final @NotNull String MISSING_TASK = "check";
    private static final @NotNull String UNINSTALL_ENTRY = "StarCraft";
    private static final @NotNull String LOCALE_KEY = "locale";
    private static final @NotNull String ENGLISH_LOCALE = "enUS";
    private static final @NotNull String KOREAN_LOCALE = "koKR";
    private static final @NotNull String NAME_LANGUAGE = "en";
    private static final @NotNull List<@NotNull String> INSTALLATION_FILES = List.of(".build.info", "x86_64/StarCraft.exe");
    private static final byte @NotNull [] MAP_VERSION_PAYLOAD = {(byte) 0xCD, 0x00};
    private static final @NotNull Map<@NotNull String, @NotNull String> SCRIPT_FOLDER = Map.of(
            ScriptManifest.FILE_NAME, "{\"name\": \"Tools\", \"main\": \"main.js\", \"api\": \"1\"}",
            "main.js", "function onStart() {\n    game.print('Welcome');\n}\n"
    );

    private static @NotNull Path createInstallation(@NotNull Path folder) throws IOException {
        for (String file : INSTALLATION_FILES) {
            Path path = folder.resolve(file);

            Files.createDirectories(path.getParent());
            Files.createFile(path);
        }

        return folder.toAbsolutePath().normalize();
    }

    private static @NotNull ModManifest readManifest(@NotNull Path jar) throws ManifestException {
        ModManifest manifest = ModManifestReader.read(jar).getManifest();
        ValidationResult engine = manifest.checkEngine(EngineVersion.CURRENT);

        Assertions.assertTrue(engine.isValid(), engine::describe);

        SettingDefinition<?> folder = manifest.getSettings().findDefinition(ScrMod.GAME_FOLDER_SETTING);

        Assertions.assertNotNull(folder, () -> manifest.getId() + " has no setting " + ScrMod.GAME_FOLDER_SETTING);
        Assertions.assertEquals(SHARED_GAME_FOLDER, folder.findSharedName(), manifest::getId);

        return manifest;
    }

    private static @NotNull SettingValueStore createStore(@NotNull InstallLayout install, @NotNull ModManifest manifest) {
        return new SettingValueStore(manifest.getSettings(), new SettingValuesFile(install.getModLayout(manifest.getId()).getSettingsFile()),
                                     new SettingValuesFile(install.getSharedSettingsFile()));
    }

    private static @NotNull Map<@NotNull String, @NotNull Object> readSharedValues(@NotNull InstallLayout install) throws IOException,
                                                                                                                          SettingValuesException {
        return new SettingValuesFile(install.getSharedSettingsFile()).read();
    }

    private static void assertMissingInstallation(@NotNull ModManifest manifest, @NotNull Map<@NotNull String, @NotNull Object> values) {
        List<ValidationProblem> problems = manifest.getSettings().validate(values).getProblems();

        Assertions.assertEquals(1, problems.size(), () -> manifest.getId() + ": " + problems);
        Assertions.assertEquals(ProblemCode.VALUE_REQUIRED, problems.getFirst().getCode());
        Assertions.assertEquals(ScrMod.GAME_FOLDER_SETTING, problems.getFirst().getSubject());
    }

    private static void assertReady(@NotNull ModManifest manifest, @NotNull Map<@NotNull String, @NotNull Object> values, @NotNull Path folder) {
        ValidationResult result = manifest.getSettings().validate(values);

        Assertions.assertTrue(result.isValid(), result::describe);
        Assertions.assertEquals(folder.toString(), values.get(ScrMod.GAME_FOLDER_SETTING), manifest::getId);
    }

    // The test installation's empty build info makes the mod refuse the run in initialize, after settings, storage and log are set up.
    private static void assertRuntimeUses(@NotNull InstallLayout install, @NotNull String modId, @NotNull Path jar, @NotNull Path folder) throws IOException {
        String[] arguments = {"--install", install.getRoot().toString(), "--mod", jar.toString(), "--allow", "read-folder=" + folder,
                              "--task", MISSING_TASK};
        RuntimeExitCode exitCode = RuntimeTestUtils.run(arguments);
        ModLayout files = install.getModLayout(modId);
        String log = Files.readString(files.getLogDirectory().resolve(RollingLogFile.FILE_NAME), StandardCharsets.UTF_8);

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, exitCode, log);
        Assertions.assertTrue(log.contains("SETTINGS: " + files.getSettingsFile() + ", shared " + install.getSharedSettingsFile()), log);
        Assertions.assertTrue(log.contains("STORAGE: " + files.getStorageDirectory()), log);
        Assertions.assertTrue(log.contains("The StarCraft: Remastered installation " + folder + " has no readable"), log);
        Assertions.assertTrue(Files.isDirectory(files.getStorageDirectory()));
    }

    /**
     * Runs a tool of SC:R Enhanced in the runtime without a permission; the tool must succeed.
     */
    private static void runTool(@NotNull InstallLayout install, @NotNull Path jar, @NotNull String toolId,
                                @NotNull String @NotNull ... toolArguments) throws IOException {
        List<String> arguments = new ArrayList<>(List.of("--install", install.getRoot().toString(), "--mod", jar.toString(), "--tool", toolId, "--"));

        arguments.addAll(List.of(toolArguments));

        RuntimeExitCode exitCode = RuntimeTestUtils.run(arguments.toArray(String[]::new));
        String log = Files.readString(install.getModLayout(ENHANCED_ID).getLogDirectory().resolve(RollingLogFile.FILE_NAME), StandardCharsets.UTF_8);

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, exitCode, log);
        Assertions.assertTrue(log.contains("TOOL END: " + toolId + " status 0"), log);
    }


    @Test
    void both_mods_use_one_game_folder_and_separate_settings(@TempDir @NotNull Path directory) throws IOException,
                                                                                                      ManifestException,
                                                                                                      SettingValuesException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Path recorded = createInstallation(directory.resolve("recorded"));
        Path moved = createInstallation(directory.resolve("moved"));
        InstallationRecords records = new FakeInstallationRecords(Map.of(UNINSTALL_ENTRY, List.of(recorded)), List.of());
        Path scrJar = install.getModsDirectory().resolve(SCR_JAR);
        Path enhancedJar = install.getModsDirectory().resolve(ENHANCED_JAR);

        Files.createDirectories(install.getModsDirectory());
        Files.copy(ScrEnhancedTestResources.getScrModJar(), scrJar);
        Files.copy(ScrEnhancedTestResources.getModJar(), enhancedJar);

        ModManifest scrManifest = readManifest(scrJar);
        ModManifest enhancedManifest = readManifest(enhancedJar);

        Assertions.assertEquals(SCR_ID, scrManifest.getId());
        Assertions.assertEquals(ENHANCED_ID, enhancedManifest.getId());
        Assertions.assertNotEquals(scrManifest.getName().get(NAME_LANGUAGE), enhancedManifest.getName().get(NAME_LANGUAGE));

        SettingValueStore scrStore = createStore(install, scrManifest);
        SettingValueStore enhancedStore = createStore(install, enhancedManifest);

        // Nothing recorded and nothing saved: both mods miss the game folder.
        assertMissingInstallation(scrManifest, scrStore.resolve(InstallationRecords.NONE));
        assertMissingInstallation(enhancedManifest, enhancedStore.resolve(InstallationRecords.NONE));
        Assertions.assertFalse(Files.exists(install.getSharedSettingsFile()));

        // The first resolve with the game recorded finds and saves its folder once, for both mods.
        assertReady(scrManifest, scrStore.resolve(records), recorded);
        assertReady(enhancedManifest, enhancedStore.resolve(InstallationRecords.NONE), recorded);
        Assertions.assertEquals(Map.of(SHARED_GAME_FOLDER, recorded.toString()), readSharedValues(install));

        // A folder saved by one mod is the folder of both; each mod keeps its own language.
        scrStore.write(Map.of(ScrMod.GAME_FOLDER_SETTING, moved.toString(), LOCALE_KEY, ENGLISH_LOCALE));

        Map<String, Object> enhancedValues = new HashMap<>(enhancedStore.read());

        Assertions.assertEquals(moved.toString(), enhancedValues.get(ScrMod.GAME_FOLDER_SETTING));

        enhancedValues.put(LOCALE_KEY, KOREAN_LOCALE);
        enhancedStore.write(enhancedValues);

        Assertions.assertEquals(Map.of(SHARED_GAME_FOLDER, moved.toString()), readSharedValues(install));
        Assertions.assertEquals(Map.of(LOCALE_KEY, ENGLISH_LOCALE), new SettingValuesFile(install.getModLayout(SCR_ID).getSettingsFile()).read());
        Assertions.assertEquals(Map.of(LOCALE_KEY, KOREAN_LOCALE), new SettingValuesFile(install.getModLayout(ENHANCED_ID).getSettingsFile()).read());

        // A saved folder wins over the records.
        assertReady(scrManifest, scrStore.resolve(records), moved);
        assertReady(enhancedManifest, enhancedStore.resolve(records), moved);
        Assertions.assertEquals(Map.of(SHARED_GAME_FOLDER, moved.toString()), readSharedValues(install));

        // Each mod starts with its own settings file, storage folder and log folder and gets the shared folder.
        assertRuntimeUses(install, SCR_ID, scrJar, moved);
        assertRuntimeUses(install, ENHANCED_ID, enhancedJar, moved);
    }

    @Test
    void the_script_tools_run_without_an_installation_and_permissions(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Path enhancedJar = install.getModsDirectory().resolve(ENHANCED_JAR);
        Path scriptFolder = directory.resolve("script");
        Path map = directory.resolve("map.scx");
        Path packedMap = directory.resolve("packed.scx");

        Files.createDirectories(install.getModsDirectory());
        Files.copy(ScrEnhancedTestResources.getModJar(), enhancedJar);
        Files.write(map, ScriptMapScenario.createMap(ScriptMapScenario.createSection(ChkFile.VERSION_SECTION, MAP_VERSION_PAYLOAD)));
        ScriptMapScenario.writeFolder(scriptFolder, SCRIPT_FOLDER);

        runTool(install, enhancedJar, ScriptCheckTool.ID, scriptFolder.toString());
        runTool(install, enhancedJar, ScriptPackTool.ID, map.toString(), ScriptTool.SCRIPT_OPTION, scriptFolder.toString(),
                ScriptTool.OUTPUT_OPTION, packedMap.toString());

        ScriptTrailer trailer = ScriptStorageUtils.readTrailer(Files.readAllBytes(packedMap), packedMap.toString());

        Assertions.assertNotNull(trailer);
        Assertions.assertEquals(SCRIPT_FOLDER.get("main.js"), new String(trailer.getScripts().getScripts().get("main.js"), StandardCharsets.UTF_8));
    }
}
