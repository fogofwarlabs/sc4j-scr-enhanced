package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Represents a block {@code {...}}: a block statement, the body of a function or of a static block, or a block of {@code try}.
 */
public final class BlockNode extends SyntaxNode {
    private final @NotNull List<SyntaxNode> body;

    BlockNode(@NotNull List<SyntaxNode> body) {
        this.body = body;
    }

    /**
     * @return the statements and declarations of the block
     */
    public @NotNull List<@NotNull SyntaxNode> getBody() {
        return Collections.unmodifiableList(this.body);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.addAll(this.body);
    }
}
