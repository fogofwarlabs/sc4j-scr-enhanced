package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Represents a call {@code callee(arguments)}, also after {@code ?.}, a {@code super} call, a dynamic import, or a {@code new} expression.
 */
public final class CallNode extends SyntaxNode {
    private final @NotNull SyntaxNode callee;
    private final @NotNull List<SyntaxNode> arguments;

    private final boolean optional;
    private final boolean construction;

    CallNode(@NotNull SyntaxNode callee, @NotNull List<SyntaxNode> arguments, boolean optional, boolean construction) {
        this.callee    = callee;
        this.arguments = arguments;

        this.optional     = optional;
        this.construction = construction;
    }

    /**
     * @return the called function, a {@link KeywordNode} for {@code super} and {@code import}
     */
    public @NotNull SyntaxNode getCallee() {
        return this.callee;
    }

    /**
     * @return the arguments, with {@link SpreadNode}s
     */
    public @NotNull List<@NotNull SyntaxNode> getArguments() {
        return Collections.unmodifiableList(this.arguments);
    }

    /**
     * @return {@code true} if the call follows {@code ?.}, {@code false} otherwise
     */
    public boolean isOptional() {
        return this.optional;
    }

    /**
     * @return {@code true} if the node is a {@code new} expression, {@code false} otherwise (a call)
     */
    public boolean isConstruction() {
        return this.construction;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.callee);
        children.addAll(this.arguments);
    }
}
