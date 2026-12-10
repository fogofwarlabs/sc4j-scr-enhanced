package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Represents the text of a template literal between two of its delimiters; the node's place covers the delimiters ({@code `}, <code>${</code>,
 * <code>}</code>).
 */
public final class TemplatePartNode extends SyntaxNode {
    private final @NotNull String raw;
    private final @Nullable String cooked;

    TemplatePartNode(@NotNull String raw, @Nullable String cooked) {
        this.raw    = raw;
        this.cooked = cooked;
    }

    /**
     * @return the text between the delimiters as the script holds it, each line break as a line feed
     */
    public @NotNull String getRaw() {
        return this.raw;
    }

    /**
     * @return the text with its escapes decoded, or {@code null} if a tagged template holds an escape that has no value
     */
    public @Nullable String getCooked() {
        return this.cooked;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
    }
}
