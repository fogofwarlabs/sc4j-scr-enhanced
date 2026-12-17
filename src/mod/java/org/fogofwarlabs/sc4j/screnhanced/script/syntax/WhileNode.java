package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a {@code while} loop or a {@code do}-{@code while} loop.
 */
public final class WhileNode extends LoopNode {
    private final @NotNull SyntaxNode test;
    private final boolean doWhile;

    WhileNode(@NotNull SyntaxNode test, @NotNull SyntaxNode body, boolean doWhile) {
        super(body);

        this.test    = test;
        this.doWhile = doWhile;
    }

    /**
     * @return the condition
     */
    public @NotNull SyntaxNode getTest() {
        return this.test;
    }

    /**
     * @return {@code true} if the loop is a {@code do}-{@code while} loop, whose body comes before the condition, {@code false} otherwise
     */
    public boolean isDoWhile() {
        return this.doWhile;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.doWhile) {
            children.add(this.getBody());
            children.add(this.test);
        } else {
            children.add(this.test);
            children.add(this.getBody());
        }
    }
}
