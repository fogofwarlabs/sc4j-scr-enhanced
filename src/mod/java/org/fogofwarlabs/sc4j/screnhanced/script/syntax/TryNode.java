package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents a {@code try} statement with its {@code catch} clause, its {@code finally} block, or both.
 */
public final class TryNode extends SyntaxNode {
    private final @NotNull BlockNode block;
    private final @Nullable CatchNode handler;
    private final @Nullable BlockNode finalizer;

    TryNode(@NotNull BlockNode block, @Nullable CatchNode handler, @Nullable BlockNode finalizer) {
        this.block     = block;
        this.handler   = handler;
        this.finalizer = finalizer;
    }

    /**
     * @return the block after {@code try}
     */
    public @NotNull BlockNode getBlock() {
        return this.block;
    }

    /**
     * @return the {@code catch} clause, or {@code null}
     */
    public @Nullable CatchNode getHandler() {
        return this.handler;
    }

    /**
     * @return the block after {@code finally}, or {@code null}
     */
    public @Nullable BlockNode getFinalizer() {
        return this.finalizer;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.block);

        if (this.handler != null) {
            children.add(this.handler);
        }

        if (this.finalizer != null) {
            children.add(this.finalizer);
        }
    }
}
