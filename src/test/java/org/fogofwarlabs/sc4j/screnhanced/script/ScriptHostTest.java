package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachineSettings;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that a {@link ScriptHost} creates machines until it closes, keeps its open machines running after it closes and stops its DevTools console.
 */
final class ScriptHostTest {
    private static final @NotNull String SCRIPT_NAME = "main.js";
    private static final @NotNull String RESULT_SCRIPT_NAME = "result.js";
    private static final @NotNull String RESULT_NAME = "result";
    private static final long MACHINE_SEED = 0L;

    private static @NotNull ScriptMachineSettings createSettings() {
        return new ScriptMachineSettings.Builder(MACHINE_SEED).build();
    }

    @Test
    void create_machine_should_fail_when_the_host_is_closed() {
        ScriptHost host = new ScriptHost(TestWorkUtils.getScope());

        host.close();

        Assertions.assertThrows(IllegalStateException.class, () -> host.createMachine(createSettings()));
    }

    @Test
    void close_should_keep_the_open_machines_running_until_each_closes() throws ScriptException {
        ScriptHost host = new ScriptHost(TestWorkUtils.getScope());
        ScriptMachine first = host.createMachine(createSettings());
        ScriptMachine second = host.createMachine(createSettings());

        host.close();

        Assertions.assertThrows(IllegalStateException.class, () -> host.createMachine(createSettings()));

        first.run(SCRIPT_NAME, "var result = 1 + 1;");

        Assertions.assertEquals("2", String.valueOf(first.evaluate(RESULT_SCRIPT_NAME, RESULT_NAME)));

        host.closeMachine(first);

        second.run(SCRIPT_NAME, "var result = 'open';");

        Assertions.assertEquals("open", String.valueOf(second.evaluate(RESULT_SCRIPT_NAME, RESULT_NAME)));

        host.closeMachine(second);
        host.closeMachine(second);
    }

    @Test
    void close_should_stop_the_devtools_console() throws IOException {
        ScriptHost host = new ScriptHost(TestWorkUtils.getScope());
        ScriptInspector inspector = host.getInspector().getInspector();

        inspector.start(0);
        host.close();

        Assertions.assertFalse(inspector.isRunning());
    }
}
