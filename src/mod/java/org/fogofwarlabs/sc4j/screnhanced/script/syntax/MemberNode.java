package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a member access: {@code object.name}, {@code object[expression]}, {@code object.#name}, or one of them after {@code ?.}.
 */
public final class MemberNode extends SyntaxNode {
    private final @NotNull SyntaxNode object;
    private final @NotNull SyntaxNode property;

    private final boolean computed;
    private final boolean optional;

    MemberNode(@NotNull SyntaxNode object, @NotNull SyntaxNode property, boolean computed, boolean optional) {
        this.object   = object;
        this.property = property;

        this.computed = computed;
        this.optional = optional;
    }

    /**
     * @return the object whose member is read, a {@link KeywordNode} for {@code super}
     */
    public @NotNull SyntaxNode getObject() {
        return this.object;
    }

    /**
     * @return the member: an {@link IdentifierNode} property name, a {@link PrivateNameNode}, or the expression of a computed member
     */
    public @NotNull SyntaxNode getProperty() {
        return this.property;
    }

    /**
     * @return {@code true} if the member is computed, {@code object[expression]}, {@code false} otherwise
     */
    public boolean isComputed() {
        return this.computed;
    }

    /**
     * @return {@code true} if the access follows {@code ?.}, {@code false} otherwise
     */
    public boolean isOptional() {
        return this.optional;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.object);
        children.add(this.property);
    }
}
