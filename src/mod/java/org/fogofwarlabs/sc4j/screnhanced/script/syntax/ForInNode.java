package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a {@code for (left in right)} or a {@code for (left of right)} loop, also {@code for await}.
 */
public final class ForInNode extends LoopNode {
    private final boolean of;
    private final boolean await;

    private final @NotNull SyntaxNode left;
    private final @NotNull SyntaxNode right;

    ForInNode(boolean of, boolean await, @NotNull SyntaxNode left, @NotNull SyntaxNode right, @NotNull SyntaxNode body) {
        super(body);

        this.of    = of;
        this.await = await;

        this.left  = left;
        this.right = right;
    }

    /**
     * @return {@code true} if the loop is a {@code for}-{@code of} loop, {@code false} otherwise (a {@code for}-{@code in} loop)
     */
    public boolean isOf() {
        return this.of;
    }

    /**
     * @return {@code true} if the loop is a {@code for await} loop, {@code false} otherwise
     */
    public boolean isAwait() {
        return this.await;
    }

    /**
     * @return the {@link VariableNode} with one declarator, or the target: a name, a member or a pattern
     */
    public @NotNull SyntaxNode getLeft() {
        return this.left;
    }

    /**
     * @return the object whose keys or the iterable whose values the loop visits
     */
    public @NotNull SyntaxNode getRight() {
        return this.right;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.left);
        children.add(this.right);
        children.add(this.getBody());
    }
}
