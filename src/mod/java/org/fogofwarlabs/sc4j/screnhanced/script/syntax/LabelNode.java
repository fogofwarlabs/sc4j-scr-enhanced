package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a labelled statement {@code label: body}.
 */
public final class LabelNode extends SyntaxNode {
    private final @NotNull IdentifierNode label;
    private final @NotNull SyntaxNode body;

    LabelNode(@NotNull IdentifierNode label, @NotNull SyntaxNode body) {
        this.label = label;
        this.body  = body;
    }

    /**
     * @return the label
     */
    public @NotNull IdentifierNode getLabel() {
        return this.label;
    }

    /**
     * @return the labelled statement
     */
    public @NotNull SyntaxNode getBody() {
        return this.body;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.label);
        children.add(this.body);
    }
}
