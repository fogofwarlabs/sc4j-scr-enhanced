package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a comment of a script with its place in the text.
 */
public final class ScriptComment {
    /**
     * The kind of a comment.
     */
    public enum Kind {
        /**
         * A comment from {@code //} to the end of its line.
         */
        LINE,
        /**
         * A comment from {@code /*} to the next <code>*&#47;</code>, on one line or more.
         */
        BLOCK,
        /**
         * A comment from {@code <!--}, or from {@code -->} at the start of a line, to the end of its line.
         */
        HTML,
        /**
         * The comment from {@code #!} at the start of the text to the end of the first line.
         */
        HASHBANG
    }


    private final @NotNull Kind kind;

    private final int start;
    private final int end;
    private final int line;
    private final int column;

    private final boolean lineBreak;

    ScriptComment(@NotNull Kind kind, int start, int end, int line, int column, boolean lineBreak) {
        this.kind = kind;

        this.start  = start;
        this.end    = end;
        this.line   = line;
        this.column = column;

        this.lineBreak = lineBreak;
    }

    /**
     * @return the kind of the comment
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the offset of the first character of the comment
     */
    public int getStart() {
        return this.start;
    }

    /**
     * @return the offset after the last character of the comment; a line comment ends before its line break
     */
    public int getEnd() {
        return this.end;
    }

    /**
     * @return the line of the comment's first character from {@code 1}
     */
    public int getLine() {
        return this.line;
    }

    /**
     * @return the column of the comment's first character from {@code 1}
     */
    public int getColumn() {
        return this.column;
    }

    /**
     * @return {@code true} if the comment holds a line break, {@code false} otherwise
     */
    public boolean hasLineBreak() {
        return this.lineBreak;
    }
}
