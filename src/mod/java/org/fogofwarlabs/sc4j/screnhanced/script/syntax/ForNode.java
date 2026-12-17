package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents a {@code for (initializer; test; update)} loop.
 */
public final class ForNode extends LoopNode {
    private final @Nullable SyntaxNode initializer;
    private final @Nullable SyntaxNode test;
    private final @Nullable SyntaxNode update;

    ForNode(@Nullable SyntaxNode initializer, @Nullable SyntaxNode test, @Nullable SyntaxNode update, @NotNull SyntaxNode body) {
        super(body);

        this.initializer = initializer;
        this.test        = test;
        this.update      = update;
    }

    /**
     * @return the {@link VariableNode} or the expression before the first {@code ;}, or {@code null}
     */
    public @Nullable SyntaxNode getInitializer() {
        return this.initializer;
    }

    /**
     * @return the condition, or {@code null}
     */
    public @Nullable SyntaxNode getTest() {
        return this.test;
    }

    /**
     * @return the expression after the second {@code ;}, or {@code null}
     */
    public @Nullable SyntaxNode getUpdate() {
        return this.update;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.initializer != null) {
            children.add(this.initializer);
        }

        if (this.test != null) {
            children.add(this.test);
        }

        if (this.update != null) {
            children.add(this.update);
        }

        children.add(this.getBody());
    }
}
