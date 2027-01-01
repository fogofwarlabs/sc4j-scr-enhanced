package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.jetbrains.annotations.NotNull;

/**
 * Describes an option of a script tool ({@link ScriptTool}): its name, where its value is and whether the tool needs it.
 */
final class ScriptToolOption {
    private static final char VALUE_SEPARATOR = '=';

    /**
     * Where the value of an option is.
     */
    private enum ValueKind {
        /**
         * The option has no value.
         */
        NONE,
        /**
         * The value is the next argument.
         */
        NEXT_ARGUMENT,
        /**
         * The value, which may be left out, follows the name behind {@value ScriptToolOption#VALUE_SEPARATOR}.
         */
        ATTACHED
    }

    /**
     * Creates a {@link ScriptToolOption} instance without a value.
     *
     * @param name the name, such as {@code --protect}
     * @return the created {@link ScriptToolOption} instance
     */
    static @NotNull ScriptToolOption ofFlag(@NotNull String name) {
        return new ScriptToolOption(name, ValueKind.NONE, false);
    }

    /**
     * Creates a {@link ScriptToolOption} instance whose value is the next argument.
     *
     * @param name the name, such as {@code --at}
     * @return the created {@link ScriptToolOption} instance
     */
    static @NotNull ScriptToolOption ofValue(@NotNull String name) {
        return new ScriptToolOption(name, ValueKind.NEXT_ARGUMENT, false);
    }

    /**
     * Creates a {@link ScriptToolOption} instance that the tool needs and whose value is the next argument.
     *
     * @param name the name, such as {@code --script}
     * @return the created {@link ScriptToolOption} instance
     */
    static @NotNull ScriptToolOption ofRequiredValue(@NotNull String name) {
        return new ScriptToolOption(name, ValueKind.NEXT_ARGUMENT, true);
    }

    /**
     * Creates a {@link ScriptToolOption} instance that stands alone or has its value attached, such as {@code --inspect=9400}.
     *
     * @param name the name, such as {@code --inspect}
     * @return the created {@link ScriptToolOption} instance
     */
    static @NotNull ScriptToolOption ofAttachedValue(@NotNull String name) {
        return new ScriptToolOption(name, ValueKind.ATTACHED, false);
    }


    private final @NotNull String name;
    private final @NotNull ValueKind valueKind;
    private final boolean required;

    private ScriptToolOption(@NotNull String name, @NotNull ValueKind valueKind, boolean required) {
        this.name      = name;
        this.valueKind = valueKind;
        this.required  = required;
    }

    /**
     * @return the name, such as {@code --script}
     */
    @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the value is the next argument, {@code false} otherwise
     */
    boolean isValueNextArgument() {
        return this.valueKind == ValueKind.NEXT_ARGUMENT;
    }

    /**
     * @return {@code true} if the tool needs the option, {@code false} otherwise
     */
    boolean isRequired() {
        return this.required;
    }


    /**
     * Checks whether an argument names the option.
     *
     * @param argument the argument
     * @return {@code true} if the argument is the name of the option, alone or with an attached value the option takes, {@code false} otherwise
     */
    boolean matches(@NotNull String argument) {
        return argument.equals(this.name) || this.valueKind == ValueKind.ATTACHED && argument.startsWith(this.name + VALUE_SEPARATOR);
    }

    /**
     * Reads the attached value of an argument that names the option.
     *
     * @param argument the argument ({@link #matches})
     * @return the text behind {@value #VALUE_SEPARATOR}, empty for the name alone
     */
    @NotNull String readAttachedValue(@NotNull String argument) {
        return argument.substring(Math.min(this.name.length() + 1, argument.length()));
    }
}
