package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents an increment or decrement, {@code ++} or {@code --} before or after its operand.
 */
public final class UpdateNode extends SyntaxNode {
    private final @NotNull String operator;
    private final boolean prefix;
    private final @NotNull SyntaxNode operand;

    UpdateNode(@NotNull String operator, boolean prefix, @NotNull SyntaxNode operand) {
        this.operator = operator;
        this.prefix   = prefix;
        this.operand  = operand;
    }

    /**
     * @return the operator, {@code ++} or {@code --}
     */
    public @NotNull String getOperator() {
        return this.operator;
    }

    /**
     * @return {@code true} if the operator comes before the operand, {@code false} otherwise
     */
    public boolean isPrefix() {
        return this.prefix;
    }

    /**
     * @return the operand, a name or a member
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
