package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachineSettings;
import org.fogofwarlabs.sc4j.engine.script.ScriptRuntime;
import org.fogofwarlabs.sc4j.screnhanced.script.inspector.ScriptGameInspector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds what the scripts of one run share: the run's work scope, the DevTools console of the run's games ({@link ScriptGameInspector}) and
 * the engine script runtime that creates the script machines ({@link #createMachine}). The engine runtime opens at the first machine, from the
 * wasmtime folder of the system property {@code org.fogofwarlabs.sc4j.wasmtime.librarypath}; the machines' threads and the console's server
 * run in the run's work scope.
 * <p>
 * The owner of the run closes the host with the run ({@link #close()}), which closes the engine runtime; machines that are still open keep
 * running until each closes.
 * <p>
 * The host names the version of the mod ({@link #getModVersion()}) and of the engine ({@link #getEngineVersion()}) that saved games of
 * scripts are tied to.
 */
public final class ScriptHost implements AutoCloseable {
    private final @NotNull WorkScope work;
    private final @NotNull ScriptGameInspector inspector;
    private final @NotNull String modVersion;

    private final @NotNull Object lock;
    private @Nullable ScriptRuntime engineRuntime;
    private boolean closed;

    /**
     * Creates a {@link ScriptHost} instance whose engine script runtime is not open and whose console has no inspector.
     *
     * @param work       the work scope of the run
     * @param modVersion the version of the mod's manifest
     */
    public ScriptHost(@NotNull WorkScope work, @NotNull String modVersion) {
        this.work       = work;
        this.inspector  = new ScriptGameInspector();
        this.modVersion = modVersion;

        this.lock          = new Object();
        this.engineRuntime = null;
        this.closed        = false;
    }

    /**
     * @return the work scope of the run
     */
    public @NotNull WorkScope getWork() {
        return this.work;
    }

    /**
     * @return the DevTools console of the run's games
     */
    public @NotNull ScriptGameInspector getInspector() {
        return this.inspector;
    }

    /**
     * @return the version of the mod's manifest
     */
    public @NotNull String getModVersion() {
        return this.modVersion;
    }

    /**
     * @return the version of the engine build ({@link Sc4jVersion#CURRENT})
     */
    public @NotNull String getEngineVersion() {
        return Sc4jVersion.CURRENT.toString();
    }


    /**
     * Creates a script machine of the engine script runtime, which opens at the first machine.
     *
     * @param settings the settings of the machine
     * @return the created {@link ScriptMachine} instance
     * @throws IllegalStateException if the host is closed or the engine script runtime cannot be opened
     */
    public @NotNull ScriptMachine createMachine(@NotNull ScriptMachineSettings settings) {
        synchronized (this.lock) {
            if (this.closed) {
                throw Exceptions.newIllegalStateException("The script host is closed.");
            }

            ScriptRuntime opened = this.engineRuntime;

            if (opened == null) {
                try {
                    opened = ScriptRuntime.open(this.work);
                } catch (IOException exception) {
                    throw Exceptions.newIllegalStateException(exception, "The script host cannot be opened: {0}", exception.getMessage());
                }

                this.engineRuntime = opened;
            }

            return opened.createMachine(settings);
        }
    }


    /**
     * Closes resources.
     * <p>
     * The host creates no machine afterwards and closes the engine script runtime ({@link ScriptRuntime#close()}); the open machines keep
     * running until each closes. A failure is logged.
     */
    @Override
    public void close() {
        synchronized (this.lock) {
            ScriptRuntime opened = this.engineRuntime;

            this.engineRuntime = null;
            this.closed        = true;

            if (opened != null) {
                IgnoreException.execute(
                        opened::close
                );
            }
        }
    }
}
