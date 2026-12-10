package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Set;

/**
 * Represents a binary operation, logical ones included: {@code left operator right}. The left operand of {@code in} may be a
 * {@link PrivateNameNode}.
 */
public final class BinaryNode extends SyntaxNode {
    private static final @NotNull Set<String> LOGICAL_OPERATORS = Set.of("&&", "||", "??");


    private final @NotNull String operator;
    private final @NotNull SyntaxNode left;
    private final @NotNull SyntaxNode right;

    BinaryNode(@NotNull String operator, @NotNull SyntaxNode left, @NotNull SyntaxNode right) {
        this.operator = operator;
        this.left     = left;
        this.right    = right;
    }

    /**
     * @return the operator, such as {@code +}, {@code instanceof} or {@code ??}
     */
    public @NotNull String getOperator() {
        return this.operator;
    }

    /**
     * @return the left operand
     */
    public @NotNull SyntaxNode getLeft() {
        return this.left;
    }

    /**
     * @return the right operand
     */
    public @NotNull SyntaxNode getRight() {
        return this.right;
    }

    /**
     * @return {@code true} if the operator is {@code &&}, {@code ||} or {@code ??}, {@code false} otherwise
     */
    public boolean isLogical() {
        return LOGICAL_OPERATORS.contains(this.operator);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.left);
        children.add(this.right);
    }
}
