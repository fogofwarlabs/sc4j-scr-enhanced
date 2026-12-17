package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Splits the text of a script into tokens, one at a time, and records its comments.
 * <p>
 * A {@code /}, {@code /=} or <code>}</code> is read as a punctuator; the parser reads such a token again as a regular expression
 * ({@link #rescanRegExp}) or as the continuation of a template ({@link #rescanTemplate}) where its grammar expects one.
 * Lines end with a line feed, a carriage return, both, or a line or paragraph separator; columns count characters from {@code 1}.
 */
final class ScriptTokenizer {
    private static final int LONGEST_PUNCTUATOR = 4;
    private static final @NotNull String OPTIONAL_CHAINING = "?.";
    private static final @NotNull String REGEXP_FLAGS = "dgimsuyv";
    private static final char UNICODE_FLAG = 'u';
    private static final char UNICODE_SETS_FLAG = 'v';
    private static final @NotNull String HASHBANG = "#!";
    private static final @NotNull String HTML_OPEN_COMMENT = "<!--";
    private static final @NotNull String HTML_CLOSE_COMMENT = "-->";
    private static final @NotNull String SUBSTITUTION_START = "${";

    private static final char BACKSLASH = '\\';
    private static final char LINE_FEED = '\n';
    private static final char CARRIAGE_RETURN = '\r';
    private static final char LINE_SEPARATOR = '\u2028';
    private static final char PARAGRAPH_SEPARATOR = '\u2029';
    private static final char LINE_TABULATION = '\u000B';
    private static final char NO_BREAK_SPACE = '\u00A0';
    private static final char BYTE_ORDER_MARK = '\uFEFF';
    private static final char ZERO_WIDTH_NON_JOINER = '\u200C';
    private static final char ZERO_WIDTH_JOINER = '\u200D';
    private static final char TEMPLATE_DELIMITER = '`';
    private static final char PRIVATE_NAME_START = '#';

    private static final int HEX_RADIX = 16;
    private static final int DECIMAL_RADIX = 10;
    private static final int OCTAL_RADIX = 8;
    private static final int BINARY_RADIX = 2;
    private static final int UNICODE_ESCAPE_DIGITS = 4;
    private static final int HEX_ESCAPE_DIGITS = 2;
    /**
     * The longest legacy octal escape: three digits when the first is at most {@value #LARGEST_THREE_DIGIT_OCTAL_START}, two otherwise.
     */
    private static final int LONGEST_OCTAL_ESCAPE = 3;
    private static final char LARGEST_THREE_DIGIT_OCTAL_START = '3';
    /**
     * The value of a character that is no digit of a radix.
     */
    private static final int NO_DIGIT = -1;
    /**
     * The value of a Unicode escape that is not valid.
     */
    private static final int INVALID_ESCAPE = -1;
    private static final int ASCII_LIMIT = 128;

    /**
     * What an escape of a string or template holds.
     */
    private enum Escape {
        /**
         * An escape with a value, or a line continuation.
         */
        VALID,
        /**
         * A legacy octal escape, or {@code \8} or {@code \9}: a value in non-strict strings, none in templates.
         */
        LEGACY,
        /**
         * A hexadecimal or Unicode escape that is not complete.
         */
        INVALID
    }

    /**
     * Creates the error of a place in a text, with the line and column of the place.
     *
     * @param source    the text
     * @param offset    the place
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptSyntaxException} instance
     */
    static @NotNull ScriptSyntaxException createError(@NotNull String source, int offset, @NotNull String message,
                                                      @Nullable Object @NotNull ... arguments) {
        int line = 1;
        int lineStart = 0;
        int end = Math.min(offset, source.length());

        for (int index = 0; index < end; index++) {
            char character = source.charAt(index);

            if (character == CARRIAGE_RETURN && index + 1 < source.length() && source.charAt(index + 1) == LINE_FEED) {
                continue;
            }

            if (ScriptSyntaxUtils.isLineTerminator(character)) {
                line++;
                lineStart = index + 1;
            }
        }

        return new ScriptSyntaxException(Exceptions.format(message, arguments), offset, line, offset - lineStart + 1);
    }

    static boolean isWhitespace(char character) {
        return character == ' ' || character == '\t' || character == LINE_TABULATION || character == '\f' || character == NO_BREAK_SPACE ||
               character == BYTE_ORDER_MARK || Character.getType(character) == Character.SPACE_SEPARATOR;
    }

    static boolean isIdentifierStart(int codePoint) {
        return codePoint == '$' || codePoint == '_' || Character.isUnicodeIdentifierStart(codePoint);
    }

    static boolean isIdentifierPart(int codePoint) {
        return codePoint == '$' || codePoint == ZERO_WIDTH_NON_JOINER || codePoint == ZERO_WIDTH_JOINER ||
               Character.isUnicodeIdentifierPart(codePoint) && !Character.isIdentifierIgnorable(codePoint);
    }

    private static boolean isDecimalDigit(char character) {
        return character >= '0' && character <= '9';
    }

    /**
     * @return the value of an ASCII digit of a radix, or {@value #NO_DIGIT}
     */
    private static int readDigit(char character, int radix) {
        return character < ASCII_LIMIT ? Character.digit(character, radix) : NO_DIGIT;
    }


    private final @NotNull String source;
    private final int length;

    private final @NotNull TreeMap<Integer, ScriptComment> comments;

    private int position;
    private int line;
    private int lineStart;
    private boolean tokenRead;
    /**
     * The offset after the escape that the last {@link #readEscape} or {@link #readUnicodeEscape} read.
     */
    private int escapeEnd;

    ScriptTokenizer(@NotNull String source) {
        this.source = source;
        this.length = source.length();

        this.comments = new TreeMap<>();

        this.position  = 0;
        this.line      = 1;
        this.lineStart = 0;
        this.tokenRead = false;
        this.escapeEnd = 0;
    }

    /**
     * @return the comments read so far, in source order
     */
    @NotNull List<ScriptComment> getComments() {
        return new ArrayList<>(this.comments.values());
    }


    /**
     * Reads the next token after the comments and whitespace before it.
     *
     * @return the token, {@link ScriptTokenKind#END} at the end of the text
     * @throws ScriptSyntaxException if the text holds no valid token there
     */
    @NotNull ScriptToken next() throws ScriptSyntaxException {
        boolean lineBreak = this.skipTrivia();
        int start = this.position;
        int column = start - this.lineStart + 1;

        this.tokenRead = true;

        if (start >= this.length) {
            return new ScriptToken(ScriptTokenKind.END, start, start, this.line, column, lineBreak, "", "", false, false);
        }

        char character = this.source.charAt(start);

        if (character == BACKSLASH || isIdentifierStart(this.source.codePointAt(start))) {
            return this.scanName(ScriptTokenKind.NAME, start, start, column, lineBreak);
        }

        if (character == PRIVATE_NAME_START) {
            return this.scanName(ScriptTokenKind.PRIVATE_NAME, start, start + 1, column, lineBreak);
        }

        if (isDecimalDigit(character) || character == '.' && start + 1 < this.length && isDecimalDigit(this.source.charAt(start + 1))) {
            return this.scanNumber(start, column, lineBreak);
        }

        if (character == '"' || character == '\'') {
            return this.scanString(start, column, lineBreak);
        }

        if (character == TEMPLATE_DELIMITER) {
            return this.scanTemplate(start, this.line, column, lineBreak);
        }

        return this.scanPunctuator(start, column, lineBreak);
    }

    /**
     * Reads a {@code /} or {@code /=} punctuator again as a regular expression.
     *
     * @param token the punctuator, the last token read
     * @return the regular expression
     * @throws ScriptSyntaxException if the regular expression is not terminated on its line or has flags that are not valid
     */
    @NotNull ScriptToken rescanRegExp(@NotNull ScriptToken token) throws ScriptSyntaxException {
        int start = token.getStart();
        int index = start + 1;
        boolean characterClass = false;

        this.restore(token);

        while (true) {
            if (index >= this.length || ScriptSyntaxUtils.isLineTerminator(this.source.charAt(index))) {
                throw createError(this.source, start, "Invalid regular expression: missing /");
            }

            char character = this.source.charAt(index);

            if (character == BACKSLASH) {
                index++;

                if (index >= this.length || ScriptSyntaxUtils.isLineTerminator(this.source.charAt(index))) {
                    throw createError(this.source, start, "Invalid regular expression: missing /");
                }
            } else if (character == '[') {
                characterClass = true;
            } else if (character == ']') {
                characterClass = false;
            } else if (character == '/' && !characterClass) {
                index++;
                break;
            }

            index++;
        }

        int patternEnd = index - 1;
        int flagsStart = index;

        while (index < this.length) {
            int codePoint = this.source.codePointAt(index);

            if (codePoint == BACKSLASH) {
                throw createError(this.source, index, "Invalid regular expression flags");
            }

            if (!isIdentifierPart(codePoint)) {
                break;
            }

            index += Character.charCount(codePoint);
        }

        String flags = this.source.substring(flagsStart, index);

        for (int flagIndex = 0; flagIndex < flags.length(); flagIndex++) {
            char flag = flags.charAt(flagIndex);

            if (REGEXP_FLAGS.indexOf(flag) < 0 || flags.indexOf(flag) != flagIndex) {
                throw createError(this.source, flagsStart + flagIndex, "Invalid regular expression flags");
            }
        }

        if (flags.indexOf(UNICODE_FLAG) >= 0 && flags.indexOf(UNICODE_SETS_FLAG) >= 0) {
            throw createError(this.source, flagsStart, "Invalid regular expression flags");
        }

        this.position = index;

        return new ScriptToken(ScriptTokenKind.REGEXP, start, index, token.getLine(), token.getColumn(), token.hasLineBreakBefore(),
                               this.source.substring(start, index), this.source.substring(start + 1, patternEnd), false, false);
    }

    /**
     * Reads a <code>}</code> punctuator again as the continuation of a template after a substitution.
     *
     * @param token the punctuator, the last token read
     * @return the template part from <code>}</code> to the next <code>${</code> or the closing {@code `}
     * @throws ScriptSyntaxException if the template is not terminated
     */
    @NotNull ScriptToken rescanTemplate(@NotNull ScriptToken token) throws ScriptSyntaxException {
        this.restore(token);

        return this.scanTemplate(token.getStart(), token.getLine(), token.getColumn(), token.hasLineBreakBefore());
    }

    /**
     * Goes back to the start of a token that is read again, and forgets the comments after it.
     */
    private void restore(@NotNull ScriptToken token) {
        this.position  = token.getStart();
        this.line      = token.getLine();
        this.lineStart = token.getStart() - token.getColumn() + 1;

        this.comments.tailMap(token.getStart(), true).clear();
    }

    /**
     * Skips the whitespace, line breaks and comments before a token and records the comments.
     *
     * @return {@code true} if a line break, also one inside a comment, was skipped, {@code false} otherwise
     */
    private boolean skipTrivia() throws ScriptSyntaxException {
        boolean lineBreak = false;

        if (this.position == 0 && this.source.startsWith(HASHBANG)) {
            this.skipLineComment(ScriptComment.Kind.HASHBANG);
        }

        while (this.position < this.length) {
            char character = this.source.charAt(this.position);

            if (ScriptSyntaxUtils.isLineTerminator(character)) {
                this.skipLineTerminator();
                lineBreak = true;
            } else if (isWhitespace(character)) {
                this.position++;
            } else if (character == '/' && this.source.startsWith("//", this.position)) {
                this.skipLineComment(ScriptComment.Kind.LINE);
            } else if (character == '/' && this.source.startsWith("/*", this.position)) {
                lineBreak |= this.skipBlockComment();
            } else if (this.source.startsWith(HTML_OPEN_COMMENT, this.position) ||
                       this.source.startsWith(HTML_CLOSE_COMMENT, this.position) && (lineBreak || !this.tokenRead)) {
                this.skipLineComment(ScriptComment.Kind.HTML);
            } else {
                break;
            }
        }

        return lineBreak;
    }

    private void skipLineTerminator() {
        char character = this.source.charAt(this.position);

        this.position++;

        if (character == CARRIAGE_RETURN && this.position < this.length && this.source.charAt(this.position) == LINE_FEED) {
            this.position++;
        }

        this.startLine(this.position);
    }

    private void startLine(int lineStart) {
        this.line++;
        this.lineStart = lineStart;
    }

    private void skipLineComment(@NotNull ScriptComment.Kind kind) {
        int start = this.position;
        int column = start - this.lineStart + 1;

        while (this.position < this.length && !ScriptSyntaxUtils.isLineTerminator(this.source.charAt(this.position))) {
            this.position++;
        }

        this.comments.put(start, new ScriptComment(kind, start, this.position, this.line, column, false));
    }

    /**
     * @return {@code true} if the comment holds a line break, {@code false} otherwise
     */
    private boolean skipBlockComment() throws ScriptSyntaxException {
        int start = this.position;
        int line = this.line;
        int column = start - this.lineStart + 1;
        int end = this.source.indexOf("*/", start + 2);
        boolean lineBreak = false;

        if (end < 0) {
            throw createError(this.source, start, "Unterminated comment");
        }

        this.position = start + 2;

        while (this.position < end) {
            if (ScriptSyntaxUtils.isLineTerminator(this.source.charAt(this.position))) {
                this.skipLineTerminator();
                lineBreak = true;
            } else {
                this.position++;
            }
        }

        this.position = end + 2;
        this.comments.put(start, new ScriptComment(ScriptComment.Kind.BLOCK, start, this.position, line, column, lineBreak));

        return lineBreak;
    }

    /**
     * Reads a name or a private name, with its Unicode escapes.
     *
     * @param nameStart the offset of the name's first character, after {@code #} for a private name
     */
    private @NotNull ScriptToken scanName(@NotNull ScriptTokenKind kind, int start, int nameStart, int column, boolean lineBreak) throws ScriptSyntaxException {
        StringBuilder name = new StringBuilder();
        boolean escaped = false;
        int index = nameStart;

        while (index < this.length) {
            boolean first = index == nameStart;
            int codePoint = this.source.codePointAt(index);
            int next;

            if (codePoint == BACKSLASH) {
                if (index + 1 >= this.length || this.source.charAt(index + 1) != 'u') {
                    throw createError(this.source, index, "Invalid or unexpected token");
                }

                codePoint = this.readUnicodeEscape(index + 2);

                if (codePoint == INVALID_ESCAPE || !(first ? isIdentifierStart(codePoint) : isIdentifierPart(codePoint))) {
                    throw createError(this.source, index, "Invalid Unicode escape sequence");
                }

                next    = this.escapeEnd;
                escaped = true;
            } else if (first ? isIdentifierStart(codePoint) : isIdentifierPart(codePoint)) {
                next = index + Character.charCount(codePoint);
            } else {
                break;
            }

            name.appendCodePoint(codePoint);
            index = next;
        }

        if (index == nameStart) {
            throw createError(this.source, start, "Invalid or unexpected token");
        }

        this.position = index;

        return new ScriptToken(kind, start, index, this.line, column, lineBreak, this.source.substring(start, index), name.toString(), escaped, false);
    }

    /**
     * Reads the code point of a Unicode escape, four hex digits or hex digits in braces, and sets {@link #escapeEnd}.
     *
     * @param index the offset after the {@code u} of the escape
     * @return the code point, or {@value #INVALID_ESCAPE} if the escape is not valid
     */
    private int readUnicodeEscape(int index) {
        if (index < this.length && this.source.charAt(index) == '{') {
            int value = 0;
            int digitIndex = index + 1;

            while (digitIndex < this.length && this.source.charAt(digitIndex) != '}') {
                int digit = readDigit(this.source.charAt(digitIndex), HEX_RADIX);

                if (digit == NO_DIGIT) {
                    return INVALID_ESCAPE;
                }

                value = value * HEX_RADIX + digit;

                if (value > Character.MAX_CODE_POINT) {
                    return INVALID_ESCAPE;
                }

                digitIndex++;
            }

            if (digitIndex >= this.length || digitIndex == index + 1) {
                return INVALID_ESCAPE;
            }

            this.escapeEnd = digitIndex + 1;

            return value;
        }

        int value = this.readHexDigits(index, UNICODE_ESCAPE_DIGITS);

        if (value != INVALID_ESCAPE) {
            this.escapeEnd = index + UNICODE_ESCAPE_DIGITS;
        }

        return value;
    }

    /**
     * @return the value of a number of hex digits, or {@value #INVALID_ESCAPE} if the text does not hold them
     */
    private int readHexDigits(int index, int count) {
        if (index + count > this.length) {
            return INVALID_ESCAPE;
        }

        int value = 0;

        for (int digitIndex = index; digitIndex < index + count; digitIndex++) {
            int digit = readDigit(this.source.charAt(digitIndex), HEX_RADIX);

            if (digit == NO_DIGIT) {
                return INVALID_ESCAPE;
            }

            value = value * HEX_RADIX + digit;
        }

        return value;
    }

    private @NotNull ScriptToken scanNumber(int start, int column, boolean lineBreak) throws ScriptSyntaxException {
        char first = this.source.charAt(start);
        char second = start + 1 < this.length ? this.source.charAt(start + 1) : 0;
        int radix = switch (second) {
            case 'x', 'X' -> HEX_RADIX;
            case 'o', 'O' -> OCTAL_RADIX;
            case 'b', 'B' -> BINARY_RADIX;
            default -> DECIMAL_RADIX;
        };
        boolean legacy = false;
        boolean bigint = false;
        int index;

        if (first == '0' && radix != DECIMAL_RADIX) {
            index = this.scanDigits(start + 2, radix);

            if (index == start + 2) {
                throw createError(this.source, index, "Invalid or unexpected token");
            }

            if (index < this.length && this.source.charAt(index) == 'n') {
                bigint = true;
                index++;
            }
        } else if (first == '0' && isDecimalDigit(second)) {
            boolean octal = true;

            legacy = true;
            index  = start + 1;

            while (index < this.length && isDecimalDigit(this.source.charAt(index))) {
                octal &= readDigit(this.source.charAt(index), OCTAL_RADIX) != NO_DIGIT;
                index++;
            }

            if (index < this.length && this.source.charAt(index) == '_') {
                throw createError(this.source, index, "Numeric separators are not allowed here");
            }

            if (!octal) {
                index = this.scanFraction(index);
            }
        } else {
            if (first == '0') {
                index = start + 1;

                if (index < this.length && this.source.charAt(index) == '_') {
                    throw createError(this.source, index, "Numeric separators are not allowed here");
                }
            } else {
                index = first == '.' ? start : this.scanDigits(start, DECIMAL_RADIX);
            }

            int integerEnd = index;

            index = this.scanFraction(index);

            if (index == integerEnd && index < this.length && this.source.charAt(index) == 'n') {
                bigint = true;
                index++;
            }
        }

        if (index < this.length) {
            int codePoint = this.source.codePointAt(index);

            if (codePoint == BACKSLASH || isIdentifierStart(codePoint) || isDecimalDigit(this.source.charAt(index))) {
                throw createError(this.source, index, "Invalid or unexpected token");
            }
        }

        String text = this.source.substring(start, index);

        this.position = index;

        return new ScriptToken(bigint ? ScriptTokenKind.BIGINT : ScriptTokenKind.NUMBER, start, index, this.line, column, lineBreak, text, text,
                               false, legacy);
    }

    /**
     * Reads the fraction and the exponent of a decimal number, if it has them.
     *
     * @param index the offset after the integer part
     * @return the offset after the number
     */
    private int scanFraction(int index) throws ScriptSyntaxException {
        int end = index;

        if (end < this.length && this.source.charAt(end) == '.') {
            end++;

            if (end < this.length && this.source.charAt(end) == '_') {
                throw createError(this.source, end, "Numeric separators are not allowed here");
            }

            end = this.scanDigits(end, DECIMAL_RADIX);
        }

        if (end < this.length && (this.source.charAt(end) == 'e' || this.source.charAt(end) == 'E')) {
            end++;

            if (end < this.length && (this.source.charAt(end) == '+' || this.source.charAt(end) == '-')) {
                end++;
            }

            int digitsStart = end;

            end = this.scanDigits(end, DECIMAL_RADIX);

            if (end == digitsStart) {
                throw createError(this.source, end, "Invalid or unexpected token");
            }
        }

        return end;
    }

    /**
     * Reads the digits of a radix with numeric separators between them.
     *
     * @return the offset after the digits
     */
    private int scanDigits(int index, int radix) throws ScriptSyntaxException {
        int end = index;
        boolean separator = false;

        while (end < this.length) {
            char character = this.source.charAt(end);

            if (character == '_') {
                if (end == index || separator) {
                    throw createError(this.source, end, "Numeric separators are not allowed here");
                }

                separator = true;
            } else if (readDigit(character, radix) != NO_DIGIT) {
                separator = false;
            } else {
                break;
            }

            end++;
        }

        if (separator) {
            throw createError(this.source, end - 1, "Numeric separators are not allowed here");
        }

        return end;
    }

    private @NotNull ScriptToken scanString(int start, int column, boolean lineBreak) throws ScriptSyntaxException {
        char quote = this.source.charAt(start);
        int line = this.line;
        StringBuilder value = new StringBuilder();
        boolean legacy = false;
        int index = start + 1;

        while (true) {
            if (index >= this.length) {
                throw createError(this.source, start, "Unterminated string literal");
            }

            char character = this.source.charAt(index);

            if (character == quote) {
                index++;
                break;
            }

            if (character == LINE_FEED || character == CARRIAGE_RETURN) {
                throw createError(this.source, start, "Unterminated string literal");
            }

            if (character == BACKSLASH) {
                if (index + 1 >= this.length) {
                    throw createError(this.source, start, "Unterminated string literal");
                }

                Escape escape = this.readEscape(index, value);

                if (escape == Escape.INVALID) {
                    throw createError(this.source, index, this.source.charAt(index + 1) == 'x'
                                                          ? "Invalid hexadecimal escape sequence"
                                                          : "Invalid Unicode escape sequence");
                }

                legacy |= escape == Escape.LEGACY;
                index = this.escapeEnd;
            } else {
                value.append(character);
                index++;
            }
        }

        this.position = index;

        return new ScriptToken(ScriptTokenKind.STRING, start, index, line, column, lineBreak, this.source.substring(start, index), value.toString(),
                               false, legacy);
    }

    /**
     * Reads a template part from its {@code `} or <code>}</code> to the next <code>${</code> or {@code `}.
     */
    private @NotNull ScriptToken scanTemplate(int start, int line, int column, boolean lineBreak) throws ScriptSyntaxException {
        StringBuilder cooked = new StringBuilder();
        boolean valid = true;
        int index = start + 1;

        while (true) {
            if (index >= this.length) {
                throw createError(this.source, start, "Unterminated template literal");
            }

            char character = this.source.charAt(index);

            if (character == TEMPLATE_DELIMITER) {
                index++;
                break;
            }

            if (this.source.startsWith(SUBSTITUTION_START, index)) {
                index += SUBSTITUTION_START.length();
                break;
            }

            if (character == BACKSLASH) {
                if (index + 1 >= this.length) {
                    throw createError(this.source, start, "Unterminated template literal");
                }

                valid &= this.readEscape(index, cooked) == Escape.VALID;
                index = this.escapeEnd;
            } else if (character == CARRIAGE_RETURN) {
                cooked.append(LINE_FEED);
                index++;

                if (index < this.length && this.source.charAt(index) == LINE_FEED) {
                    index++;
                }

                this.startLine(index);
            } else if (ScriptSyntaxUtils.isLineTerminator(character)) {
                cooked.append(character);
                index++;
                this.startLine(index);
            } else {
                cooked.append(character);
                index++;
            }
        }

        this.position = index;

        return new ScriptToken(ScriptTokenKind.TEMPLATE, start, index, line, column, lineBreak, this.source.substring(start, index),
                               valid ? cooked.toString() : null, false, false);
    }

    /**
     * Reads an escape of a string or a template, adds its value and sets {@link #escapeEnd}; a line continuation adds nothing and starts a
     * line.
     *
     * @param index the offset of the backslash, which a character follows
     */
    private @NotNull Escape readEscape(int index, @NotNull StringBuilder value) {
        int next = index + 1;
        char character = this.source.charAt(next);

        this.escapeEnd = next + 1;

        switch (character) {
            case 'b' -> value.append('\b');
            case 'f' -> value.append('\f');
            case 'n' -> value.append(LINE_FEED);
            case 'r' -> value.append(CARRIAGE_RETURN);
            case 't' -> value.append('\t');
            case 'v' -> value.append(LINE_TABULATION);
            case CARRIAGE_RETURN, LINE_FEED, LINE_SEPARATOR, PARAGRAPH_SEPARATOR -> {
                int end = next + 1;

                if (character == CARRIAGE_RETURN && end < this.length && this.source.charAt(end) == LINE_FEED) {
                    end++;
                }

                this.startLine(end);
                this.escapeEnd = end;
            }
            case 'x' -> {
                int code = this.readHexDigits(next + 1, HEX_ESCAPE_DIGITS);

                if (code == INVALID_ESCAPE) {
                    return Escape.INVALID;
                }

                value.append((char) code);
                this.escapeEnd = next + 1 + HEX_ESCAPE_DIGITS;
            }
            case 'u' -> {
                int codePoint = this.readUnicodeEscape(next + 1);

                if (codePoint == INVALID_ESCAPE) {
                    this.escapeEnd = next + 1;

                    return Escape.INVALID;
                }

                value.appendCodePoint(codePoint);
            }
            case '8', '9' -> {
                value.append(character);

                return Escape.LEGACY;
            }
            default -> {
                if (character == '0' && (next + 1 >= this.length || !isDecimalDigit(this.source.charAt(next + 1)))) {
                    value.append('\0');
                } else if (readDigit(character, OCTAL_RADIX) != NO_DIGIT) {
                    int code = 0;
                    int end = next;
                    int longest = character <= LARGEST_THREE_DIGIT_OCTAL_START ? LONGEST_OCTAL_ESCAPE : LONGEST_OCTAL_ESCAPE - 1;

                    while (end < this.length && end - next < longest && readDigit(this.source.charAt(end), OCTAL_RADIX) != NO_DIGIT) {
                        code = code * OCTAL_RADIX + readDigit(this.source.charAt(end), OCTAL_RADIX);
                        end++;
                    }

                    value.append((char) code);
                    this.escapeEnd = end;

                    return Escape.LEGACY;
                } else {
                    int codePoint = this.source.codePointAt(next);

                    value.appendCodePoint(codePoint);
                    this.escapeEnd = next + Character.charCount(codePoint);
                }
            }
        }

        return Escape.VALID;
    }

    private @NotNull ScriptToken scanPunctuator(int start, int column, boolean lineBreak) throws ScriptSyntaxException {
        for (int size = Math.min(LONGEST_PUNCTUATOR, this.length - start); size > 0; size--) {
            String candidate = this.source.substring(start, start + size);

            if (!ScriptSyntaxUtils.PUNCTUATORS.contains(candidate)) {
                continue;
            }

            // "?." before a digit is "?" and a number: a ?.5 : b.
            if (candidate.equals(OPTIONAL_CHAINING) && start + 2 < this.length && isDecimalDigit(this.source.charAt(start + 2))) {
                continue;
            }

            this.position = start + size;

            return new ScriptToken(ScriptTokenKind.PUNCTUATOR, start, this.position, this.line, column, lineBreak, candidate, candidate, false, false);
        }

        throw createError(this.source, start, "Invalid or unexpected token");
    }
}
