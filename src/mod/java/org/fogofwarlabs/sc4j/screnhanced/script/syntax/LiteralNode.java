package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a literal: a string, a number, a BigInt, {@code true} or {@code false}, {@code null} or a regular expression.
 */
public final class LiteralNode extends SyntaxNode {
    /**
     * The kind of a literal.
     */
    public enum Kind {
        /**
         * A string literal.
         */
        STRING,
        /**
         * A number literal.
         */
        NUMBER,
        /**
         * A BigInt literal.
         */
        BIGINT,
        /**
         * {@code true} or {@code false}.
         */
        BOOLEAN,
        /**
         * {@code null}.
         */
        NULL,
        /**
         * A regular expression literal.
         */
        REGEXP
    }


    private final @NotNull Kind kind;

    private final @NotNull String text;
    private final @NotNull String value;
    private final @NotNull String flags;

    LiteralNode(@NotNull Kind kind, @NotNull String text, @NotNull String value, @NotNull String flags) {
        this.kind = kind;

        this.text  = text;
        this.value = value;
        this.flags = flags;
    }

    /**
     * @return the kind of the literal
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the text of the literal as the script holds it, with quotes, slashes and flags
     */
    public @NotNull String getText() {
        return this.text;
    }

    /**
     * @return the value of a string, the pattern of a regular expression, the text of other literals
     */
    public @NotNull String getValue() {
        return this.value;
    }

    /**
     * @return the flags of a regular expression, an empty text for other literals
     */
    public @NotNull String getFlags() {
        return this.flags;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
    }
}
