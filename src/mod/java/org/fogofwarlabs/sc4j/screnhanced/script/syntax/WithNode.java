package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a {@code with} statement, whose body looks names up on an object first.
 */
public final class WithNode extends SyntaxNode {
    private final @NotNull SyntaxNode object;
    private final @NotNull SyntaxNode body;

    WithNode(@NotNull SyntaxNode object, @NotNull SyntaxNode body) {
        this.object = object;
        this.body   = body;
    }

    /**
     * @return the object whose properties the body sees as variables
     */
    public @NotNull SyntaxNode getObject() {
        return this.object;
    }

    /**
     * @return the body
     */
    public @NotNull SyntaxNode getBody() {
        return this.body;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.object);
        children.add(this.body);
    }
}
