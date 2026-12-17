package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Represents an array literal, or an array pattern of a declaration, a parameter or an assignment.
 */
public final class ArrayNode extends SyntaxNode {
    private final @NotNull List<@Nullable SyntaxNode> elements;
    private final boolean trailingComma;

    private boolean pattern;

    ArrayNode(@NotNull List<@Nullable SyntaxNode> elements, boolean trailingComma, boolean pattern) {
        this.elements      = elements;
        this.trailingComma = trailingComma;

        this.pattern = pattern;
    }

    /**
     * @return the elements, {@code null} for a hole; a {@link SpreadNode} in a literal, a {@link RestNode} in a pattern
     */
    public @NotNull List<@Nullable SyntaxNode> getElements() {
        return Collections.unmodifiableList(this.elements);
    }

    /**
     * @return {@code true} if the node is a pattern, {@code false} otherwise (an array literal)
     */
    public boolean isPattern() {
        return this.pattern;
    }

    boolean hasTrailingComma() {
        return this.trailingComma;
    }

    void setPattern(boolean pattern) {
        this.pattern = pattern;
    }

    void setElement(int index, @NotNull SyntaxNode element) {
        this.elements.set(index, element);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        for (SyntaxNode element : this.elements) {
            if (element != null) {
                children.add(element);
            }
        }
    }
}
