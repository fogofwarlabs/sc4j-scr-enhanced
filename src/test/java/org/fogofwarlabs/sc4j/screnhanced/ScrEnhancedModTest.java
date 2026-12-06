package org.fogofwarlabs.sc4j.screnhanced;

import org.fogofwarlabs.sc4j.base.log.RollingLogFile;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeExitCode;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptManifest;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptToolExtension;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Tests SC:R Enhanced with the SC:R installation: the runtime loads its jar headless through the whole mod sequence (manifest, settings, the
 * installation check, registration) to the mod identity it logs, which is the patch's own and not the SC:R mod's; both mods use the one
 * saved StarCraft: Remastered folder of the install; and the runtime runs the patch's script tool.
 */
@RequiresInstallation
final class ScrEnhancedModTest {
    private static final @NotNull String ENHANCED_ID = "scr-enhanced";
    private static final @NotNull String SCR_ID = "scr";
    private static final @NotNull String SHARED_GAME_FOLDER = "starcraft-remastered";
    /**
     * A headless task that the mods do not have.
     */
    private static final @NotNull String MISSING_TASK = "check";

    /**
     * Runs the runtime headless with a mod jar of the install, with a task the mod does not have, so the run ends after the mod identity with
     * the runtime's refusal of the task.
     *
     * @return the runtime's log of the run
     */
    private static @NotNull String load(@NotNull InstallLayout install, @NotNull String modId, @NotNull Path jar) throws IOException,
                                                                                                                         ManifestException {
        Path installed = install.getModsDirectory().resolve(modId + ".jar");

        Assertions.assertEquals(modId, ModManifestReader.read(jar).getManifest().getId());

        Files.copy(jar, installed);

        String[] arguments = {"--install", install.getRoot().toString(), "--mod", installed.toString(), "--task", MISSING_TASK};
        RuntimeExitCode exitCode = RuntimeTestUtils.run(arguments);
        String log = Files.readString(install.getModFiles(modId).getLogDirectory().resolve(RollingLogFile.FILE_NAME), StandardCharsets.UTF_8);

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, exitCode, log);
        Assertions.assertTrue(log.contains("has no task " + MISSING_TASK), log);

        return log;
    }

    private static @NotNull InstallLayout createInstall(@NotNull Path root) throws IOException {
        InstallLayout install = InstallLayout.of(root);

        Files.createDirectories(install.getModsDirectory());
        new SettingValuesFile(install.getSharedSettingsFile()).write(Map.of(SHARED_GAME_FOLDER, ExternalInput.INSTALLATION.getPath().toString()));

        return install;
    }


    @Test
    void the_runtime_loads_the_patch_headless_with_its_own_identity(@TempDir @NotNull Path directory) throws IOException, ManifestException {
        InstallLayout install = createInstall(directory);
        String enhancedLog = load(install, ENHANCED_ID, ScrEnhancedTestResources.getModJar());
        String scrLog = load(install, SCR_ID, ScrEnhancedTestResources.getScrModJar());
        ModIdentity enhanced = ScrEnhancedJarTest.createIdentity(ScrEnhancedTestResources.getModJar());
        ModIdentity scr = ScrEnhancedJarTest.createIdentity(ScrEnhancedTestResources.getScrModJar());

        String gameLine = "SC:R INSTALLATION: " + ExternalInput.INSTALLATION.getPath() + " (build";

        Assertions.assertTrue(enhancedLog.contains(gameLine), enhancedLog);
        Assertions.assertTrue(scrLog.contains(gameLine), scrLog);
        Assertions.assertTrue(enhancedLog.contains("IDENTITY: " + enhanced.describe()), enhancedLog);
        Assertions.assertTrue(scrLog.contains("IDENTITY: " + scr.describe()), scrLog);
        Assertions.assertNotEquals(scr.describe(), enhanced.describe());
        Assertions.assertTrue(Files.isDirectory(install.getModFiles(ENHANCED_ID).getStorageDirectory()));
    }

    @Test
    void the_runtime_runs_the_script_tool_of_the_patch(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory.resolve("install"));
        Path installed = install.getModsDirectory().resolve(ENHANCED_ID + ".jar");
        Path scriptFolder = directory.resolve("script");

        Files.copy(ScrEnhancedTestResources.getModJar(), installed);

        String[] arguments = {"--install", install.getRoot().toString(), "--mod", installed.toString(), "--tool", ScriptToolExtension.TOOL_ID,
                              "--", "init", scriptFolder.toString()};
        RuntimeExitCode exitCode = RuntimeTestUtils.run(arguments);
        String log = Files.readString(install.getModFiles(ENHANCED_ID).getLogDirectory().resolve(RollingLogFile.FILE_NAME), StandardCharsets.UTF_8);

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, exitCode, log);
        Assertions.assertTrue(log.contains("TOOL END: " + ScriptToolExtension.TOOL_ID + " status 0"), log);
        Assertions.assertTrue(Files.isRegularFile(scriptFolder.resolve(ScriptManifest.FILE_NAME)), scriptFolder.toString());
    }
}
