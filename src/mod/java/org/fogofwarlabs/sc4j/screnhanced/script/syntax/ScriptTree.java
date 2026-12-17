package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Represents a parsed script: its text, its syntax tree, its tokens and comments, and the scopes and bindings of its names
 * ({@link ScriptParser#parse}).
 */
public final class ScriptTree {
    private final @NotNull String source;
    private final @NotNull ProgramNode program;

    private final @NotNull List<ScriptToken> tokens;
    private final @NotNull List<ScriptComment> comments;

    private final @NotNull ScriptScope rootScope;
    private final @NotNull Map<SyntaxNode, ScriptScope> scopes;
    private final @NotNull Map<IdentifierNode, ScriptBinding> bindings;
    private final @NotNull Map<String, List<IdentifierNode>> undeclaredReferences;

    ScriptTree(@NotNull String source, @NotNull ProgramNode program, @NotNull List<ScriptToken> tokens, @NotNull List<ScriptComment> comments,
               @NotNull ScriptScopeResolver resolver) {
        this.source  = source;
        this.program = program;

        this.tokens   = tokens;
        this.comments = comments;

        this.rootScope            = resolver.getRootScope();
        this.scopes               = resolver.getScopes();
        this.bindings             = resolver.getBindings();
        this.undeclaredReferences = resolver.getUndeclaredReferences();
    }

    /**
     * @return the text of the script
     */
    public @NotNull String getSource() {
        return this.source;
    }

    /**
     * @return the root of the syntax tree
     */
    public @NotNull ProgramNode getProgram() {
        return this.program;
    }

    /**
     * @return the tokens of the script in source order, without the end and without comments
     */
    public @NotNull List<@NotNull ScriptToken> getTokens() {
        return Collections.unmodifiableList(this.tokens);
    }

    /**
     * @return the comments of the script in source order
     */
    public @NotNull List<@NotNull ScriptComment> getComments() {
        return Collections.unmodifiableList(this.comments);
    }

    /**
     * @return the scope of the program, the root of the scope tree
     */
    public @NotNull ScriptScope getRootScope() {
        return this.rootScope;
    }

    /**
     * @return the names that refer to no binding of the script, such as the globals of the runtime, by name in source order
     */
    public @NotNull Map<@NotNull String, @NotNull List<@NotNull IdentifierNode>> getUndeclaredReferences() {
        return Collections.unmodifiableMap(this.undeclaredReferences);
    }


    /**
     * Finds the scope a node opens.
     *
     * @param owner the node
     * @return the scope, or {@code null} if the node opens no scope
     */
    public @Nullable ScriptScope getScope(@NotNull SyntaxNode owner) {
        return this.scopes.get(owner);
    }

    /**
     * Finds the scope in which a node is evaluated: the scope of the nearest node around it that opens one. The name of a function or class
     * declaration belongs to the scope around the declaration; the name of a function or class expression to the function or class; the value
     * of a {@code switch} and the object of a {@code with} to the scope around the statement.
     *
     * @param node the node
     * @return the scope
     */
    public @NotNull ScriptScope findScope(@NotNull SyntaxNode node) {
        return ScriptScopeResolver.findScope(node, this.scopes, this.rootScope);
    }

    /**
     * Finds the binding of a name: the binding a declaring name declares or a referring name refers to.
     *
     * @param identifier the name
     * @return the binding, or {@code null} for a property name, a label or a name that refers to no binding of the script
     */
    public @Nullable ScriptBinding findBinding(@NotNull IdentifierNode identifier) {
        return this.bindings.get(identifier);
    }
}
