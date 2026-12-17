package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents a {@code yield} or {@code yield*} expression of a generator.
 */
public final class YieldNode extends SyntaxNode {
    private final @Nullable SyntaxNode argument;
    private final boolean delegate;

    YieldNode(@Nullable SyntaxNode argument, boolean delegate) {
        this.argument = argument;
        this.delegate = delegate;
    }

    /**
     * @return the yielded value, or {@code null} for a {@code yield} without one
     */
    public @Nullable SyntaxNode getArgument() {
        return this.argument;
    }

    /**
     * @return {@code true} if the node is a {@code yield*}, {@code false} otherwise
     */
    public boolean isDelegate() {
        return this.delegate;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.argument != null) {
            children.add(this.argument);
        }
    }
}
