package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Represents a node of the syntax tree of a script: its place in the text, its parent and its children in source order.
 */
public abstract class SyntaxNode {
    private int start;
    private int end;
    private int line;
    private int column;

    private @Nullable SyntaxNode parent;

    SyntaxNode() {
        this.start  = 0;
        this.end    = 0;
        this.line   = 0;
        this.column = 0;

        this.parent = null;
    }

    /**
     * @return the offset of the node's first character
     */
    public int getStart() {
        return this.start;
    }

    /**
     * @return the offset after the node's last character
     */
    public int getEnd() {
        return this.end;
    }

    /**
     * @return the line of the node's first character from {@code 1}
     */
    public int getLine() {
        return this.line;
    }

    /**
     * @return the column of the node's first character from {@code 1}, in characters
     */
    public int getColumn() {
        return this.column;
    }

    /**
     * @return the parent of the node, or {@code null} for the program
     */
    public @Nullable SyntaxNode getParent() {
        return this.parent;
    }

    /**
     * @return the children of the node in source order
     */
    public @NotNull List<@NotNull SyntaxNode> getChildren() {
        List<SyntaxNode> children = new ArrayList<>();

        this.addChildren(children);

        return children;
    }


    /**
     * Visits the node and its descendants in source order, each node before its children.
     *
     * @param visitor the visitor, which decides for each node whether its children are visited
     */
    public final void visit(@NotNull SyntaxVisitor visitor) {
        Deque<SyntaxNode> pending = new ArrayDeque<>();

        pending.push(this);

        while (!pending.isEmpty()) {
            SyntaxNode node = pending.pop();

            if (!visitor.visit(node)) {
                continue;
            }

            List<SyntaxNode> children = node.getChildren();

            for (int index = children.size() - 1; index >= 0; index--) {
                pending.push(children.get(index));
            }
        }
    }

    /**
     * Sets the place of the node in the text.
     */
    void locate(int start, int end, int line, int column) {
        this.start  = start;
        this.end    = end;
        this.line   = line;
        this.column = column;
    }

    /**
     * Gives the node the place of another node.
     */
    void locate(@NotNull SyntaxNode other) {
        this.locate(other.start, other.end, other.line, other.column);
    }

    /**
     * Sets the parent of every descendant of the node.
     */
    void linkChildren() {
        this.visit(node -> {
            for (SyntaxNode child : node.getChildren()) {
                child.parent = node;
            }

            return true;
        });
    }

    /**
     * Adds the children of the node in source order.
     */
    abstract void addChildren(@NotNull List<SyntaxNode> children);
}
