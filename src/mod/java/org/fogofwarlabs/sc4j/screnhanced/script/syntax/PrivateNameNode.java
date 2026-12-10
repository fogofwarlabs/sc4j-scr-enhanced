package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a private name of a class, {@code #name}: the key of a private member or the member read after {@code .}, {@code ?.} or before
 * {@code in}.
 */
public final class PrivateNameNode extends SyntaxNode {
    private final @NotNull String name;

    PrivateNameNode(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name without {@code #}, with its Unicode escapes decoded
     */
    public @NotNull String getName() {
        return this.name;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
    }
}
