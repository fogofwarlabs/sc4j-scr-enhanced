package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Represents a whole script, the root of its syntax tree.
 */
public final class ProgramNode extends SyntaxNode {
    private final @NotNull List<SyntaxNode> body;
    private final boolean strict;

    ProgramNode(@NotNull List<SyntaxNode> body, boolean strict) {
        this.body   = body;
        this.strict = strict;
    }

    /**
     * @return the statements and declarations of the script
     */
    public @NotNull List<@NotNull SyntaxNode> getBody() {
        return Collections.unmodifiableList(this.body);
    }

    /**
     * @return {@code true} if the script starts with a {@code "use strict"} directive, {@code false} otherwise
     */
    public boolean isStrict() {
        return this.strict;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.addAll(this.body);
    }
}
