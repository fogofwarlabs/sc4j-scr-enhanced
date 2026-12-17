package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents a {@code break} or {@code continue} statement with its label, if any.
 */
public final class JumpNode extends SyntaxNode {
    private final boolean continuing;
    private final @Nullable IdentifierNode label;

    JumpNode(boolean continuing, @Nullable IdentifierNode label) {
        this.continuing = continuing;
        this.label      = label;
    }

    /**
     * @return {@code true} if the node is a {@code continue}, {@code false} otherwise (a {@code break})
     */
    public boolean isContinue() {
        return this.continuing;
    }

    /**
     * @return the label, or {@code null}
     */
    public @Nullable IdentifierNode getLabel() {
        return this.label;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.label != null) {
            children.add(this.label);
        }
    }
}
