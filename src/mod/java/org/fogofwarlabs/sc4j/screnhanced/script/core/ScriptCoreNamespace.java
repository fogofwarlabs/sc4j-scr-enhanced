package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Represents a namespace of the {@code core} global, {@code core} itself included: its functions and the namespaces inside it, each in
 * definition order. The script sees every namespace as an object closed to new properties whose functions and namespaces are read-only,
 * non-enumerable and permanent properties.
 */
public final class ScriptCoreNamespace {
    private final @NotNull String name;

    private final @NotNull List<ScriptCoreDefinition> functions;
    private final @NotNull List<ScriptCoreNamespace> namespaces;
    private final @NotNull Set<String> memberNames;

    /**
     * Creates a {@link ScriptCoreNamespace} instance without functions and namespaces.
     *
     * @param name the namespace name, the property name in its outer namespace
     */
    ScriptCoreNamespace(@NotNull String name) {
        this.name = name;

        this.functions   = new ArrayList<>();
        this.namespaces  = new ArrayList<>();
        this.memberNames = new HashSet<>();
    }

    /**
     * @return the namespace name, the property name in its outer namespace
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the functions in definition order
     */
    public @NotNull List<ScriptCoreDefinition> getFunctions() {
        return Collections.unmodifiableList(this.functions);
    }

    /**
     * @return the namespaces inside this one in creation order
     */
    public @NotNull List<ScriptCoreNamespace> getNamespaces() {
        return Collections.unmodifiableList(this.namespaces);
    }


    /**
     * Defines a function.
     *
     * @param name          the function name
     * @param argumentCount the number of arguments the function declares, its {@code length}
     * @param function      the function body
     * @throws IllegalArgumentException if the namespace has a member of the name already
     */
    void define(@NotNull String name, int argumentCount, @NotNull ScriptFunction function) {
        this.addMemberName(name);
        this.functions.add(new ScriptCoreDefinition(name, argumentCount, function));
    }

    /**
     * Creates an empty namespace inside this one.
     *
     * @param name the namespace name
     * @return the created {@link ScriptCoreNamespace} instance
     * @throws IllegalArgumentException if the namespace has a member of the name already
     */
    @NotNull ScriptCoreNamespace createNamespace(@NotNull String name) {
        ScriptCoreNamespace namespace = new ScriptCoreNamespace(name);

        this.addMemberName(name);
        this.namespaces.add(namespace);

        return namespace;
    }

    private void addMemberName(@NotNull String name) {
        if (!this.memberNames.add(name)) {
            throw Exceptions.newIllegalArgumentException("The namespace {0} has a member {1} already.", this.name, name);
        }
    }
}
