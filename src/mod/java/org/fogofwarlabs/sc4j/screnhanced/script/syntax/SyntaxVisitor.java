package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

/**
 * Visits the nodes of a syntax tree in source order ({@link SyntaxNode#visit}).
 */
@FunctionalInterface
public interface SyntaxVisitor {
    /**
     * Visits a node.
     *
     * @param node the node
     * @return {@code true} if the children of the node are to be visited, {@code false} otherwise
     */
    boolean visit(@NotNull SyntaxNode node);
}
