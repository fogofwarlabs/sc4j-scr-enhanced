package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents an expression statement, also a directive such as {@code "use strict"} at the start of a script or a function body.
 */
public final class ExpressionStatementNode extends SyntaxNode {
    private final @NotNull SyntaxNode expression;

    private @Nullable String directive;

    ExpressionStatementNode(@NotNull SyntaxNode expression) {
        this.expression = expression;

        this.directive = null;
    }

    /**
     * @return the expression
     */
    public @NotNull SyntaxNode getExpression() {
        return this.expression;
    }

    /**
     * @return the text of a directive between its quotes, or {@code null} if the statement is not a directive
     */
    public @Nullable String getDirective() {
        return this.directive;
    }

    void setDirective(@Nullable String directive) {
        this.directive = directive;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.expression);
    }
}
