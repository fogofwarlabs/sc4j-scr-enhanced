package org.fogofwarlabs.sc4j.screnhanced;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.engine.mod.RuntimeStarter;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.net.access.NetworkAccess;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptRunner;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Creates mod contexts as a run of SC:R Enhanced has them: a storage folder of its own, typed arguments and nobody to ask for a permission, in
 * the shared work scope of the tests ({@link TestWorkUtils#getScope()}). One of them is shared by all tests, the context of the open run of the
 * extensions ({@link ModRunExtension}).
 */
public final class TestModContextUtils {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "%s", "name": {"en": "SC:R Enhanced"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.fogofwarlabs.sc4j.scr.ScrMod"}
                                                    """.formatted(ScriptRunner.MOD_ID, EngineVersion.CURRENT);
    private static final @NotNull String STORAGE_PREFIX = "scr-enhanced-storage";

    private static final @NotNull PermissionStore SHARED_PERMISSIONS = createPermissions(createStorage());
    private static final @NotNull ModContext SHARED = create(SHARED_PERMISSIONS, RuntimeStarter.unavailable(), List.of());

    private static @NotNull Path createStorage() {
        try {
            return Files.createTempDirectory(STORAGE_PREFIX);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static @NotNull PermissionStore createPermissions(@NotNull Path storageFolder) {
        return new PermissionStore(storageFolder, UserPrompt.unavailable(), Runnable::run);
    }

    /**
     * @return the context of the open run of the extensions
     */
    public static @NotNull ModContext getShared() {
        return SHARED;
    }

    /**
     * Allows the open run of the extensions to read a file outside its storage folder.
     *
     * @param file the file
     */
    public static void allowReading(@NotNull Path file) {
        SHARED_PERMISSIONS.grant(Permission.ofReadFile(file.toAbsolutePath().toString()));
    }

    /**
     * Creates the context of a run.
     *
     * @param storageFolder the storage folder of the mod
     * @param starter       starts the runs of the mod
     * @param arguments     the arguments the user typed
     * @return the created {@link ModContext} instance
     */
    public static @NotNull ModContext create(@NotNull Path storageFolder, @NotNull RuntimeStarter starter, @NotNull String @NotNull ... arguments) {
        return create(createPermissions(storageFolder), starter, List.of(arguments));
    }

    private static @NotNull ModContext create(@NotNull PermissionStore permissions, @NotNull RuntimeStarter starter,
                                              @NotNull List<@NotNull String> arguments) {
        UserPrompt prompt = UserPrompt.unavailable();

        return new ModContext(readManifest(), SettingValues.createEmpty(), new ModFiles(permissions, prompt, Runnable::run),
                              new NetworkAccess(permissions), permissions, prompt, Locale.ENGLISH,
                              ProgramArguments.of(arguments, Path.of(""), permissions, true), Logger.of(TestModContextUtils.class),
                              Translator.unavailable(), starter, TestWorkUtils.getScope());
    }

    private static @NotNull ModManifest readManifest() {
        try {
            return ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8));
        } catch (ManifestException exception) {
            throw Exceptions.newIllegalStateException(exception, "The manifest of the tests is invalid.");
        }
    }


    private TestModContextUtils() {
    }
}
