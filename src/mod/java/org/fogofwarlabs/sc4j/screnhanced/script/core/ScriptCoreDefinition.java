package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.jetbrains.annotations.NotNull;

/**
 * Represents a function of a {@code core} namespace ({@link ScriptCoreNamespace#define}): its name, its {@code length} and its body.
 */
public final class ScriptCoreDefinition {
    private final @NotNull String name;
    private final int argumentCount;
    private final @NotNull ScriptFunction function;

    /**
     * Creates a {@link ScriptCoreDefinition} instance.
     *
     * @param name          the function name
     * @param argumentCount the number of arguments the function declares, its {@code length}
     * @param function      the function body
     */
    ScriptCoreDefinition(@NotNull String name, int argumentCount, @NotNull ScriptFunction function) {
        this.name          = name;
        this.argumentCount = argumentCount;
        this.function      = function;
    }

    /**
     * @return the function name, the property name in its namespace
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the number of arguments the function declares, its {@code length}
     */
    public int getArgumentCount() {
        return this.argumentCount;
    }

    /**
     * @return the function body
     */
    public @NotNull ScriptFunction getFunction() {
        return this.function;
    }
}
