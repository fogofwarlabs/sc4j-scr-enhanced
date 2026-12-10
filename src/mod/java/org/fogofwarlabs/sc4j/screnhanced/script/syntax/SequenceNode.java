package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Represents a comma expression {@code first, second, ...}.
 */
public final class SequenceNode extends SyntaxNode {
    private final @NotNull List<SyntaxNode> expressions;

    SequenceNode(@NotNull List<SyntaxNode> expressions) {
        this.expressions = expressions;
    }

    /**
     * @return the expressions, at least two
     */
    public @NotNull List<@NotNull SyntaxNode> getExpressions() {
        return Collections.unmodifiableList(this.expressions);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.addAll(this.expressions);
    }
}
