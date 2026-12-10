package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents an {@code if} statement with its {@code else} branch, if any.
 */
public final class IfNode extends SyntaxNode {
    private final @NotNull SyntaxNode test;
    private final @NotNull SyntaxNode consequent;
    private final @Nullable SyntaxNode alternate;

    IfNode(@NotNull SyntaxNode test, @NotNull SyntaxNode consequent, @Nullable SyntaxNode alternate) {
        this.test       = test;
        this.consequent = consequent;
        this.alternate  = alternate;
    }

    /**
     * @return the condition
     */
    public @NotNull SyntaxNode getTest() {
        return this.test;
    }

    /**
     * @return the statement that runs when the condition holds
     */
    public @NotNull SyntaxNode getConsequent() {
        return this.consequent;
    }

    /**
     * @return the statement after {@code else}, or {@code null}
     */
    public @Nullable SyntaxNode getAlternate() {
        return this.alternate;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.test);
        children.add(this.consequent);

        if (this.alternate != null) {
            children.add(this.alternate);
        }
    }
}
