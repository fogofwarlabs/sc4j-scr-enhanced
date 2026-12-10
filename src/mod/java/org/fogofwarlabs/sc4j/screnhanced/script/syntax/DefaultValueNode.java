package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents a target with a default value, {@code target = value}: a parameter or an element or property of a pattern.
 */
public final class DefaultValueNode extends SyntaxNode {
    private @NotNull SyntaxNode target;
    private final @NotNull SyntaxNode value;

    DefaultValueNode(@NotNull SyntaxNode target, @NotNull SyntaxNode value) {
        this.target = target;
        this.value  = value;
    }

    /**
     * @return the target: a name, a pattern or, in an assignment, a member
     */
    public @NotNull SyntaxNode getTarget() {
        return this.target;
    }

    /**
     * @return the default value
     */
    public @NotNull SyntaxNode getValue() {
        return this.value;
    }

    void setTarget(@NotNull SyntaxNode target) {
        this.target = target;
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
