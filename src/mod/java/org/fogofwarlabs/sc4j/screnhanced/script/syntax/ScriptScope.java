package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Represents a scope of a script: the node that opens it, its parent and children, and the names it binds in declaration order.
 */
public final class ScriptScope {
    /**
     * The kind of a scope.
     */
    public enum Kind {
        /**
         * The top level of the script.
         */
        PROGRAM(true),
        /**
         * A function: its parameters and, when every parameter is a plain name, the declarations of its body.
         */
        FUNCTION(true),
        /**
         * The body of a function with a parameter that is not a plain name: the declarations of the body, which the parameters do not see.
         */
        FUNCTION_BODY(true),
        /**
         * A block, the cases of a {@code switch}, or a {@code for} loop with a {@code let} or {@code const} declaration in its head.
         */
        BLOCK(false),
        /**
         * The variable of a {@code catch} clause.
         */
        CATCH(false),
        /**
         * A class: the name of a class expression.
         */
        CLASS(false),
        /**
         * A static block of a class.
         */
        STATIC_BLOCK(true),
        /**
         * The body of a {@code with} statement, where every name may be a property of the object; it binds nothing.
         */
        WITH(false);

        private final boolean variableScope;

        Kind(boolean variableScope) {
            this.variableScope = variableScope;
        }

        /**
         * @return {@code true} if the kind binds the {@code var} declarations of its code, {@code false} otherwise
         */
        public boolean isVariableScope() {
            return this.variableScope;
        }
    }


    private final @NotNull Kind kind;
    private final @NotNull SyntaxNode owner;
    private final @Nullable ScriptScope parent;
    private final boolean strict;

    private final @NotNull List<ScriptScope> children;
    private final @NotNull Map<String, ScriptBinding> bindings;

    private boolean directEval;

    ScriptScope(@NotNull Kind kind, @NotNull SyntaxNode owner, @Nullable ScriptScope parent, boolean strict) {
        this.kind   = kind;
        this.owner  = owner;
        this.parent = parent;
        this.strict = strict;

        this.children = new ArrayList<>();
        this.bindings = new LinkedHashMap<>();

        this.directEval = false;
    }

    /**
     * @return the kind of the scope
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * Returns the node that opens the scope: the {@link ProgramNode}, a {@link FunctionNode}, the body {@link BlockNode} of a
     * {@link Kind#FUNCTION_BODY}, a {@link BlockNode}, {@link SwitchNode}, {@link ForNode} or {@link ForInNode}, a {@link CatchNode}, a
     * {@link ClassNode}, the {@link ClassMemberNode} of a static block or a {@link WithNode}.
     *
     * @return the node that opens the scope
     */
    public @NotNull SyntaxNode getOwner() {
        return this.owner;
    }

    /**
     * @return the enclosing scope, or {@code null} for the scope of the program
     */
    public @Nullable ScriptScope getParent() {
        return this.parent;
    }

    /**
     * @return {@code true} if the code of the scope is strict, {@code false} otherwise
     */
    public boolean isStrict() {
        return this.strict;
    }

    /**
     * @return the scopes directly inside the scope, in source order
     */
    public @NotNull List<@NotNull ScriptScope> getChildren() {
        return Collections.unmodifiableList(this.children);
    }

    /**
     * @return the names the scope binds, in declaration order
     */
    public @NotNull Map<@NotNull String, @NotNull ScriptBinding> getBindings() {
        return Collections.unmodifiableMap(this.bindings);
    }

    /**
     * @return {@code true} if the scope or a scope inside it calls {@code eval} directly, which can read and declare names of the scope, {@code false} otherwise
     */
    public boolean containsDirectEval() {
        return this.directEval;
    }


    /**
     * Finds a name that the scope binds itself.
     *
     * @param name the name
     * @return the binding, or {@code null} if the scope does not bind the name
     */
    public @Nullable ScriptBinding findOwnBinding(@NotNull String name) {
        return this.bindings.get(name);
    }

    /**
     * Finds the binding a name refers to from this scope: the binding of the nearest scope, this one or an enclosing one, that binds it.
     *
     * @param name the name
     * @return the binding, or {@code null} if no scope binds the name, as for a global of the runtime
     */
    public @Nullable ScriptBinding resolve(@NotNull String name) {
        for (ScriptScope scope = this; scope != null; scope = scope.parent) {
            ScriptBinding binding = scope.bindings.get(name);

            if (binding != null) {
                return binding;
            }
        }

        return null;
    }

    /**
     * @return the nearest scope, this one or an enclosing one, that binds {@code var} declarations
     */
    public @NotNull ScriptScope findVariableScope() {
        ScriptScope scope = this;

        while (!scope.kind.isVariableScope() && scope.parent != null) {
            scope = scope.parent;
        }

        return scope;
    }

    /**
     * Collects the scope and every scope inside it, each before the scopes inside it, in source order.
     *
     * @return the scopes
     */
    public @NotNull List<@NotNull ScriptScope> collectScopes() {
        List<ScriptScope> scopes = new ArrayList<>();
        Deque<ScriptScope> pending = new ArrayDeque<>();

        pending.push(this);

        while (!pending.isEmpty()) {
            ScriptScope scope = pending.pop();

            scopes.add(scope);

            for (int index = scope.children.size() - 1; index >= 0; index--) {
                pending.push(scope.children.get(index));
            }
        }

        return scopes;
    }

    void addChild(@NotNull ScriptScope child) {
        this.children.add(child);
    }

    @NotNull ScriptBinding addBinding(@NotNull String name, @NotNull ScriptBinding.Kind kind) {
        ScriptBinding binding = new ScriptBinding(name, kind, this);

        this.bindings.put(name, binding);

        return binding;
    }

    void markDirectEval() {
        this.directEval = true;
    }
}
