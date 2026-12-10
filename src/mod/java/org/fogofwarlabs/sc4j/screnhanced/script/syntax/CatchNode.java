package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents the {@code catch} clause of a {@code try} statement.
 */
public final class CatchNode extends SyntaxNode {
    private final @Nullable SyntaxNode parameter;
    private final @NotNull BlockNode body;

    CatchNode(@Nullable SyntaxNode parameter, @NotNull BlockNode body) {
        this.parameter = parameter;
        this.body      = body;
    }

    /**
     * @return the catch variable or pattern, or {@code null} for {@code catch} without one
     */
    public @Nullable SyntaxNode getParameter() {
        return this.parameter;
    }

    /**
     * @return the block of the clause
     */
    public @NotNull BlockNode getBody() {
        return this.body;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.parameter != null) {
            children.add(this.parameter);
        }

        children.add(this.body);
    }
}
