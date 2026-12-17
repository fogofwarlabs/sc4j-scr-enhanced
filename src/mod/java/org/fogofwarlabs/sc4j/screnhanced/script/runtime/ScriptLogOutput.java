package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Receives the messages of a script runtime: the messages of the scripts' {@code log} and the runtime's own warnings and errors.
 */
@FunctionalInterface
public interface ScriptLogOutput {
    /**
     * Writes one message.
     *
     * @param level      the message level
     * @param moduleName the name of the module that the message belongs to
     * @param message    the message
     */
    void write(@NotNull LogLevel level, @NotNull String moduleName, @NotNull String message);

    /**
     * Writes the message of a script error that a call did not catch; by default as an {@link LogLevel#ERROR} message.
     *
     * @param moduleName the name of the module that the message belongs to
     * @param message    the message, with the script location of the error
     */
    default void writeScriptError(@NotNull String moduleName, @NotNull String message) {
        this.write(LogLevel.ERROR, moduleName, message);
    }

    /**
     * Writes the message of a script error that a call did not catch, with the error itself; by default as
     * {@link #writeScriptError(String, String)}.
     *
     * @param moduleName the name of the module that the message belongs to
     * @param message    the message, with the script location of the error
     * @param errorText  the error as text: its name and message
     * @param stack      the script stack of the error, or {@code null} if it has none
     */
    default void writeScriptError(@NotNull String moduleName, @NotNull String message, @NotNull String errorText, @Nullable String stack) {
        this.writeScriptError(moduleName, message);
    }
}
