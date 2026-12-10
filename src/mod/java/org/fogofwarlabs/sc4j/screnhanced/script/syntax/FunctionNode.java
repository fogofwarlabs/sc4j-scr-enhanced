package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Represents a function: a declaration, an expression, an arrow function, or the function of a method, getter, setter or constructor.
 */
public final class FunctionNode extends SyntaxNode {
    /**
     * The kind of a function.
     */
    public enum Kind {
        /**
         * A function declaration, which binds its name in the enclosing scope.
         */
        DECLARATION,
        /**
         * A function expression, whose name, if any, is bound inside the function.
         */
        EXPRESSION,
        /**
         * An arrow function.
         */
        ARROW,
        /**
         * The function of a method, a getter, a setter or a constructor of an object literal or a class; it starts at its parameters.
         */
        METHOD
    }


    private final @NotNull Kind kind;
    private final @Nullable IdentifierNode name;
    private final @NotNull List<SyntaxNode> parameters;
    private final @NotNull SyntaxNode body;

    private final boolean async;
    private final boolean generator;
    private final boolean strict;

    FunctionNode(@NotNull Kind kind, @Nullable IdentifierNode name, @NotNull List<SyntaxNode> parameters, @NotNull SyntaxNode body,
                 boolean async, boolean generator, boolean strict) {
        this.kind       = kind;
        this.name       = name;
        this.parameters = parameters;
        this.body       = body;

        this.async     = async;
        this.generator = generator;
        this.strict    = strict;
    }

    /**
     * @return the kind of the function
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the name of a declaration or a named function expression, or {@code null}
     */
    public @Nullable IdentifierNode getName() {
        return this.name;
    }

    /**
     * @return the parameters: names, patterns, {@link DefaultValueNode}s and a last {@link RestNode}
     */
    public @NotNull List<@NotNull SyntaxNode> getParameters() {
        return Collections.unmodifiableList(this.parameters);
    }

    /**
     * @return the body: a {@link BlockNode}, or the expression of an arrow function with an expression body
     */
    public @NotNull SyntaxNode getBody() {
        return this.body;
    }

    /**
     * @return {@code true} if the function is an async function, {@code false} otherwise
     */
    public boolean isAsync() {
        return this.async;
    }

    /**
     * @return {@code true} if the function is a generator, {@code false} otherwise
     */
    public boolean isGenerator() {
        return this.generator;
    }

    /**
     * @return {@code true} if the code of the function is strict, {@code false} otherwise
     */
    public boolean isStrict() {
        return this.strict;
    }

    /**
     * @return {@code true} if every parameter is a plain name, {@code false} otherwise
     */
    public boolean hasSimpleParameters() {
        for (SyntaxNode parameter : this.parameters) {
            if (!(parameter instanceof IdentifierNode)) {
                return false;
            }
        }

        return true;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
        if (this.name != null) {
            children.add(this.name);
        }

        children.addAll(this.parameters);
        children.add(this.body);
    }
}
