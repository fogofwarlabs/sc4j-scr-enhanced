package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Represents a template literal, with the tag of a tagged template: its parts and the expressions between them.
 */
public final class TemplateNode extends SyntaxNode {
    private final @Nullable SyntaxNode tag;
    private final @NotNull List<TemplatePartNode> parts;
    private final @NotNull List<SyntaxNode> expressions;

    TemplateNode(@Nullable SyntaxNode tag, @NotNull List<TemplatePartNode> parts, @NotNull List<SyntaxNode> expressions) {
        this.tag         = tag;
        this.parts       = parts;
        this.expressions = expressions;
    }

    /**
     * @return the tag of a tagged template, or {@code null} for an untagged template
     */
    public @Nullable SyntaxNode getTag() {
        return this.tag;
    }

    /**
     * @return the parts, one more than the expressions
     */
    public @NotNull List<@NotNull TemplatePartNode> getParts() {
        return Collections.unmodifiableList(this.parts);
    }

    /**
     * @return the expressions of the substitutions, each between two parts
     */
    public @NotNull List<@NotNull SyntaxNode> getExpressions() {
        return Collections.unmodifiableList(this.expressions);
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.tag != null) {
            children.add(this.tag);
        }

        for (int index = 0; index < this.parts.size(); index++) {
            children.add(this.parts.get(index));

            if (index < this.expressions.size()) {
                children.add(this.expressions.get(index));
            }
        }
    }
}
