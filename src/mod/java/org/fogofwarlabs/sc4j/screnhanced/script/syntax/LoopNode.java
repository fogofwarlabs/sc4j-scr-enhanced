package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a loop statement: {@code while}, {@code do}-{@code while}, {@code for}, {@code for}-{@code in} or {@code for}-{@code of}.
 */
public abstract class LoopNode extends SyntaxNode {
    private final @NotNull SyntaxNode body;

    LoopNode(@NotNull SyntaxNode body) {
        this.body = body;
    }

    /**
     * @return the statement the loop repeats
     */
    public @NotNull SyntaxNode getBody() {
        return this.body;
    }
}
