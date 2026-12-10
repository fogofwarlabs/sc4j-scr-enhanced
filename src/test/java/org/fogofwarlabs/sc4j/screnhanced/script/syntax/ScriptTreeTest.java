package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the scopes, bindings, references and refused redeclarations of {@link ScriptTree}.
 */
final class ScriptTreeTest {
    private static @NotNull Map<String, ScriptBinding.Kind> describeBindings(@NotNull ScriptScope scope) {
        Map<String, ScriptBinding.Kind> kinds = new LinkedHashMap<>();

        scope.getBindings().forEach((name, binding) -> kinds.put(name, binding.getKind()));

        return kinds;
    }

    /**
     * Finds the identifiers of the tree with the given name.
     *
     * @param tree the tree to search
     * @param name the name of the identifiers
     * @return the identifiers in source order
     */
    private static @NotNull List<IdentifierNode> findIdentifiers(@NotNull ScriptTree tree, @NotNull String name) {
        List<IdentifierNode> identifiers = new ArrayList<>();

        tree.getProgram().visit(node -> {
            if (node instanceof IdentifierNode identifier && identifier.getName().equals(name)) {
                identifiers.add(identifier);
            }

            return true;
        });

        return identifiers;
    }

    private static void assertRedeclaration(@NotNull String source, int column) {
        ScriptSyntaxException error = Assertions.assertThrows(ScriptSyntaxException.class, () -> ScriptParser.parse(source), source);

        Assertions.assertTrue(error.getMessage().endsWith("has already been declared"), source + ": " + error.getMessage());
        Assertions.assertEquals(column, error.getColumn(), source);
    }

    @Test
    void scopes_nest_the_program_functions_blocks_and_catch_clauses() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("var a; let b; function f(c) { var d; { let e; } try {} catch (g) { let h; } }");
        ScriptScope root = tree.getRootScope();
        ScriptScope function = root.getChildren().getFirst();
        List<ScriptScope> inner = function.getChildren();

        Assertions.assertEquals(Map.of("a", ScriptBinding.Kind.VAR, "b", ScriptBinding.Kind.LET, "f", ScriptBinding.Kind.FUNCTION),
                                describeBindings(root));
        Assertions.assertEquals(ScriptScope.Kind.FUNCTION, function.getKind());
        Assertions.assertEquals(Map.of("c", ScriptBinding.Kind.PARAMETER, "d", ScriptBinding.Kind.VAR), describeBindings(function));
        Assertions.assertEquals(List.of(ScriptScope.Kind.BLOCK, ScriptScope.Kind.BLOCK, ScriptScope.Kind.CATCH),
                                inner.stream().map(ScriptScope::getKind).toList());
        Assertions.assertEquals(Map.of("e", ScriptBinding.Kind.LET), describeBindings(inner.getFirst()));
        Assertions.assertEquals(Map.of("g", ScriptBinding.Kind.CATCH_PARAMETER), describeBindings(inner.get(2)));
        Assertions.assertEquals(Map.of("h", ScriptBinding.Kind.LET), describeBindings(inner.get(2).getChildren().getFirst()));
        Assertions.assertSame(function, tree.getScope(function.getOwner()));
        Assertions.assertSame(root, function.getParent());
        Assertions.assertSame(function, inner.getFirst().findVariableScope());
    }

    @Test
    void references_resolve_to_the_binding_of_the_nearest_scope() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("let x = 1; function f() { let x = 2; return x; } x; for (let x of y) { x; }");
        List<IdentifierNode> names = findIdentifiers(tree, "x");
        ScriptBinding outer = tree.findBinding(names.getFirst());
        ScriptBinding inner = tree.findBinding(names.get(1));
        ScriptBinding loop = tree.findBinding(names.get(4));

        Assertions.assertNotNull(outer);
        Assertions.assertNotNull(inner);
        Assertions.assertNotNull(loop);
        Assertions.assertNotSame(outer, inner);
        Assertions.assertSame(inner, tree.findBinding(names.get(2)));
        Assertions.assertSame(outer, tree.findBinding(names.get(3)));
        Assertions.assertSame(loop, tree.findBinding(names.get(5)));
        Assertions.assertEquals(List.of(names.get(3)), outer.getReferences());
        Assertions.assertEquals(List.of(names.getFirst()), outer.getDeclarations());
    }

    @Test
    void undeclared_references_name_the_globals_a_script_uses() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("game.units.find(u => u.alive); foo(bar, bar); label: for (;;) break label; ({baz: 1}).baz;");

        Assertions.assertEquals(List.of("game", "foo", "bar"), List.copyOf(tree.getUndeclaredReferences().keySet()));
        Assertions.assertEquals(2, tree.getUndeclaredReferences().get("bar").size());
        Assertions.assertNull(tree.findBinding(findIdentifiers(tree, "units").getFirst()));
        Assertions.assertEquals(IdentifierNode.Role.PROPERTY, findIdentifiers(tree, "units").getFirst().getRole());
        Assertions.assertEquals(IdentifierNode.Role.LABEL, findIdentifiers(tree, "label").getFirst().getRole());
    }

    @Test
    void parameters_that_are_not_plain_names_give_the_body_its_own_scope() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("function f(a = 1, {b}) { var a, c; let d, b; }");
        ScriptScope function = tree.getRootScope().getChildren().getFirst();
        ScriptScope body = function.getChildren().getFirst();
        ScriptBinding a = function.findOwnBinding("a");

        Assertions.assertEquals(Map.of("a", ScriptBinding.Kind.PARAMETER, "b", ScriptBinding.Kind.PARAMETER), describeBindings(function));
        Assertions.assertEquals(ScriptScope.Kind.FUNCTION_BODY, body.getKind());
        Assertions.assertEquals(Map.of("c", ScriptBinding.Kind.VAR, "d", ScriptBinding.Kind.LET, "b", ScriptBinding.Kind.LET), describeBindings(body));
        Assertions.assertNotNull(a);
        Assertions.assertEquals(2, a.getDeclarations().size());
    }

    @Test
    void names_of_function_and_class_expressions_are_bound_inside_them() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("x = function g() { g; }; y = class C { m() { C; } }; class D {} D; z = function h(h) {};");
        ScriptBinding g = tree.findBinding(findIdentifiers(tree, "g").get(1));
        ScriptBinding c = tree.findBinding(findIdentifiers(tree, "C").get(1));
        ScriptBinding d = tree.findBinding(findIdentifiers(tree, "D").get(1));
        List<IdentifierNode> h = findIdentifiers(tree, "h");
        ScriptBinding parameter = tree.findBinding(h.get(1));

        Assertions.assertNotNull(g);
        Assertions.assertNotNull(c);
        Assertions.assertNotNull(d);
        Assertions.assertEquals(ScriptBinding.Kind.FUNCTION_NAME, g.getKind());
        Assertions.assertEquals(ScriptScope.Kind.FUNCTION, g.getScope().getKind());
        Assertions.assertEquals(ScriptBinding.Kind.CLASS_NAME, c.getKind());
        Assertions.assertEquals(ScriptScope.Kind.CLASS, c.getScope().getKind());
        Assertions.assertEquals(ScriptBinding.Kind.CLASS, d.getKind());
        Assertions.assertSame(tree.getRootScope(), d.getScope());
        Assertions.assertNull(tree.findBinding(h.getFirst()));
        Assertions.assertNotNull(parameter);
        Assertions.assertEquals(ScriptBinding.Kind.PARAMETER, parameter.getKind());
    }

    @Test
    void arguments_binds_the_nearest_function_that_is_not_an_arrow_function() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("function f() { return () => arguments; } arguments;");
        ScriptBinding arguments = tree.findBinding(findIdentifiers(tree, "arguments").getFirst());

        Assertions.assertNotNull(arguments);
        Assertions.assertEquals(ScriptBinding.Kind.ARGUMENTS, arguments.getKind());
        Assertions.assertSame(tree.getRootScope().getChildren().getFirst(), arguments.getScope());
        Assertions.assertTrue(arguments.getDeclarations().isEmpty());
        Assertions.assertEquals(List.of("arguments"), List.copyOf(tree.getUndeclaredReferences().keySet()));
    }

    @Test
    void block_functions_of_non_strict_code_also_bind_their_variable_scope() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("{ function h() {} } h(); if (a) { let k; { function k() {} } }");
        ScriptBinding block = tree.findBinding(findIdentifiers(tree, "h").getFirst());
        ScriptBinding hoisted = tree.getRootScope().findOwnBinding("h");
        ScriptTree strict = ScriptParser.parse("'use strict'; { function h() {} }");

        Assertions.assertNotNull(block);
        Assertions.assertNotNull(hoisted);
        Assertions.assertEquals(ScriptBinding.Kind.FUNCTION, block.getKind());
        Assertions.assertEquals(ScriptBinding.Kind.HOISTED_FUNCTION, hoisted.getKind());
        Assertions.assertSame(hoisted, block.getHoistedFunction());
        Assertions.assertSame(hoisted, tree.findBinding(findIdentifiers(tree, "h").get(1)));
        Assertions.assertNull(tree.getRootScope().findOwnBinding("k"));
        Assertions.assertNull(strict.getRootScope().findOwnBinding("h"));
    }

    @Test
    void direct_eval_marks_its_scope_and_the_scopes_around_it() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("function f() { { eval('x'); } } function g() { (0, eval)('x'); }");
        List<ScriptScope> functions = tree.getRootScope().getChildren();

        Assertions.assertTrue(tree.getRootScope().containsDirectEval());
        Assertions.assertTrue(functions.getFirst().containsDirectEval());
        Assertions.assertTrue(functions.getFirst().getChildren().getFirst().containsDirectEval());
        Assertions.assertFalse(functions.get(1).containsDirectEval());
    }

    @Test
    void find_scope_should_place_declared_names_switch_values_and_with_objects_outside() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("function f(a) {} switch (b) { case c: } with (d) { e; }");
        ScriptScope root = tree.getRootScope();
        ScriptScope with = root.getChildren().get(2);

        Assertions.assertSame(root, tree.findScope(findIdentifiers(tree, "f").getFirst()));
        Assertions.assertSame(root.getChildren().getFirst(), tree.findScope(findIdentifiers(tree, "a").getFirst()));
        Assertions.assertSame(root, tree.findScope(findIdentifiers(tree, "b").getFirst()));
        Assertions.assertSame(root.getChildren().get(1), tree.findScope(findIdentifiers(tree, "c").getFirst()));
        Assertions.assertSame(root, tree.findScope(findIdentifiers(tree, "d").getFirst()));
        Assertions.assertEquals(ScriptScope.Kind.WITH, with.getKind());
        Assertions.assertEquals(ScriptScope.Kind.BLOCK, tree.findScope(findIdentifiers(tree, "e").getFirst()).getKind());
        Assertions.assertSame(with, tree.findScope(findIdentifiers(tree, "e").getFirst()).getParent());
        Assertions.assertFalse(with.isStrict());
    }

    @Test
    void declarations_join_where_the_language_allows_it() throws ScriptSyntaxException {
        ScriptTree tree = ScriptParser.parse("var a; var a; function a() {} function g(b) { var b; function b() {} } try {} catch (e) { var e; } " +
                                             "{ function k() {} function k() {} }");
        ScriptBinding a = tree.getRootScope().findOwnBinding("a");
        ScriptBinding b = tree.getRootScope().getChildren().get(1).findOwnBinding("b");
        ScriptBinding e = tree.getRootScope().findOwnBinding("e");

        Assertions.assertNotNull(a);
        Assertions.assertNotNull(b);
        Assertions.assertEquals(ScriptBinding.Kind.VAR, a.getKind());
        Assertions.assertEquals(3, a.getDeclarations().size());
        Assertions.assertEquals(ScriptBinding.Kind.PARAMETER, b.getKind());
        Assertions.assertEquals(3, b.getDeclarations().size());
        Assertions.assertNotNull(e);
        Assertions.assertEquals(ScriptBinding.Kind.VAR, e.getKind());
    }

    @Test
    void declarations_are_refused_where_a_lexical_name_is_declared_twice() {
        assertRedeclaration("var a; let a;", 12);
        assertRedeclaration("let a; var a;", 12);
        assertRedeclaration("let a; function a() {}", 17);
        assertRedeclaration("{ let a; { var a; } }", 16);
        assertRedeclaration("{ var a; let a; }", 14);
        assertRedeclaration("try {} catch (e) { let e; }", 24);
        assertRedeclaration("try {} catch ([e]) { var e; }", 26);
        assertRedeclaration("function f(a) { let a; }", 21);
        assertRedeclaration("'use strict'; { function a() {} function a() {} }", 42);
        assertRedeclaration("{ async function a() {} function a() {} }", 34);
        assertRedeclaration("class A {} class A {}", 18);
        assertRedeclaration("switch (x) { case 1: let a; case 2: let a; }", 41);
        assertRedeclaration("for (let a of b) { var a; }", 24);
        assertRedeclaration("try {} catch ({e, e}) {}", 19);
    }
}
