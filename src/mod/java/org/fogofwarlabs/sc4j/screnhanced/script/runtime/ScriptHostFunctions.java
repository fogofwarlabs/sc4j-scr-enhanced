package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Defines the host functions of a script machine and keeps the name and argument count of each in definition order, which the memory of a
 * saved machine depends on ({@link ScriptRuntime#computeSaveIdentity()}).
 */
final class ScriptHostFunctions {
    /**
     * The separator of the name and the argument count of a signature.
     */
    private static final char SIGNATURE_SEPARATOR = '/';

    private final @NotNull ScriptMachine machine;

    private final @NotNull List<@NotNull String> signatures;

    /**
     * Creates a {@link ScriptHostFunctions} instance that has defined no function.
     *
     * @param machine the script machine
     */
    ScriptHostFunctions(@NotNull ScriptMachine machine) {
        this.machine = machine;

        this.signatures = new ArrayList<>();
    }

    /**
     * @return the script machine
     */
    @NotNull ScriptMachine getMachine() {
        return this.machine;
    }

    /**
     * @return the signature of each defined function in definition order: the name, {@code /} and the argument count
     */
    @NotNull List<@NotNull String> getSignatures() {
        return List.copyOf(this.signatures);
    }


    /**
     * Defines a global function of the scripts that calls a host function ({@link ScriptMachine#defineFunction}) and keeps its signature.
     *
     * @param name          the global name of the function
     * @param argumentCount the {@code length} of the function, the number of arguments it expects
     * @param function      the host function
     * @throws ScriptException if the machine refuses the global name
     */
    void define(@NotNull String name, int argumentCount, @NotNull ScriptFunction function) throws ScriptException {
        this.machine.defineFunction(name, argumentCount, function);
        this.signatures.add(name + SIGNATURE_SEPARATOR + argumentCount);
    }
}
