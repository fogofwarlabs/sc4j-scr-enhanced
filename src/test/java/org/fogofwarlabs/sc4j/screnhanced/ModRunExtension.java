package org.fogofwarlabs.sc4j.screnhanced;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrExtensionRunUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Opens the run of the mod's game and simulation extensions ({@link ScrExtensionRunUtils}) with the shared context of the tests
 * ({@link TestModContextUtils#getShared()}) before the first test class, as the run of the SC:R mod does, and closes it when the tests end. The
 * JUnit extension services of the test resources name it, so it extends every test.
 */
public final class ModRunExtension implements BeforeAllCallback {
    private static final @NotNull Namespace NAMESPACE = Namespace.create(ModRunExtension.class);

    /**
     * The open run of the extensions, which the root store of the tests closes when the tests end.
     */
    private static final class OpenRun implements ExtensionContext.Store.CloseableResource {
        /**
         * Creates an {@link OpenRun} instance: opens the run of the extensions.
         */
        private OpenRun() {
            ScrExtensionRunUtils.openRun(TestModContextUtils.getShared());
        }

        /**
         * Close underlying resources.
         * <p>
         * Closes the run of the extensions and deletes its storage folder.
         *
         * @throws IOException if the storage folder cannot be deleted
         */
        @Override
        public void close() throws IOException {
            ScrExtensionRunUtils.closeRun();

            LocalFolder.of(Path.of(TestModContextUtils.getShared().getFiles().getStorageFolder().getLocation())).deleteTree();
        }
    }


    /**
     * Creates a {@link ModRunExtension} instance.
     */
    public ModRunExtension() {
    }

    /**
     * Callback that is invoked once before all tests in the current container.
     * <p>
     * Opens the run of the extensions once for all tests.
     *
     * @param context the current extension context; never {@code null}
     */
    @Override
    public void beforeAll(@NotNull ExtensionContext context) {
        context.getRoot().getStore(NAMESPACE).getOrComputeIfAbsent(OpenRun.class, type -> new OpenRun(), OpenRun.class);
    }
}
