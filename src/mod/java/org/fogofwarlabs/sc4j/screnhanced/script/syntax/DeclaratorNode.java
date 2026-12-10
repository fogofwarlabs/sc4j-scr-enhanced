package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents one variable of a declaration, {@code target = initializer}, with or without the initializer.
 */
public final class DeclaratorNode extends SyntaxNode {
    private final @NotNull SyntaxNode target;
    private final @Nullable SyntaxNode initializer;

    DeclaratorNode(@NotNull SyntaxNode target, @Nullable SyntaxNode initializer) {
        this.target      = target;
        this.initializer = initializer;
    }

    /**
     * @return the declared name or the binding pattern
     */
    public @NotNull SyntaxNode getTarget() {
        return this.target;
    }

    /**
     * @return the initializer, or {@code null}
     */
    public @Nullable SyntaxNode getInitializer() {
        return this.initializer;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.target);

        if (this.initializer != null) {
            children.add(this.initializer);
        }
    }
}
