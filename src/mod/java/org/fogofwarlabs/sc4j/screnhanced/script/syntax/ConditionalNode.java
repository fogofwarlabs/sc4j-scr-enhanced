package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a conditional expression {@code test ? consequent : alternate}.
 */
public final class ConditionalNode extends SyntaxNode {
    private final @NotNull SyntaxNode test;
    private final @NotNull SyntaxNode consequent;
    private final @NotNull SyntaxNode alternate;

    ConditionalNode(@NotNull SyntaxNode test, @NotNull SyntaxNode consequent, @NotNull SyntaxNode alternate) {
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
     * @return the value when the condition holds
     */
    public @NotNull SyntaxNode getConsequent() {
        return this.consequent;
    }

    /**
     * @return the value when the condition does not hold
     */
    public @NotNull SyntaxNode getAlternate() {
        return this.alternate;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.test);
        children.add(this.consequent);
        children.add(this.alternate);
    }
}
