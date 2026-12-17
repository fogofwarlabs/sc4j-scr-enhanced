package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a unary operation: {@code -}, {@code +}, {@code !}, {@code ~}, {@code typeof}, {@code void} or {@code delete} and its operand.
 */
public final class UnaryNode extends SyntaxNode {
    private final @NotNull String operator;
    private final @NotNull SyntaxNode operand;

    UnaryNode(@NotNull String operator, @NotNull SyntaxNode operand) {
        this.operator = operator;
        this.operand  = operand;
    }

    /**
     * @return the operator, such as {@code typeof}
     */
    public @NotNull String getOperator() {
        return this.operator;
    }

    /**
     * @return the operand
     */
    public @NotNull SyntaxNode getOperand() {
        return this.operand;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.operand);
    }
}
