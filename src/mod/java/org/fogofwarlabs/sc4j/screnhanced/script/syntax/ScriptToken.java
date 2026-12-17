package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents a token of a script: its kind, its text and value, and its place in the text.
 */
public final class ScriptToken {
    private static final char TEMPLATE_DELIMITER = '`';
    private static final char REGEXP_DELIMITER = '/';
    private static final @NotNull String SUBSTITUTION_START = "${";


    private final @NotNull ScriptTokenKind kind;

    private final int start;
    private final int end;
    private final int line;
    private final int column;
    private final boolean lineBreakBefore;

    private final @NotNull String text;
    private final @Nullable String value;
    private final boolean escaped;
    private final boolean legacyOctal;

    ScriptToken(@NotNull ScriptTokenKind kind, int start, int end, int line, int column, boolean lineBreakBefore, @NotNull String text,
                @Nullable String value, boolean escaped, boolean legacyOctal) {
        this.kind = kind;

        this.start           = start;
        this.end             = end;
        this.line            = line;
        this.column          = column;
        this.lineBreakBefore = lineBreakBefore;

        this.text        = text;
        this.value       = value;
        this.escaped     = escaped;
        this.legacyOctal = legacyOctal;
    }

    /**
     * @return the kind of the token
     */
    public @NotNull ScriptTokenKind getKind() {
        return this.kind;
    }

    /**
     * @return the offset of the token's first character
     */
    public int getStart() {
        return this.start;
    }

    /**
     * @return the offset after the token's last character
     */
    public int getEnd() {
        return this.end;
    }

    /**
     * @return the line of the token's first character from {@code 1}
     */
    public int getLine() {
        return this.line;
    }

    /**
     * @return the column of the token's first character from {@code 1}, in characters
     */
    public int getColumn() {
        return this.column;
    }

    /**
     * @return {@code true} if a line break, also one inside a comment, comes between the token and the token before it, {@code false} otherwise
     */
    public boolean hasLineBreakBefore() {
        return this.lineBreakBefore;
    }

    /**
     * @return the text of the token as the script holds it
     */
    public @NotNull String getText() {
        return this.text;
    }

    /**
     * Returns the value of the token: the name of a name with its escapes decoded, the name of a private name without {@code #}, the value of a
     * string, the cooked value of a template part, the pattern of a regular expression, the text of other tokens.
     *
     * @return the value, or {@code null} for a template part with an escape that has no cooked value
     */
    public @Nullable String getValue() {
        return this.value;
    }

    /**
     * @return {@code true} if a name or a private name holds a Unicode escape, {@code false} otherwise
     */
    public boolean isEscaped() {
        return this.escaped;
    }

    /**
     * @return {@code true} if a number has a legacy leading zero or a string holds a legacy octal escape, {@code \8} or {@code \9}, {@code false} otherwise
     */
    public boolean isLegacyOctal() {
        return this.legacyOctal;
    }

    /**
     * @return the flags of a regular expression, or an empty text for other tokens
     */
    public @NotNull String getRegExpFlags() {
        return this.kind == ScriptTokenKind.REGEXP ? this.text.substring(this.text.lastIndexOf(REGEXP_DELIMITER) + 1) : "";
    }

    /**
     * @return {@code true} if the token is a template part that starts a template literal, {@code false} otherwise
     */
    public boolean isTemplateStart() {
        return this.kind == ScriptTokenKind.TEMPLATE && this.text.charAt(0) == TEMPLATE_DELIMITER;
    }

    /**
     * @return {@code true} if the token is a template part that ends a template literal, {@code false} otherwise
     */
    public boolean isTemplateEnd() {
        return this.kind == ScriptTokenKind.TEMPLATE && !this.text.endsWith(SUBSTITUTION_START);
    }

    /**
     * Checks whether the token is a punctuator.
     *
     * @param punctuator the punctuator
     * @return {@code true} if the token is the punctuator, {@code false} otherwise
     */
    public boolean isPunctuator(@NotNull String punctuator) {
        return this.kind == ScriptTokenKind.PUNCTUATOR && this.text.equals(punctuator);
    }

    /**
     * Checks whether the token is a name without escapes, as a keyword or a contextual keyword must be.
     *
     * @param name the name
     * @return {@code true} if the token is the name without escapes, {@code false} otherwise
     */
    public boolean isName(@NotNull String name) {
        return this.kind == ScriptTokenKind.NAME && !this.escaped && this.text.equals(name);
    }

    /**
     * @return the token as its kind and text, for messages
     */
    @Override
    public @NotNull String toString() {
        return this.kind + " " + this.text;
    }
}
