package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptErrorType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Signals that a {@code core} function refused a call: the script that called it receives an error of the exception's type, such as a
 * {@code TypeError}, with its message.
 */
public final class ScriptCoreException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link ScriptCoreException} instance of an {@code Error} with a formatted message.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptCoreException} instance
     */
    public static @NotNull ScriptCoreException newError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptCoreException(ScriptErrorType.ERROR, Exceptions.format(message, arguments));
    }

    /**
     * Creates a {@link ScriptCoreException} instance of a {@code TypeError} with a formatted message: a value of the wrong type, or a call in
     * the wrong code or while the game is read-only.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptCoreException} instance
     */
    public static @NotNull ScriptCoreException newTypeError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptCoreException(ScriptErrorType.TYPE_ERROR, Exceptions.format(message, arguments));
    }

    /**
     * Creates a {@link ScriptCoreException} instance of a {@code RangeError} with a formatted message: a value outside its range.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptCoreException} instance
     */
    public static @NotNull ScriptCoreException newRangeError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptCoreException(ScriptErrorType.RANGE_ERROR, Exceptions.format(message, arguments));
    }


    private final @NotNull ScriptErrorType errorType;

    /**
     * Creates a {@link ScriptCoreException} instance.
     *
     * @param errorType the type of the script error
     * @param message   the message of the script error
     */
    public ScriptCoreException(@NotNull ScriptErrorType errorType, @NotNull String message) {
        super(message);

        this.errorType = errorType;
    }

    /**
     * @return the type of the script error
     */
    public @NotNull ScriptErrorType getErrorType() {
        return this.errorType;
    }
}
