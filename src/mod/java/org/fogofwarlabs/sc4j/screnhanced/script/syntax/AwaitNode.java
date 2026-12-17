package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents an {@code await} expression of an async function.
 */
public final class AwaitNode extends SyntaxNode {
    private final @NotNull SyntaxNode argument;

    AwaitNode(@NotNull SyntaxNode argument) {
        this.argument = argument;
    }

    /**
     * @return the awaited value
     */
    public @NotNull SyntaxNode getArgument() {
        return this.argument;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.argument);
    }
}
