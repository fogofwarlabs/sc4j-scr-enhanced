package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents a member of a class: a constructor, a method, a getter, a setter, a field or a static block.
 */
public final class ClassMemberNode extends SyntaxNode {
    /**
     * The kind of a class member.
     */
    public enum Kind {
        /**
         * The constructor.
         */
        CONSTRUCTOR,
        /**
         * A method, also an async or generator method.
         */
        METHOD,
        /**
         * A getter.
         */
        GETTER,
        /**
         * A setter.
         */
        SETTER,
        /**
         * A field, with or without an initializer.
         */
        FIELD,
        /**
         * A static block {@code static {}}.
         */
        STATIC_BLOCK
    }


    private final @NotNull Kind kind;
    private final boolean staticMember;

    private final @Nullable SyntaxNode key;
    private final boolean computed;

    private final @Nullable SyntaxNode value;

    ClassMemberNode(@NotNull Kind kind, boolean staticMember, @Nullable SyntaxNode key, boolean computed, @Nullable SyntaxNode value) {
        this.kind         = kind;
        this.staticMember = staticMember;

        this.key      = key;
        this.computed = computed;

        this.value = value;
    }

    /**
     * @return the kind of the member
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return {@code true} if the member is static, {@code false} otherwise
     */
    public boolean isStatic() {
        return this.staticMember;
    }

    /**
     * @return the key: an {@link IdentifierNode}, a string or number {@link LiteralNode}, a {@link PrivateNameNode} or the expression of a computed key; {@code null} for a static block
     */
    public @Nullable SyntaxNode getKey() {
        return this.key;
    }

    /**
     * @return {@code true} if the key is computed, {@code [key]}, {@code false} otherwise
     */
    public boolean isComputed() {
        return this.computed;
    }

    /**
     * @return the {@link FunctionNode} of a method, the initializer of a field or {@code null} for a field without one, the {@link BlockNode} of a static block
     */
    public @Nullable SyntaxNode getValue() {
        return this.value;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.key != null) {
            children.add(this.key);
        }

        if (this.value != null) {
            children.add(this.value);
        }
    }
}
