package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

/**
 * The kind of a token of a script.
 */
public enum ScriptTokenKind {
    /**
     * An identifier name: an identifier, a keyword or a reserved word; the parser decides which.
     */
    NAME,
    /**
     * A private name, {@code #} and an identifier name.
     */
    PRIVATE_NAME,
    /**
     * A punctuator, such as {@code (}, {@code ?.} or {@code >>>=}.
     */
    PUNCTUATOR,
    /**
     * A number literal.
     */
    NUMBER,
    /**
     * A BigInt literal, a number literal with the suffix {@code n}.
     */
    BIGINT,
    /**
     * A string literal.
     */
    STRING,
    /**
     * A part of a template literal with its delimiters: from {@code `} or <code>}</code> to {@code `} or <code>${</code>.
     */
    TEMPLATE,
    /**
     * A regular expression literal with its flags.
     */
    REGEXP,
    /**
     * The end of the text.
     */
    END
}
