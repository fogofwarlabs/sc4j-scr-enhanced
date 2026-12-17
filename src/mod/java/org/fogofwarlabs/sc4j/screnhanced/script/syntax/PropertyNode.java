package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents a property of an object literal or an object pattern: its key and its value, a method, a getter or a setter.
 * <p>
 * The key and the value of a shorthand property {@code {name}} are the same {@link IdentifierNode}, a variable; in {@code {name = value}} the key
 * is the target of the {@link DefaultValueNode} value. A shorthand property has the value as its only child.
 */
public final class PropertyNode extends SyntaxNode {
    /**
     * The kind of a property.
     */
    public enum Kind {
        /**
         * A property with a value: {@code key: value}, a shorthand property, or a property of a pattern.
         */
        VALUE,
        /**
         * A method {@code key() {}}, also an async or generator method.
         */
        METHOD,
        /**
         * A getter {@code get key() {}}.
         */
        GETTER,
        /**
         * A setter {@code set key(value) {}}.
         */
        SETTER
    }


    /**
     * Finds the name of a key that is an identifier name or a string.
     *
     * @param key      the key
     * @param computed {@code true} if the key is computed, {@code [key]}
     * @return the name, or {@code null} if the key is computed or a number
     */
    static @Nullable String findKeyName(@NotNull SyntaxNode key, boolean computed) {
        if (computed) {
            return null;
        }

        return switch (key) {
            case IdentifierNode identifier -> identifier.getName();
            case LiteralNode literal when literal.getKind() == LiteralNode.Kind.STRING -> literal.getValue();
            default -> null;
        };
    }


    private final @NotNull Kind kind;
    private final @NotNull SyntaxNode key;
    private final boolean computed;
    private final boolean shorthand;

    private @NotNull SyntaxNode value;

    PropertyNode(@NotNull Kind kind, @NotNull SyntaxNode key, boolean computed, boolean shorthand, @NotNull SyntaxNode value) {
        this.kind      = kind;
        this.key       = key;
        this.computed  = computed;
        this.shorthand = shorthand;

        this.value = value;
    }

    /**
     * @return the kind of the property
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the key: an {@link IdentifierNode}, a string or number {@link LiteralNode}, or the expression of a computed key
     */
    public @NotNull SyntaxNode getKey() {
        return this.key;
    }

    /**
     * @return {@code true} if the key is computed, {@code [key]}, {@code false} otherwise
     */
    public boolean isComputed() {
        return this.computed;
    }

    /**
     * @return {@code true} if the property is a shorthand property, {@code {name}} or {@code {name = value}}, {@code false} otherwise
     */
    public boolean isShorthand() {
        return this.shorthand;
    }

    /**
     * @return the value: an expression, a pattern with its default value, or the {@link FunctionNode} of a method, getter or setter
     */
    public @NotNull SyntaxNode getValue() {
        return this.value;
    }

    void setValue(@NotNull SyntaxNode value) {
        this.value = value;
    }


    /**
     * Finds the name of the key that is an identifier name or a string.
     *
     * @return the name, or {@code null} if the key is computed or a number
     */
    public @Nullable String findKeyName() {
        return findKeyName(this.key, this.computed);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (!this.shorthand) {
            children.add(this.key);
        }

        children.add(this.value);
    }
}
