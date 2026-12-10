package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Represents a {@code case} or the {@code default} clause of a {@code switch} statement.
 */
public final class SwitchCaseNode extends SyntaxNode {
    private final @Nullable SyntaxNode test;
    private final @NotNull List<SyntaxNode> body;

    SwitchCaseNode(@Nullable SyntaxNode test, @NotNull List<SyntaxNode> body) {
        this.test = test;
        this.body = body;
    }

    /**
     * @return the value of a {@code case}, or {@code null} for {@code default}
     */
    public @Nullable SyntaxNode getTest() {
        return this.test;
    }

    /**
     * @return the statements and declarations of the clause
     */
    public @NotNull List<@NotNull SyntaxNode> getBody() {
        return Collections.unmodifiableList(this.body);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.test != null) {
            children.add(this.test);
        }

        children.addAll(this.body);
    }
}
