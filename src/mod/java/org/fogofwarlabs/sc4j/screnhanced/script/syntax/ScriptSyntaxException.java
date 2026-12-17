package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Signals that a text is not a valid script: the message of the syntax error and its place in the text.
 */
public final class ScriptSyntaxException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;


    private final int offset;
    private final int line;
    private final int column;

    /**
     * Creates a {@link ScriptSyntaxException} instance.
     *
     * @param message the message of the syntax error, without its place
     * @param offset  the offset of the error in the text, in characters from {@code 0}
     * @param line    the line of the error from {@code 1}
     * @param column  the column of the error on its line, in characters from {@code 1}
     */
    ScriptSyntaxException(@NotNull String message, int offset, int line, int column) {
        super(message);

        this.offset = offset;
        this.line   = line;
        this.column = column;
    }

    /**
     * @return the offset of the error in the text, in characters from {@code 0}
     */
    public int getOffset() {
        return this.offset;
    }

    /**
     * @return the line of the error from {@code 1}
     */
    public int getLine() {
        return this.line;
    }

    /**
     * @return the column of the error on its line, in characters from {@code 1}
     */
    public int getColumn() {
        return this.column;
    }
}
