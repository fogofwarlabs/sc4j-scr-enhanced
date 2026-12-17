package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a spread element {@code ...value} of an array literal, an object literal or the arguments of a call.
 */
public final class SpreadNode extends SyntaxNode {
    private final @NotNull SyntaxNode argument;

    SpreadNode(@NotNull SyntaxNode argument) {
        this.argument = argument;
    }

    /**
     * @return the spread value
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
