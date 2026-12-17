package org.fogofwarlabs.sc4j.screnhanced;

import org.fogofwarlabs.sc4j.base.work.ThreadCreationCheck;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Checks that the main sources of SC:R Enhanced create threads, timers, executors, parallel streams, default-executor futures and HTTP
 * clients only through the engine's work service ({@code org.fogofwarlabs.sc4j.base.work}).
 */
final class ThreadCreationTest {
    /**
     * The checked source folders: the Java folder of every source set.
     */
    private static final @NotNull List<@NotNull String> SOURCE_FOLDERS = List.of("*/java");
    /**
     * The sources outside the work service's rule: the tests.
     */
    private static final @NotNull List<@NotNull String> ALLOWED = List.of("test/");

    @Test
    void main_sources_create_threads_only_through_the_work_service() throws IOException {
        ThreadCreationCheck check = new ThreadCreationCheck(ScrEnhancedTestResources.getSources(), SOURCE_FOLDERS, ALLOWED);

        Assertions.assertEquals(List.of(), check.findThreadCreations(),
                                "threads created outside the engine's work service (org.fogofwarlabs.sc4j.base.work)");
    }
}
