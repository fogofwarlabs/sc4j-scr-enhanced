package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Represents a {@code switch} statement; its cases share one block scope.
 */
public final class SwitchNode extends SyntaxNode {
    private final @NotNull SyntaxNode discriminant;
    private final @NotNull List<SwitchCaseNode> cases;

    SwitchNode(@NotNull SyntaxNode discriminant, @NotNull List<SwitchCaseNode> cases) {
        this.discriminant = discriminant;
        this.cases        = cases;
    }

    /**
     * @return the value the cases are compared with
     */
    public @NotNull SyntaxNode getDiscriminant() {
        return this.discriminant;
    }

    /**
     * @return the cases in source order
     */
    public @NotNull List<@NotNull SwitchCaseNode> getCases() {
        return Collections.unmodifiableList(this.cases);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.add(this.discriminant);
        children.addAll(this.cases);
    }
}
