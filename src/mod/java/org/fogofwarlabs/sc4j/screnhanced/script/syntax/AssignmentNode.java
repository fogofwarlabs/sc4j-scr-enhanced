package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents an assignment: {@code target = value}, a compound assignment such as {@code +=}, or a logical assignment such as {@code ??=}.
 */
public final class AssignmentNode extends SyntaxNode {
    private final @NotNull String operator;
    private final @NotNull SyntaxNode target;
    private final @NotNull SyntaxNode value;

    AssignmentNode(@NotNull String operator, @NotNull SyntaxNode target, @NotNull SyntaxNode value) {
        this.operator = operator;
        this.target   = target;
        this.value    = value;
    }

    /**
     * @return the operator, such as {@code =} or {@code &&=}
     */
    public @NotNull String getOperator() {
        return this.operator;
    }

    /**
     * @return the target: a name, a member, a {@link ParenthesizedNode} of one, or for {@code =} an array or object pattern
     */
    public @NotNull SyntaxNode getTarget() {
        return this.target;
    }

    /**
     * @return the assigned value
     */
    public @NotNull SyntaxNode getValue() {
        return this.value;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.target);
        children.add(this.value);
    }
}
