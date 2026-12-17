package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Gives the tests one shared script host in the shared work scope of the tests ({@link TestWorkUtils#getScope()}). The host stays open for the
 * whole test run.
 */
public final class TestScriptHostUtils {
    private static final @NotNull ScriptHost HOST = new ScriptHost(TestWorkUtils.getScope());

    /**
     * @return the shared script host
     */
    public static @NotNull ScriptHost getHost() {
        return HOST;
    }


    /**
     * Creates a {@link TestScriptHostUtils} instance.
     */
    private TestScriptHostUtils() {
    }
}
