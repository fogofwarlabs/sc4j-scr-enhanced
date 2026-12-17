package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents a {@code return} statement.
 */
public final class ReturnNode extends SyntaxNode {
    private final @Nullable SyntaxNode argument;

    ReturnNode(@Nullable SyntaxNode argument) {
        this.argument = argument;
    }

    /**
     * @return the returned value, or {@code null} for a {@code return} without one
     */
    public @Nullable SyntaxNode getArgument() {
        return this.argument;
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
