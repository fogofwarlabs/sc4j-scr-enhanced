package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a {@code throw} statement.
 */
public final class ThrowNode extends SyntaxNode {
    private final @NotNull SyntaxNode argument;

    ThrowNode(@NotNull SyntaxNode argument) {
        this.argument = argument;
    }

    /**
     * @return the thrown value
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
