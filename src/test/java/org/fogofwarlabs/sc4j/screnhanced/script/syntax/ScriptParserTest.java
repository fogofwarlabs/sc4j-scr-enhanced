package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptProjectUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Tests the syntax trees and errors of {@link ScriptParser} and its agreement with the compiler of the script host on which texts are scripts.
 */
final class ScriptParserTest {
    private static final long SEED = 7;

    private static final @NotNull String PRELUDE_FOLDER = "/org/fogofwarlabs/sc4j/screnhanced/script/prelude/";
    private static final @NotNull List<String> PRELUDE_FILES = List.of(
            "bootstrap.js", "buttons.js", "command-card.js", "game.js", "hooks.js", "local.js", "presentation.js", "render.js", "sync.js", "types.js",
            "values.js"
    );
    private static final @NotNull String TYPE_SCRIPT_FOLDER = "/org/fogofwarlabs/sc4j/screnhanced/script/runtime/typescript/script/";
    private static final @NotNull List<String> TYPE_SCRIPT_FILES = List.of("main.js", "shapes.js", "util.js");

    /**
     * Scripts of every construct, which the parser and the compiler of the script host both accept.
     */
    private static final @NotNull List<String> VALID_SOURCES = List.of(
            "var a = 1, b; let c = 2; const d = 3;",
            "let [a, , ...b] = c; const {d, e: [f = 1], ...g} = h;",
            "function f(a, b = a, ...c) { return [a, b, c]; }",
            "function* g() { yield; yield 1; yield* g(); const x = yield; }",
            "async function f() { await f(); for await (const x of y) {} }",
            "const f = async (a) => await a, g = async a => a, h = async () => {};",
            "const f = (a, {b}, [c] = [], ...d) => a + b;",
            "x = a => b => c;",
            "class A extends B { #x = 1; static y = 2; z; constructor() { super(); } get v() { return this.#x; } set v(value) { this.#x = value; } " +
            "static #m() {} *gen() {} async am() {} async *ag() {} [k]() {} 'quoted'() {} 1() {} static { this.y = 3; } has(o) { return #x in o; } }",
            "class A { static async *m() {} get() {} set() {} static() {} async() {} get static() {} }",
            "class A { 'constructor'() {} }",
            "x = class { #a; #b() { return this.#a; } static #c = 1; get #d() { return 1; } set #d(v) {} };",
            "x = `a${b}c${`d${e}`}f`; tag`x${y}\\unicode`; String.raw`\\n`;",
            "x = {a, b: 1, [c]: 2, d() {}, get e() { return 1; }, set e(v) {}, async f() {}, *g() {}, async *h() {}, ...i, 'j': 1, 2: 3, " +
            "__proto__: null};",
            "x = {get: 1, set: 2, async: 3, static: 4, await: 5, yield: 6};",
            "x = a?.b?.[c]?.(d) ?? e; y = a?.b.c(d).e;",
            "a ||= b; a &&= b; a ??= b; a **= 2; a >>>= 1;",
            "x = 2 ** 3 ** 2; y = (-2) ** 2; z = a ** -b;",
            "x = 1_000_000 + 0xF_F.length + 0b1010 + 0o17 + 10n + 0xFFn;",
            "outer: for (const a of b) { inner: for (const c in d) { if (c) continue outer; else break inner; } }",
            "label: { break label; }",
            "for (;;) { break; } for (var i = 0, j; i < 1; i++) {} for (let i = 0; i < 1; i++) {} for (x of y) {} for (x.y in z) {}",
            "for ([a, b] of c) {} for ({a} of c) {} for (let [a] of c) {} for (var x in y) {} for (let in x) {}",
            "do x(); while (y) z();",
            "while (a) a--; do ; while (b)",
            "switch (a) { case 1: let b; break; default: { } case 2: }",
            "try { a(); } catch { b(); } finally { c(); } try {} catch ({message}) {}",
            "if (a) b(); else if (c) d(); else { e(); }",
            "x = a ? b : c ? d : e; y = a ? (b, c) : d;",
            "x = typeof a === 'b' && !c || void 0, delete a.b, delete a[b];",
            "x = a++ + ++b - c-- - --d;",
            "x = /ab+c/gi.test(s) ? /[/]/ : /=/;",
            "x = a / b / c; y = a /= 2;",
            "x = new A; y = new A.B(1); z = new (f())(); w = new new A()(); v = new A.B.C;",
            "function f() { return new.target; }",
            "x = import('m'); y = import('m', {with: {}});",
            "debugger; ;;",
            "with (a) { b(); }",
            "x = 'use strict'; function f() { 'a'; 'use strict'; }",
            "function f(a, a) {} var a; var a; function g() {} function g() {}",
            "{ function a() {} function a() {} }",
            "if (a) function b() {}",
            "l: function f() {}",
            "let\nx = 1",
            "var let = 1; let\n= 2;",
            "yield = 1; await = 2; async = 3; let of; for (async of => {}; ;) break;",
            "var \\u0061bc = 1; abc;",
            "x = {a = 1} = {}; [{b = 2}] = [{}]; ({c = 3}) => c;",
            "x = async\n(a);",
            "a\n++b",
            "a = b\n(c)",
            "#!/usr/bin/env sc4j\nx = 1; <!-- html comment\n--> close\n",
            "x = a => ({a}); y = () => {}; z = (a, b) => { return; };",
            "(function () { 'use strict'; return this; })();",
            "x = function f() { f; }; y = class C { m() { C; } };",
            "function f() { return arguments.length; }",
            "x = 'a\\\nb'; y = '\u2028';",
            "x = a\n?.b;",
            "x = a ?.5 : b;",
            "x = { async *[Symbol.iterator]() {} };",
            "async function f() { x = async () => await 1; }",
            "function* g() { x = function* () { yield* g(); }; }",
            "x = (a, b) => a; y = (a = (b, c)) => a;",
            "class A { static { var x; let y; } }",
            "class A extends (B, C) {}",
            "class A { 'prototype'() {} static constructor() {} }",
            "x = `${a}`; y = ``;",
            "a = b ? c : d ? e : f;",
            "if (a) ; else ;",
            "x = /=/g; x /= 2;",
            "x = y / z / w\n/ v;",
            "{} /x/g",
            "x = function () {} / 2;",
            "x = new a?.b; y = new a.b?.c;",
            "x = { set a(...b) {} };",
            "x = { ...a } = b;",
            "async\nx => x;",
            "label: let\nx;",
            "[...(a)] = b; [...a.b] = c; ({...(a)} = b); ({...a.b} = c);",
            "for (let.x of y);",
            "async function f() { for await (async of []); }",
            "class A { #a; m() { delete this?.#a; } }",
            "function f([a]) { let a; }"
    );

    /**
     * Texts that are not scripts, which the parser and the compiler of the script host both refuse.
     */
    private static final @NotNull List<String> INVALID_SOURCES = List.of(
            "let a = ;",
            "a\nb c",
            "x = (a, b) = c;",
            "a ?? b || c;",
            "a || b ?? c;",
            "-a ** 2;",
            "({a = 1});",
            "x = /a/gg;",
            "x = /a/;\nx = /b",
            "if (a) let [x] = b;",
            "while (a) const b = 1;",
            "return 1;",
            "break;",
            "continue;",
            "l: { continue l; }",
            "l: l: ;",
            "x\n=> 1;",
            "a?.b = 1;",
            "a?.b`c`;",
            "for (let x = 1 of y) {}",
            "for (let x, y of z) {}",
            "for (async of x) {}",
            "let let = 1;",
            "let a; let a;",
            "const a;",
            "const [a];",
            "var [a];",
            "'use strict'; with (a) {}",
            "'use strict'; var eval;",
            "'use strict'; arguments = 1;",
            "'use strict'; delete a;",
            "'use strict'; x = 017;",
            "'use strict'; x = '\\1';",
            "function f() { '\\1'; 'use strict'; }",
            "function f(a = 1) { 'use strict'; }",
            "'use strict'; function f(a, a) {}",
            "(a, a) => 1;",
            "'use strict'; var let;",
            "'use strict'; if (a) function b() {}",
            "while (a) function b() {}",
            "if (a) function* b() {}",
            "class A { constructor() {} constructor() {} }",
            "class A { get constructor() {} }",
            "class A { constructor = 1; }",
            "class A { static prototype() {} }",
            "class A { #constructor() {} }",
            "class A { #a; #a; }",
            "class A { m() { this.#x; } }",
            "x = this.#a;",
            "class A { #a; m() { delete this.#a; } }",
            "class A extends B { m() { super(); } }",
            "class A { constructor() { super(); } }",
            "function f() { super.x; }",
            "x = new.target;",
            "class A { x = arguments; }",
            "class A { static { await; } }",
            "class A { static { return; } }",
            "async function f() { var await; }",
            "async function f(a = await 1) {}",
            "function* g(a = yield) {}",
            "function* g() { var yield; }",
            "x = async (await) => 1;",
            "x = { get a(b) {} };",
            "x = { set a() {} };",
            "function f(...a,) {}",
            "function f(...a = []) {}",
            "x = (...a, b) => 1;",
            "x = [...a, b] = c;",
            "x = ({...a, b} = c);",
            "import x from 'm';",
            "export const a = 1;",
            "x = import.meta;",
            "new import('m');",
            "throw\nx;",
            "try {}",
            "switch (a) { default: default: }",
            "x = 1__0;",
            "x = 0b2;",
            "x = 'abc",
            "x = `abc",
            "/* abc",
            "x = { __proto__: 1, __proto__: 2 };",
            "x = { a: 1, b };\nx = { c = 1 };",
            "x = `\\01`;",
            "a\n=> b",
            "x = async x\n=> x;",
            "for (x of a, b) {}",
            "for (let of x) {}",
            "x = { async get a() {} };",
            "class A { async constructor() {} }",
            "class A { *constructor() {} }",
            "x = a ? b;",
            "x = (a)\n=> 1;",
            "({a}) = 1;",
            "([a]) = 1;",
            "x = 1 = 2;",
            "x++ = 1;",
            "++x++;",
            "x = { a: 1 } => 1;",
            "for (let let of x) {}",
            "try {} catch (e) { let e; }",
            "function f(a) { let a; }",
            "var a; let a;",
            "{ let a; { var a; } }",
            "'use strict'; { function a() {} function a() {} }",
            "{ async function a() {} function a() {} }",
            "try {} catch ([e]) { var e; }",
            "function eval() { 'use strict'; }",
            "({...{a}} = b);",
            "[...a = 1] = b;"
    );

    private static @Nullable ScriptRuntime scriptHost;

    /**
     * Closes the script host of the test class.
     */
    @AfterAll
    static synchronized void closeScriptHost() {
        if (scriptHost != null) {
            scriptHost.close();
            scriptHost = null;
        }
    }

    /**
     * Creates a script machine with the standard objects alone, on a script host that the test class opens once.
     */
    private static synchronized @NotNull ScriptMachine createMachine() throws IOException {
        ScriptRuntime host = scriptHost;

        if (host == null) {
            host       = ScriptRuntime.open(TestWorkUtils.getScope());
            scriptHost = host;
        }

        return host.createMachine(new ScriptMachineSettings.Builder(SEED).build());
    }

    /**
     * Describes a node and its children as nested text: a name, a literal, a quoted template part or an operator as itself, another node by
     * its kind, the children in parentheses, and a missing node as {@code -}.
     */
    private static @NotNull String describe(@Nullable SyntaxNode node) {
        if (node == null) {
            return "-";
        }

        String label = switch (node) {
            case IdentifierNode identifier -> identifier.getName();
            case PrivateNameNode name -> "#" + name.getName();
            case LiteralNode literal -> literal.getText();
            case TemplatePartNode part -> "'" + part.getRaw() + "'";
            case BinaryNode binary -> binary.getOperator();
            case AssignmentNode assignment -> assignment.getOperator();
            case UnaryNode unary -> unary.getOperator();
            case UpdateNode update -> (update.isPrefix() ? "pre" : "post") + update.getOperator();
            case KeywordNode keyword -> keyword.getKind().name().toLowerCase(Locale.ROOT);
            default -> node.getClass().getSimpleName().replace("Node", "");
        };
        List<SyntaxNode> children = node.getChildren();

        if (children.isEmpty()) {
            return label;
        }

        return label + children.stream().map(ScriptParserTest::describe).collect(Collectors.joining(" ", "(", ")"));
    }

    private static @NotNull String describeProgram(@NotNull String source) throws ScriptSyntaxException {
        return ScriptParser.parse(source).getProgram().getBody().stream().map(ScriptParserTest::describe).collect(Collectors.joining("; "));
    }

    private static @NotNull SyntaxNode parseExpression(@NotNull String source) throws ScriptSyntaxException {
        SyntaxNode statement = ScriptParser.parse(source).getProgram().getBody().getFirst();

        return ((ExpressionStatementNode) statement).getExpression();
    }

    private static @NotNull String describeExpression(@NotNull String source) throws ScriptSyntaxException {
        return describe(parseExpression(source));
    }

    private static void assertError(@NotNull String source, @NotNull String message, int line, int column) {
        ScriptSyntaxException error = Assertions.assertThrows(ScriptSyntaxException.class, () -> ScriptParser.parse(source), source);

        Assertions.assertEquals(message, error.getMessage(), source);
        Assertions.assertEquals(line, error.getLine(), source);
        Assertions.assertEquals(column, error.getColumn(), source);
    }

    private static @NotNull String readResource(@NotNull String path) throws IOException {
        try (InputStream input = ScriptParserTest.class.getResourceAsStream(path)) {
            Assertions.assertNotNull(input, path);

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void parse_should_give_operators_their_precedence_and_associativity() throws ScriptSyntaxException {
        Assertions.assertEquals("+(a *(b c))", describeExpression("a + b * c"));
        Assertions.assertEquals("-(-(a b) c)", describeExpression("a - b - c"));
        Assertions.assertEquals("**(a **(b c))", describeExpression("a ** b ** c"));
        Assertions.assertEquals("**(Parenthesized(-(a)) b)", describeExpression("(-a) ** b"));
        Assertions.assertEquals("||(a &&(b c))", describeExpression("a || b && c"));
        Assertions.assertEquals("??(??(a b) c)", describeExpression("a ?? b ?? c"));
        Assertions.assertEquals("??(a |(b c))", describeExpression("a ?? b | c"));
        Assertions.assertEquals("===(typeof(a) 'b')", describeExpression("typeof a === 'b'"));
        Assertions.assertEquals("Conditional(a b Conditional(c d e))", describeExpression("a ? b : c ? d : e"));
        Assertions.assertEquals("=(a =(b c))", describeExpression("a = b = c"));
        Assertions.assertEquals("Sequence(void(0) delete(Member(a b)))", describeExpression("void 0, delete a.b"));
        Assertions.assertEquals("+(post++(a) pre++(b))", describeExpression("a++ + ++b"));
        Assertions.assertEquals("instanceof(a Parenthesized(in(b c)))", describeExpression("a instanceof (b in c)"));
    }

    @Test
    void parse_should_read_logical_assignments_optional_chains_and_coalescing() throws ScriptSyntaxException {
        Assertions.assertEquals("||=(a b)", describeExpression("a ||= b"));
        Assertions.assertEquals("&&=(a b)", describeExpression("a &&= b"));
        Assertions.assertEquals("??=(a Member(b c))", describeExpression("a ??= b.c"));
        Assertions.assertEquals("Call(Member(Member(a b) c) d)", describeExpression("a?.b?.[c]?.(d)"));

        CallNode call = (CallNode) parseExpression("a?.b.c(d)");
        MemberNode member = (MemberNode) call.getCallee();

        Assertions.assertFalse(call.isOptional());
        Assertions.assertFalse(member.isOptional());
        Assertions.assertTrue(((MemberNode) member.getObject()).isOptional());
    }

    @Test
    void parse_should_read_functions_arrows_and_their_parameters() throws ScriptSyntaxException {
        Assertions.assertEquals("Function(x *(x 2))", describeExpression("x => x * 2"));
        Assertions.assertEquals("Function(a DefaultValue(b 1) Rest(c) Await(a))", describeExpression("async (a, b = 1, ...c) => await a"));
        Assertions.assertEquals("Function(Object(Property(a) Property(b DefaultValue(c 1))) Array(d) Block)",
                                describeExpression("({a, b: c = 1}, [d]) => {}"));
        Assertions.assertEquals("Call(async a b)", describeExpression("async(a, b)"));
        Assertions.assertEquals("Function(x Function(a Parenthesized(Object(Property(a)))))", describeExpression("x => a => ({a})"));
        Assertions.assertEquals("Function(f a Block(Return(a)))", describeProgram("function f(a) { return a; }"));

        FunctionNode generator = (FunctionNode) ScriptParser.parse("async function* g() {}").getProgram().getBody().getFirst();

        Assertions.assertTrue(generator.isAsync());
        Assertions.assertTrue(generator.isGenerator());
        Assertions.assertEquals(FunctionNode.Kind.DECLARATION, generator.getKind());
        Assertions.assertEquals("Function(g Block(ExpressionStatement(Yield(Call(g))) ExpressionStatement(Yield)))",
                                describeProgram("function* g() { yield* g(); yield; }"));
    }

    @Test
    void parse_should_read_patterns_of_declarations_and_assignments() throws ScriptSyntaxException {
        Assertions.assertEquals("Variable(Declarator(Array(a Object(Property(b))) c))", describeProgram("let [a, {b}] = c;"));
        Assertions.assertEquals("=(Array(a Rest(b)) c)", describeExpression("[a, , ...b] = c"));
        Assertions.assertEquals("Parenthesized(=(Object(Property(a) Property(b DefaultValue(Array(c) d)) Rest(e)) f))",
                                describeExpression("({a, b: [c] = d, ...e} = f)"));
        Assertions.assertEquals("=(Array(Member(a b) Member(c d)) e)", describeExpression("[a.b, c[d]] = e"));

        ArrayNode pattern = (ArrayNode) ((AssignmentNode) parseExpression("[a] = b")).getTarget();

        Assertions.assertTrue(pattern.isPattern());
    }

    @Test
    void parse_should_read_template_literals_and_tagged_templates() throws ScriptSyntaxException {
        Assertions.assertEquals("Template('a' b 'c' d 'e')", describeExpression("`a${b}c${d}e`"));
        Assertions.assertEquals("Template(tag 'x' y '')", describeExpression("tag`x${y}`"));
        Assertions.assertEquals("Template('' Template('' a '') '')", describeExpression("`${`${a}`}`"));

        TemplateNode template = (TemplateNode) parseExpression("tag`\\unicode\\n`");

        Assertions.assertNull(template.getParts().getFirst().getCooked());
        Assertions.assertEquals("\\unicode\\n", template.getParts().getFirst().getRaw());
        Assertions.assertEquals("a\nb", ((TemplateNode) parseExpression("`a\r\nb`")).getParts().getFirst().getCooked());
    }

    @Test
    void parse_should_read_classes_with_fields_private_names_accessors_and_static_blocks() throws ScriptSyntaxException {
        ClassNode classNode = (ClassNode) ScriptParser.parse("class A extends B { #x = 1; static y; get z() { return this.#x; } set z(v) {} " +
                                                             "static { } constructor() { super(); } [k]() {} static async *m() {} get() {} }")
                                                      .getProgram().getBody().getFirst();
        List<ClassMemberNode> members = classNode.getMembers();

        Assertions.assertEquals("A", describe(classNode.getName()));
        Assertions.assertEquals("B", describe(classNode.getSuperClass()));
        Assertions.assertEquals(List.of(ClassMemberNode.Kind.FIELD, ClassMemberNode.Kind.FIELD, ClassMemberNode.Kind.GETTER,
                                        ClassMemberNode.Kind.SETTER, ClassMemberNode.Kind.STATIC_BLOCK, ClassMemberNode.Kind.CONSTRUCTOR,
                                        ClassMemberNode.Kind.METHOD, ClassMemberNode.Kind.METHOD, ClassMemberNode.Kind.METHOD),
                                members.stream().map(ClassMemberNode::getKind).toList());
        Assertions.assertEquals(List.of(false, true, false, false, true, false, false, true, false),
                                members.stream().map(ClassMemberNode::isStatic).toList());
        Assertions.assertEquals("#x", describe(members.getFirst().getKey()));
        Assertions.assertTrue(members.get(6).isComputed());
        Assertions.assertEquals("get", describe(members.get(8).getKey()));
        Assertions.assertEquals("Function(Block(Return(Member(this #x))))", describe(members.get(2).getValue()));
        Assertions.assertTrue(((FunctionNode) members.get(7).getValue()).isAsync());
        Assertions.assertTrue(((FunctionNode) members.get(7).getValue()).isStrict());

        ClassNode privateIn = (ClassNode) ScriptParser.parse("class C { #x; static has(o) { return #x in o; } }").getProgram().getBody().getFirst();

        Assertions.assertEquals("Function(o Block(Return(in(#x o))))", describe(privateIn.getMembers().get(1).getValue()));
    }

    @Test
    void parse_should_read_statements_and_their_heads() throws ScriptSyntaxException {
        Assertions.assertEquals("ForIn(Variable(Declarator(Array(k v))) m Block)", describeProgram("for (const [k, v] of m) {}"));
        Assertions.assertEquals("For(Variable(Declarator(i 0)) <(i 1) post++(i) Block)", describeProgram("for (let i = 0; i < 1; i++) {}"));
        Assertions.assertEquals("For(Block)", describeProgram("for (;;) {}"));
        Assertions.assertEquals("Label(outer For(Block(Jump(outer))))", describeProgram("outer: for (;;) { continue outer; }"));
        Assertions.assertEquals("While(ExpressionStatement(Call(x)) y)", describeProgram("do x(); while (y)"));
        Assertions.assertEquals("Switch(a SwitchCase(1 Jump) SwitchCase(Block))", describeProgram("switch (a) { case 1: break; default: {} }"));
        Assertions.assertEquals("Try(Block Catch(e Block) Block)", describeProgram("try {} catch (e) {} finally {}"));
        Assertions.assertEquals("Try(Block Catch(Block))", describeProgram("try {} catch {}"));
        Assertions.assertEquals("If(a ExpressionStatement(b) ExpressionStatement(c))", describeProgram("if (a) b; else c;"));
        Assertions.assertEquals("With(a Block)", describeProgram("with (a) {}"));
        Assertions.assertEquals("Debugger; Empty", describeProgram("debugger; ;"));

        FunctionNode asyncFunction = (FunctionNode) ScriptParser.parse("async function f() { for await (x of y) {} }").getProgram().getBody().getFirst();
        ForInNode forAwait = (ForInNode) asyncFunction.getBody().getChildren().getFirst();

        Assertions.assertTrue(forAwait.isAwait());
        Assertions.assertTrue(forAwait.isOf());
    }

    @Test
    void parse_should_insert_semicolons_where_a_line_break_ends_a_statement() throws ScriptSyntaxException {
        Assertions.assertEquals("ExpressionStatement(a); ExpressionStatement(pre++(b))", describeProgram("a\n++b"));
        Assertions.assertEquals("ExpressionStatement(=(a Call(b c)))", describeProgram("a = b\n(c)"));
        Assertions.assertEquals("Variable(Declarator(a 1)); Variable(Declarator(b 2))", describeProgram("let a = 1\nlet b = 2"));
        Assertions.assertEquals("Function(f Block(Return ExpressionStatement(a)))", describeProgram("function f() { return\na }"));
        Assertions.assertEquals("While(ExpressionStatement(x) y); ExpressionStatement(z)", describeProgram("do x; while (y) z"));
        Assertions.assertEquals("Variable(Declarator(x 1))", describeProgram("let \n x = 1"));
        Assertions.assertEquals("If(a ExpressionStatement(let)); ExpressionStatement(=(x 1))", describeProgram("if (a) let \n x = 1"));
        Assertions.assertEquals("Variable(Declarator(a Template(b 't')))", describeProgram("var a = b\n`t`"));
        Assertions.assertEquals("ExpressionStatement(async); Function(f Block)", describeProgram("async\nfunction f() {}"));
        Assertions.assertEquals("ExpressionStatement(a); ExpressionStatement(b)", describeProgram("a\nb"));
        Assertions.assertEquals("Label(l For(Block(Jump ExpressionStatement(l))))", describeProgram("l: for (;;) { break\nl }"));
        Assertions.assertEquals("ExpressionStatement(=(x Member(a b)))", describeProgram("x = a\n.b"));
    }

    @Test
    void parse_should_read_a_slash_as_a_regular_expression_only_where_an_expression_starts() throws ScriptSyntaxException {
        Assertions.assertEquals("=(a /(/(b c) d))", describeExpression("a = b / c / d"));
        Assertions.assertEquals("=(a /(/b/ c))", describeExpression("a = /b/ / c"));
        Assertions.assertEquals("/(/(y z) g)", describeExpression("y\n/z/g"));
        Assertions.assertEquals("/(post++(a) 2)", describeExpression("a++ / 2"));
        Assertions.assertEquals("/(Parenthesized(a) 2)", describeExpression("(a) / 2"));
        Assertions.assertEquals("If(a ExpressionStatement(Call(Member(/b/ test) c)))", describeProgram("if (a) /b/.test(c)"));
        Assertions.assertEquals("Block; ExpressionStatement(/x/g)", describeProgram("{} /x/g"));
        Assertions.assertEquals("/(Parenthesized(Object) x)", describeExpression("({}) / x"));
        Assertions.assertEquals("=(x /(Function(Block) 2))", describeExpression("x = function () {} / 2"));
        Assertions.assertEquals("typeof(/x/)", describeExpression("typeof /x/"));
        Assertions.assertEquals("Conditional(a /b/ /c/)", describeExpression("a ? /b/ : /c/"));
        Assertions.assertEquals("=(re /=/)", describeExpression("re = /=/"));
        Assertions.assertEquals("/=(a 2)", describeExpression("a /= 2"));
        Assertions.assertEquals("Array(/[/]/)", describeExpression("[/[/]/]"));
        Assertions.assertEquals("Function(g Block(ExpressionStatement(Yield(/x/))))", describeProgram("function* g() { yield /x/ }"));
        Assertions.assertEquals("Function(f Block(ExpressionStatement(Await(/x/))))", describeProgram("async function f() { await /x/ }"));

        LiteralNode regExp = (LiteralNode) ((AssignmentNode) parseExpression("x = /a\\/b/dgimsuy")).getValue();

        Assertions.assertEquals(LiteralNode.Kind.REGEXP, regExp.getKind());
        Assertions.assertEquals("a\\/b", regExp.getValue());
        Assertions.assertEquals("dgimsuy", regExp.getFlags());
    }

    @Test
    void parse_should_keep_tokens_comments_and_positions() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("// head\nlet x = /a/g; /* tail */\n  f(`a${x}b`)");
        List<ScriptToken> tokens = tree.getTokens();
        SyntaxNode call = tree.getProgram().getBody().get(1);

        Assertions.assertEquals(List.of("let", "x", "=", "/a/g", ";", "f", "(", "`a${", "x", "}b`", ")"),
                                tokens.stream().map(ScriptToken::getText).toList());
        Assertions.assertEquals(ScriptTokenKind.REGEXP, tokens.get(3).getKind());
        Assertions.assertEquals(2, tree.getComments().size());
        Assertions.assertEquals(3, call.getLine());
        Assertions.assertEquals(3, call.getColumn());
        Assertions.assertEquals("f(`a${x}b`)", tree.getSource().substring(call.getStart(), call.getEnd()));
        Assertions.assertSame(tree.getProgram(), call.getParent());
    }

    @Test
    void parse_should_read_long_operator_chains_without_deep_recursion() throws ScriptSyntaxException {
        StringBuilder source = new StringBuilder("x = a");

        source.append(" + a".repeat(50_000));

        ScriptTree tree = ScriptParser.parse(source.toString());
        int[] count = {0};

        tree.getProgram().visit(node -> {
            count[0]++;

            return true;
        });

        Assertions.assertEquals(100_005, count[0]);
        Assertions.assertEquals(50_001, tree.getUndeclaredReferences().get("a").size());
    }

    @Test
    void parse_should_refuse_texts_that_are_not_scripts_with_the_place_of_the_error() {
        assertError("let a = ;", "Unexpected token ';'", 1, 9);
        assertError("a\n  b c", "Unexpected identifier 'c'", 2, 5);
        assertError("x = `a${b", "Unexpected end of input", 1, 10);
        assertError("'abc", "Unterminated string literal", 1, 1);
        assertError("/* a", "Unterminated comment", 1, 1);
        assertError("a ?? b || c", "Logical expressions and coalesce expressions cannot be mixed; wrap either in parentheses", 1, 8);
        assertError("'use strict'; with (a) {}", "Strict mode code may not include a with statement", 1, 15);
        assertError("function f() {\n  'use strict';\n  var eval;\n}", "Unexpected eval or arguments in strict mode", 3, 7);
        assertError("let a;\nlet a;", "Identifier 'a' has already been declared", 2, 5);
        assertError("break;", "Illegal break statement", 1, 1);
        assertError("class A { constructor() {} constructor() {} }", "A class may only have one constructor", 1, 28);
        assertError("class A { m() { this.#x; } }", "Private field '#x' must be declared in an enclosing class", 1, 22);
        assertError("-a ** 2", "Unary operator used immediately before exponentiation expression; parentheses must be used to disambiguate operator " +
                               "precedence", 1, 4);
        assertError("({a = 1})", "Invalid shorthand property initializer", 1, 5);
        assertError("x = /a/gg", "Invalid regular expression flags", 1, 9);
        assertError("x = /a\n/", "Invalid regular expression: missing /", 1, 5);
        assertError("if (a) let [x] = b;", "Lexical declaration cannot appear in a single-statement context", 1, 8);
        assertError("return 1", "Illegal return statement", 1, 1);
        assertError("a?.b = 1", "Invalid left-hand side in assignment", 1, 1);
        assertError("for (let x = 1 of y) {}", "for-of loop variable declaration may not have an initializer", 1, 10);
        assertError("x\n=> 1", "Unexpected token '=>'", 2, 1);
        assertError("function f() {\n  return 1 +;\n}", "Unexpected token ';'", 2, 13);
        assertError("throw\nx", "Illegal newline after throw", 2, 1);
        assertError("const a;", "Missing initializer in const declaration", 1, 8);
        assertError("import x from 'm'", "Cannot use import statement outside a module", 1, 1);
        assertError("x = éé @", "Invalid or unexpected token", 1, 8);
        assertError("label: label: ;", "Label 'label' has already been declared", 1, 8);
        assertError("l: { continue l; }", "Illegal continue statement: 'l' does not denote an iteration statement", 1, 15);
        assertError("x = { get a(b) {} }", "Getter must not have any formal parameters", 1, 12);
        assertError("async function f() { var await; }", "Unexpected reserved word 'await'", 1, 26);
    }

    @Test
    void parse_should_read_every_script_the_mod_ships(@TempDir @NotNull Path folder) throws IOException, ScriptSyntaxException {
        List<String> sources = new ArrayList<>();

        for (String fileName : PRELUDE_FILES) {
            sources.add(readResource(PRELUDE_FOLDER + fileName));
        }

        for (String fileName : TYPE_SCRIPT_FILES) {
            sources.add(readResource(TYPE_SCRIPT_FOLDER + fileName));
        }

        Path project = folder.resolve("project");

        ScriptProjectUtils.writeProject(LocalFolder.of(project));
        sources.add(Files.readString(project.resolve(ScriptProjectUtils.MAIN_FILE_NAME)));

        for (String source : sources) {
            ScriptTree tree = ScriptParser.parse(source);

            Assertions.assertFalse(tree.getTokens().isEmpty());
            Assertions.assertEquals(source.length(), tree.getProgram().getEnd());
        }
    }

    @Test
    void parse_should_accept_the_scripts_that_the_script_host_compiles() throws IOException, ScriptException {
        List<String> mismatches = new ArrayList<>();

        try (ScriptMachine machine = createMachine()) {
            for (String source : VALID_SOURCES) {
                ScriptSyntaxProblem hostError = machine.checkSyntax("valid.js", source);
                String parserError = null;

                try {
                    ScriptParser.parse(source);
                } catch (ScriptSyntaxException exception) {
                    parserError = exception.getLine() + ":" + exception.getColumn() + " " + exception.getMessage();
                }

                if (hostError != null || parserError != null) {
                    mismatches.add(source + " -> host " + (hostError == null ? "accepts" : hostError.getMessage()) + ", parser " +
                                   (parserError == null ? "accepts" : parserError));
                }
            }
        }

        Assertions.assertEquals(List.of(), mismatches);
    }

    @Test
    void parse_should_refuse_the_texts_that_the_script_host_refuses_on_the_same_line() throws IOException, ScriptException {
        List<String> mismatches = new ArrayList<>();

        try (ScriptMachine machine = createMachine()) {
            for (String source : INVALID_SOURCES) {
                ScriptSyntaxProblem hostError = machine.checkSyntax("invalid.js", source);
                ScriptSyntaxException parserError = null;

                try {
                    ScriptParser.parse(source);
                } catch (ScriptSyntaxException exception) {
                    parserError = exception;
                }

                if (hostError == null || parserError == null ||
                    hostError.getLine() != ScriptSyntaxProblem.NO_POSITION && hostError.getLine() != parserError.getLine()) {
                    mismatches.add(source + " -> host " + (hostError == null ? "accepts" : hostError.getLine() + " " + hostError.getMessage()) +
                                   ", parser " + (parserError == null ? "accepts" : parserError.getLine() + " " + parserError.getMessage()));
                }
            }
        }

        Assertions.assertEquals(List.of(), mismatches);
    }
}
