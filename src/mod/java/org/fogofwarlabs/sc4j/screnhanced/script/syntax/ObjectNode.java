package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Represents an object literal, or an object pattern of a declaration, a parameter or an assignment.
 */
public final class ObjectNode extends SyntaxNode {
    private final @NotNull List<SyntaxNode> properties;
    private final boolean trailingComma;

    private boolean pattern;

    ObjectNode(@NotNull List<SyntaxNode> properties, boolean trailingComma, boolean pattern) {
        this.properties    = properties;
        this.trailingComma = trailingComma;

        this.pattern = pattern;
    }

    /**
     * @return the properties: {@link PropertyNode}s, with a {@link SpreadNode} in a literal or a {@link RestNode} in a pattern
     */
    public @NotNull List<@NotNull SyntaxNode> getProperties() {
        return Collections.unmodifiableList(this.properties);
    }

    /**
     * @return {@code true} if the node is a pattern, {@code false} otherwise (an object literal)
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

    void setProperty(int index, @NotNull SyntaxNode property) {
        this.properties.set(index, property);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        children.addAll(this.properties);
    }
}
