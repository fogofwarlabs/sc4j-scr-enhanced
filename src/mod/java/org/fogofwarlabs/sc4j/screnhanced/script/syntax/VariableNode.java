package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Represents a {@code var}, {@code let} or {@code const} declaration.
 */
public final class VariableNode extends SyntaxNode {
    /**
     * The keyword of a variable declaration.
     */
    public enum Kind {
        /**
         * {@code var}, bound in the function or the script.
         */
        VAR,
        /**
         * {@code let}, bound in the block.
         */
        LET,
        /**
         * {@code const}, bound in the block.
         */
        CONST
    }


    private final @NotNull Kind kind;
    private final @NotNull List<DeclaratorNode> declarators;

    VariableNode(@NotNull Kind kind, @NotNull List<DeclaratorNode> declarators) {
        this.kind        = kind;
        this.declarators = declarators;
    }

    /**
     * @return the keyword of the declaration
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the declared variables with their initializers, at least one
     */
    public @NotNull List<@NotNull DeclaratorNode> getDeclarators() {
        return Collections.unmodifiableList(this.declarators);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.addAll(this.declarators);
    }
}
