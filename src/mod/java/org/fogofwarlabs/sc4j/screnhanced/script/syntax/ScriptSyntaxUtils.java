package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Set;

/**
 * Provides what the tokenizer, the parser and the tools of the script folder share about the script syntax: the punctuators, the line
 * terminators and the names that the target of an assignment or a binding writes.
 */
public final class ScriptSyntaxUtils {
    /**
     * The punctuators of the language; the tokenizer reads a {@code /} or {@code /=} and a <code>}</code> as punctuators first.
     */
    public static final @NotNull Set<String> PUNCTUATORS = Set.of(
            "{", "}", "(", ")", "[", "]", ";", ",", "<", ">", "<=", ">=", "==", "!=", "===", "!==", "+", "-", "*", "/", "%", "**", "++", "--",
            "<<", ">>", ">>>", "&", "|", "^", "!", "~", "&&", "||", "??", "?", "?.", ":", "=", "+=", "-=", "*=", "/=", "%=", "**=", "<<=", ">>=",
            ">>>=", "&=", "|=", "^=", "&&=", "||=", "??=", "=>", ".", "..."
    );

    private static final char LINE_FEED = '\n';
    private static final char CARRIAGE_RETURN = '\r';
    private static final char LINE_SEPARATOR = '\u2028';
    private static final char PARAGRAPH_SEPARATOR = '\u2029';

    /**
     * Checks whether a character ends a line: a line feed, a carriage return, or a line or paragraph separator.
     *
     * @param character a character
     * @return {@code true} if the character ends a line, {@code false} otherwise
     */
    public static boolean isLineTerminator(char character) {
        return character == LINE_FEED || character == CARRIAGE_RETURN || character == LINE_SEPARATOR || character == PARAGRAPH_SEPARATOR;
    }

    /**
     * Adds the names that the target of an assignment or a binding writes: a name, or the names of a pattern with its default values, rest
     * elements and properties, each also in parentheses.
     *
     * @param target the name or pattern
     * @param names  the list to which the names are added in source order
     */
    public static void collectTargetNames(@NotNull SyntaxNode target, @NotNull List<IdentifierNode> names) {
        switch (target) {
            case IdentifierNode identifier -> names.add(identifier);
            case ParenthesizedNode parenthesized -> collectTargetNames(parenthesized.getExpression(), names);
            case DefaultValueNode value -> collectTargetNames(value.getTarget(), names);
            case RestNode rest -> collectTargetNames(rest.getArgument(), names);
            case SpreadNode spread -> collectTargetNames(spread.getArgument(), names);
            case PropertyNode property -> collectTargetNames(property.getValue(), names);
            case ArrayNode array -> {
                for (SyntaxNode element : array.getElements()) {
                    if (element != null) {
                        collectTargetNames(element, names);
                    }
                }
            }
            case ObjectNode object -> {
                for (SyntaxNode property : object.getProperties()) {
                    collectTargetNames(property, names);
                }
            }
            default -> {
            }
        }
    }

    private ScriptSyntaxUtils() {
    }
}
