package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Represents a class declaration or a class expression: its name, its heritage and its members.
 */
public final class ClassNode extends SyntaxNode {
    private final boolean declaration;
    private final @Nullable IdentifierNode name;
    private final @Nullable SyntaxNode superClass;
    private final @NotNull List<ClassMemberNode> members;

    ClassNode(boolean declaration, @Nullable IdentifierNode name, @Nullable SyntaxNode superClass, @NotNull List<ClassMemberNode> members) {
        this.declaration = declaration;
        this.name        = name;
        this.superClass  = superClass;
        this.members     = members;
    }

    /**
     * @return {@code true} if the class is a declaration, which binds its name in the enclosing scope, {@code false} otherwise (an expression)
     */
    public boolean isDeclaration() {
        return this.declaration;
    }

    /**
     * @return the name of the class, or {@code null} for an anonymous class expression
     */
    public @Nullable IdentifierNode getName() {
        return this.name;
    }

    /**
     * @return the expression after {@code extends}, or {@code null}
     */
    public @Nullable SyntaxNode getSuperClass() {
        return this.superClass;
    }

    /**
     * @return the members in source order
     */
    public @NotNull List<@NotNull ClassMemberNode> getMembers() {
        return Collections.unmodifiableList(this.members);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.name != null) {
            children.add(this.name);
        }

        if (this.superClass != null) {
            children.add(this.superClass);
        }

        children.addAll(this.members);
    }
}
