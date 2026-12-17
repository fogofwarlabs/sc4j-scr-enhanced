package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the tokens, comments and errors of {@link ScriptTokenizer}.
 */
final class ScriptTokenizerTest {
    private static @NotNull List<ScriptToken> tokenize(@NotNull String source) throws ScriptSyntaxException {
        ScriptTokenizer tokenizer = new ScriptTokenizer(source);
        List<ScriptToken> tokens = new ArrayList<>();

        while (true) {
            ScriptToken token = tokenizer.next();

            if (token.getKind() == ScriptTokenKind.END) {
                return tokens;
            }

            tokens.add(token);
        }
    }

    private static @NotNull ScriptToken tokenizeOne(@NotNull String source) throws ScriptSyntaxException {
        List<ScriptToken> tokens = tokenize(source);

        Assertions.assertEquals(1, tokens.size(), tokens.toString());

        return tokens.getFirst();
    }

    private static void assertError(@NotNull String source, @NotNull String message, int line, int column) {
        ScriptSyntaxException error = Assertions.assertThrows(ScriptSyntaxException.class, () -> tokenize(source), source);

        Assertions.assertEquals(message, error.getMessage(), source);
        Assertions.assertEquals(line, error.getLine(), source);
        Assertions.assertEquals(column, error.getColumn(), source);
    }

    @Test
    void next_should_read_tokens_with_their_kinds_and_positions() throws ScriptSyntaxException {
        List<ScriptToken> tokens = tokenize("let x = 1;\n  y >>>= 'z' ?? #p");

        Assertions.assertEquals(List.of("let", "x", "=", "1", ";", "y", ">>>=", "'z'", "??", "#p"),
                                tokens.stream().map(ScriptToken::getText).toList());
        Assertions.assertEquals(List.of(ScriptTokenKind.NAME, ScriptTokenKind.NAME, ScriptTokenKind.PUNCTUATOR, ScriptTokenKind.NUMBER,
                                        ScriptTokenKind.PUNCTUATOR, ScriptTokenKind.NAME, ScriptTokenKind.PUNCTUATOR, ScriptTokenKind.STRING,
                                        ScriptTokenKind.PUNCTUATOR, ScriptTokenKind.PRIVATE_NAME),
                                tokens.stream().map(ScriptToken::getKind).toList());

        ScriptToken y = tokens.get(5);

        Assertions.assertEquals(13, y.getStart());
        Assertions.assertEquals(14, y.getEnd());
        Assertions.assertEquals(2, y.getLine());
        Assertions.assertEquals(3, y.getColumn());
        Assertions.assertTrue(y.hasLineBreakBefore());
        Assertions.assertFalse(tokens.get(6).hasLineBreakBefore());
        Assertions.assertEquals("z", tokens.get(7).getValue());
        Assertions.assertEquals("p", tokens.get(9).getValue());
    }

    @Test
    void next_should_read_the_longest_punctuator_and_optional_chaining_only_before_a_name() throws ScriptSyntaxException {
        Assertions.assertEquals(List.of("a", "?.", "b", "?", ".5", ":", "c", "**=", "...", "=>", "&&=", "||=", "??="),
                                tokenize("a?.b?.5:c**=...=>&&=||=??=").stream().map(ScriptToken::getText).toList());
    }

    @Test
    void next_should_read_numbers_of_every_radix_with_separators_and_big_integers() throws ScriptSyntaxException {
        Assertions.assertEquals(ScriptTokenKind.NUMBER, tokenizeOne("1_000_000").getKind());
        Assertions.assertEquals(ScriptTokenKind.NUMBER, tokenizeOne("0x1F_FF").getKind());
        Assertions.assertEquals(ScriptTokenKind.NUMBER, tokenizeOne("0o17").getKind());
        Assertions.assertEquals(ScriptTokenKind.NUMBER, tokenizeOne("0b1010").getKind());
        Assertions.assertEquals(ScriptTokenKind.NUMBER, tokenizeOne(".5e-3").getKind());
        Assertions.assertEquals(ScriptTokenKind.NUMBER, tokenizeOne("1.5E+10").getKind());
        Assertions.assertEquals(ScriptTokenKind.BIGINT, tokenizeOne("10n").getKind());
        Assertions.assertEquals(ScriptTokenKind.BIGINT, tokenizeOne("0xFFn").getKind());
        Assertions.assertTrue(tokenizeOne("017").isLegacyOctal());
        Assertions.assertTrue(tokenizeOne("08.5").isLegacyOctal());
        Assertions.assertFalse(tokenizeOne("0.5").isLegacyOctal());
        Assertions.assertEquals(List.of("1.", ".", "toString"), tokenize("1..toString").stream().map(ScriptToken::getText).toList());
    }

    @Test
    void next_should_refuse_numbers_that_are_not_valid() {
        assertError("1__0", "Numeric separators are not allowed here", 1, 3);
        assertError("1_", "Numeric separators are not allowed here", 1, 2);
        assertError("0_1", "Numeric separators are not allowed here", 1, 2);
        assertError("1._5", "Numeric separators are not allowed here", 1, 3);
        assertError("0x", "Invalid or unexpected token", 1, 3);
        assertError("1e", "Invalid or unexpected token", 1, 3);
        assertError("3in x", "Invalid or unexpected token", 1, 2);
        assertError("1.5n", "Invalid or unexpected token", 1, 4);
        assertError("017n", "Invalid or unexpected token", 1, 4);
    }

    @Test
    void next_should_cook_string_escapes_and_mark_legacy_octal_escapes() throws ScriptSyntaxException {
        Assertions.assertEquals("a\nb\t\u000B\0", tokenizeOne("'a\\nb\\t\\v\\0'").getValue());
        Assertions.assertEquals("AB😀", tokenizeOne("\"\\x41\\u0042\\u{1F600}\"").getValue());
        Assertions.assertEquals("ab", tokenizeOne("'a\\\nb'").getValue());
        Assertions.assertEquals("q", tokenizeOne("'\\q'").getValue());
        Assertions.assertEquals("\u0001", tokenizeOne("'\\1'").getValue());
        Assertions.assertTrue(tokenizeOne("'\\1'").isLegacyOctal());
        Assertions.assertTrue(tokenizeOne("'\\8'").isLegacyOctal());
        Assertions.assertFalse(tokenizeOne("'\\0'").isLegacyOctal());
        Assertions.assertEquals("\u2028", tokenizeOne("'\u2028'").getValue());
    }

    @Test
    void next_should_refuse_strings_that_are_not_valid() {
        assertError("'abc", "Unterminated string literal", 1, 1);
        assertError("x = 'a\nb'", "Unterminated string literal", 1, 5);
        assertError("'\\x4'", "Invalid hexadecimal escape sequence", 1, 2);
        assertError("'\\u{110000}'", "Invalid Unicode escape sequence", 1, 2);
        assertError("`abc", "Unterminated template literal", 1, 1);
    }

    @Test
    void next_should_read_templates_with_cooked_values_and_lines() throws ScriptSyntaxException {
        List<ScriptToken> tokens = tokenize("`a\r\nb${");
        ScriptToken template = tokens.getFirst();

        Assertions.assertEquals("a\nb", template.getValue());
        Assertions.assertTrue(template.isTemplateStart());
        Assertions.assertFalse(template.isTemplateEnd());
        Assertions.assertNull(tokenizeOne("`\\unicode`").getValue());
        Assertions.assertNull(tokenizeOne("`\\01`").getValue());
        Assertions.assertEquals(2, tokenize("`a\nb` x").get(1).getLine());
    }

    @Test
    void next_should_read_names_with_unicode_escapes() throws ScriptSyntaxException {
        ScriptToken name = tokenizeOne("\\u0061b\\u{63}");

        Assertions.assertEquals("abc", name.getValue());
        Assertions.assertTrue(name.isEscaped());
        Assertions.assertFalse(name.isName("abc"));
        Assertions.assertEquals("été", tokenizeOne("été").getValue());
        Assertions.assertEquals("$_a\u200C", tokenizeOne("$_a\u200C").getValue());
        assertError("\\u0031a", "Invalid Unicode escape sequence", 1, 1);
        assertError("a\\x", "Invalid or unexpected token", 1, 2);
        assertError("@", "Invalid or unexpected token", 1, 1);
    }

    @Test
    void next_should_keep_comments_and_count_line_breaks_inside_them() throws ScriptSyntaxException {
        String source = "#!/usr/bin/env sc4j\n// line\na /* one\ntwo */ b <!-- html\n--> close\nc";
        ScriptTokenizer tokenizer = new ScriptTokenizer(source);
        List<ScriptToken> tokens = new ArrayList<>();

        for (ScriptToken token = tokenizer.next(); token.getKind() != ScriptTokenKind.END; token = tokenizer.next()) {
            tokens.add(token);
        }

        List<ScriptComment> comments = tokenizer.getComments();

        Assertions.assertEquals(List.of("a", "b", "c"), tokens.stream().map(ScriptToken::getText).toList());
        Assertions.assertEquals(List.of(ScriptComment.Kind.HASHBANG, ScriptComment.Kind.LINE, ScriptComment.Kind.BLOCK, ScriptComment.Kind.HTML,
                                        ScriptComment.Kind.HTML),
                                comments.stream().map(ScriptComment::getKind).toList());
        Assertions.assertTrue(tokens.get(1).hasLineBreakBefore());
        Assertions.assertEquals(4, tokens.get(1).getLine());
        Assertions.assertEquals(6, tokens.get(2).getLine());
        Assertions.assertTrue(comments.get(2).hasLineBreak());
        Assertions.assertEquals(3, comments.get(2).getLine());
        Assertions.assertEquals(3, comments.get(2).getColumn());
        Assertions.assertEquals(List.of("a", "--", ">", "b"), tokenize("a --> b").stream().map(ScriptToken::getText).toList());
        assertError("/* open", "Unterminated comment", 1, 1);
    }

    @Test
    void next_should_end_lines_at_every_line_terminator() throws ScriptSyntaxException {
        List<ScriptToken> tokens = tokenize("a\rb\r\nc\u2028d\u2029e");

        Assertions.assertEquals(List.of(1, 2, 3, 4, 5), tokens.stream().map(ScriptToken::getLine).toList());
        Assertions.assertEquals(List.of(1, 1, 1, 1, 1), tokens.stream().map(ScriptToken::getColumn).toList());
    }
}
