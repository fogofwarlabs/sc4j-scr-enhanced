package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a rest element {@code ...target} of an array or object pattern, or a rest parameter.
 */
public final class RestNode extends SyntaxNode {
    private @NotNull SyntaxNode argument;

    RestNode(@NotNull SyntaxNode argument) {
        this.argument = argument;
    }

    /**
     * @return the target that receives the rest: a name, a pattern or, in an assignment, a member
     */
    public @NotNull SyntaxNode getArgument() {
        return this.argument;
    }

    void setArgument(@NotNull SyntaxNode argument) {
        this.argument = argument;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.argument);
    }
}
