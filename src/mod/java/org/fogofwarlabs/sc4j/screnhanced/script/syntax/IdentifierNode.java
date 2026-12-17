package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Represents an identifier name of a script and how the script uses it: a variable it reads or writes, a name it declares, a property name or a
 * label.
 */
public final class IdentifierNode extends SyntaxNode {
    /**
     * How a script uses an identifier name.
     */
    public enum Role {
        /**
         * A variable that the script reads or writes; also the variable of a shorthand property {@code {name}} in an object literal or an
         * assignment pattern.
         */
        REFERENCE,
        /**
         * A name that a declaration binds: a variable, a parameter, a function, a class or a catch variable; also the variable of a shorthand
         * property in a binding pattern.
         */
        DECLARATION,
        /**
         * The name of a property: after {@code .} or {@code ?.}, or the key of a property, a method, a field or a pattern property.
         */
        PROPERTY,
        /**
         * The label of a labelled statement, a {@code break} or a {@code continue}.
         */
        LABEL
    }


    private final @NotNull ScriptToken token;
    private final @NotNull String name;

    private @NotNull Role role;

    IdentifierNode(@NotNull ScriptToken token, @NotNull String name, @NotNull Role role) {
        this.token = token;
        this.name  = name;

        this.role = role;
    }

    /**
     * @return the token of the name in the tokens of its script
     */
    public @NotNull ScriptToken getToken() {
        return this.token;
    }

    /**
     * @return the name with its Unicode escapes decoded
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the text of the name holds a Unicode escape, {@code false} otherwise
     */
    public boolean isEscaped() {
        return this.token.isEscaped();
    }

    /**
     * @return how the script uses the name
     */
    public @NotNull Role getRole() {
        return this.role;
    }

    void setRole(@NotNull Role role) {
        this.role = role;
    }


    /**
     * Adds the children of the node in source order.
     */
    @Override
    void addChildren(@NotNull List<SyntaxNode> children) {
    }
}
