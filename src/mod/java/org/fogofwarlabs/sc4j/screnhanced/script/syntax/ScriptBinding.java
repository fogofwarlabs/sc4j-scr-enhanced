package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Represents a name that a scope binds: how it is declared, the names that declare it and the names that refer to it.
 */
public final class ScriptBinding {
    /**
     * How a scope binds a name.
     */
    public enum Kind {
        /**
         * A {@code var} variable.
         */
        VAR(false),
        /**
         * A {@code let} variable.
         */
        LET(true),
        /**
         * A {@code const} variable.
         */
        CONST(true),
        /**
         * A function declaration: in a block it is bound in the block, at the top level of a script or a function body like a {@code var}.
         */
        FUNCTION(false),
        /**
         * A class declaration.
         */
        CLASS(true),
        /**
         * A parameter of a function.
         */
        PARAMETER(false),
        /**
         * The variable of a {@code catch} clause.
         */
        CATCH_PARAMETER(true),
        /**
         * The name of a function expression, bound inside the function.
         */
        FUNCTION_NAME(false),
        /**
         * The name of a class expression, bound inside the class.
         */
        CLASS_NAME(true),
        /**
         * The variable that a function declaration in a block of non-strict code also binds in its function or script; it has no declaring
         * name of its own ({@link ScriptBinding#getHoistedFunction()}).
         */
        HOISTED_FUNCTION(false),
        /**
         * The {@code arguments} object of a function, bound when the function refers to it without declaring it.
         */
        ARGUMENTS(false);

        private final boolean lexical;

        Kind(boolean lexical) {
            this.lexical = lexical;
        }

        /**
         * @return {@code true} if the kind binds the name only in its block, like {@code let}, {@code false} otherwise
         */
        public boolean isLexical() {
            return this.lexical;
        }
    }


    private final @NotNull String name;
    private final @NotNull Kind kind;
    private final @NotNull ScriptScope scope;

    private final @NotNull List<IdentifierNode> declarations;
    private final @NotNull List<IdentifierNode> references;

    private @Nullable ScriptBinding hoistedFunction;

    ScriptBinding(@NotNull String name, @NotNull Kind kind, @NotNull ScriptScope scope) {
        this.name  = name;
        this.kind  = kind;
        this.scope = scope;

        this.declarations = new ArrayList<>();
        this.references   = new ArrayList<>();

        this.hoistedFunction = null;
    }

    /**
     * @return the bound name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return how the name is bound; a {@code var} that redeclares a parameter or a function keeps the first kind
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the scope that binds the name
     */
    public @NotNull ScriptScope getScope() {
        return this.scope;
    }

    /**
     * @return the names that declare the binding, in source order; empty for {@link Kind#HOISTED_FUNCTION} and {@link Kind#ARGUMENTS}
     */
    public @NotNull List<@NotNull IdentifierNode> getDeclarations() {
        return Collections.unmodifiableList(this.declarations);
    }

    /**
     * @return the names that refer to the binding, in source order
     */
    public @NotNull List<@NotNull IdentifierNode> getReferences() {
        return Collections.unmodifiableList(this.references);
    }

    /**
     * Returns the {@link Kind#HOISTED_FUNCTION} variable that a function declaration in a block of non-strict code also binds in its function or
     * script. The variable refers to the same function after the block runs.
     *
     * @return the hoisted variable, or {@code null} if the binding is not a function declaration in a block of non-strict code
     */
    public @Nullable ScriptBinding getHoistedFunction() {
        return this.hoistedFunction;
    }

    void setHoistedFunction(@NotNull ScriptBinding hoistedFunction) {
        this.hoistedFunction = hoistedFunction;
    }


    void addDeclaration(@NotNull IdentifierNode declaration) {
        this.declarations.add(declaration);
    }

    void addReference(@NotNull IdentifierNode reference) {
        this.references.add(reference);
    }
}
