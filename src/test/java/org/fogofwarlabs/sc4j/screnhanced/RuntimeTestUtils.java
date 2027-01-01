package org.fogofwarlabs.sc4j.screnhanced;

import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeExitCode;
import org.fogofwarlabs.sc4j.runtime.session.RuntimeSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URL;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Runs the runtime in a test with the class path of an install: the parent class loader of the mod gives the classes and resources of the test
 * class path except those of the SC:R mod and SC:R Enhanced, so a mod jar finds only its own SC:R classes and extensions, as in an install.
 */
public final class RuntimeTestUtils {
    /**
     * The package prefixes of the SC:R mod and of SC:R Enhanced, whose classes and resources the parent class loader of a mod does not give.
     */
    private static final @NotNull List<@NotNull String> MOD_PACKAGES = List.of("org.fogofwarlabs.sc4j.scr.", "org.fogofwarlabs.sc4j.screnhanced.");
    private static final @NotNull String SERVICE_FOLDER = "META-INF/services/";
    private static final char PACKAGE_SEPARATOR = '.';
    private static final char RESOURCE_SEPARATOR = '/';
    private static final @NotNull ClassLoader RUNTIME_CLASS_LOADER = new RuntimeClassPath(RuntimeTestUtils.class.getClassLoader());

    /**
     * Gives the classes and resources of its parent except those of the SC:R mod and SC:R Enhanced: their classes, the resources in their
     * packages and the service files of their extension types.
     */
    private static final class RuntimeClassPath extends ClassLoader {
        private static boolean isModClass(@NotNull String className) {
            for (String prefix : MOD_PACKAGES) {
                if (className.startsWith(prefix)) {
                    return true;
                }
            }

            return false;
        }

        private static boolean isModResource(@NotNull String resourceName) {
            String name = resourceName.startsWith(SERVICE_FOLDER) ? resourceName.substring(SERVICE_FOLDER.length()) : resourceName;

            return isModClass(name.replace(RESOURCE_SEPARATOR, PACKAGE_SEPARATOR));
        }


        private RuntimeClassPath(@NotNull ClassLoader parent) {
            super("runtime", parent);
        }

        @Override
        protected @NotNull Class<?> loadClass(@NotNull String name, boolean resolve) throws ClassNotFoundException {
            if (isModClass(name)) {
                throw new ClassNotFoundException(name);
            }

            return super.loadClass(name, resolve);
        }

        @Override
        public @Nullable URL getResource(@NotNull String name) {
            return isModResource(name) ? null : super.getResource(name);
        }

        @Override
        public @NotNull Enumeration<URL> getResources(@NotNull String name) throws IOException {
            return isModResource(name) ? Collections.emptyEnumeration() : super.getResources(name);
        }
    }

    /**
     * @return the parent class loader of a mod in the class path of an install
     */
    public static @NotNull ClassLoader getRuntimeClassLoader() {
        return RUNTIME_CLASS_LOADER;
    }

    /**
     * Parses the command line and runs the session it describes, with the class path of an install as the parent class loader of the mod.
     *
     * @param arguments the process arguments, with a mod jar
     * @return the exit code of the run
     * @throws IllegalArgumentException if the command line is invalid
     */
    public static @NotNull RuntimeExitCode run(@NotNull String @NotNull [] arguments) {
        return new RuntimeSession(RuntimeArguments.parse(arguments), RUNTIME_CLASS_LOADER).run();
    }


    private RuntimeTestUtils() {
    }
}
