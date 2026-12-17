package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents an expression that is a keyword: {@code this}, {@code super}, {@code import} of a dynamic import or {@code new.target}.
 */
public final class KeywordNode extends SyntaxNode {
    /**
     * The keyword of a keyword expression.
     */
    public enum Kind {
        /**
         * {@code this}.
         */
        THIS,
        /**
         * {@code super}, the callee of a {@code super} call or the object of a {@code super} property.
         */
        SUPER,
        /**
         * {@code import}, the callee of a dynamic import {@code import(specifier)}.
         */
        IMPORT,
        /**
         * {@code new.target}.
         */
        NEW_TARGET
    }


    private final @NotNull Kind kind;

    KeywordNode(@NotNull Kind kind) {
        this.kind = kind;
    }

    /**
     * @return the keyword
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
    }
}
