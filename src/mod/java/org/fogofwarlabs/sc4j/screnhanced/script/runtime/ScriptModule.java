package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.screnhanced.script.syntax.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Represents the source of a script that loads as a module of a map script.
 * <p>
 * The source must compile alone as a script. It then runs wrapped in a function on its first line, with its line numbers unchanged, strict
 * when the source is: the wrapper passes the bootstrap of the prelude ({@link ScriptPrelude}) a function of {@code module}, {@code exports},
 * {@code require}, {@code log} and {@code defineHooks} that returns the module body. The wrapper declares the hook names ({@link ScriptHook})
 * and the other module-local names ({@link ScriptModuleNameUtils}) around the body; they belong to the module. The body first passes
 * the bootstrap the accessors of the module's names, which become properties of the module's scope object: the top-level names of the source and
 * its module-local names, then the parameters and the hook names that the source does not declare; a {@code const} has a getter only. The
 * body runs with {@code this} set to the scope object.
 */
final class ScriptModule {
    private static final @NotNull String DEFINE_FUNCTION_NAME = "__sc4jDefineModule";
    private static final @NotNull String DEFINE_SCOPE_NAME = "__sc4jDefineScope";
    private static final @NotNull String VALUE_NAME = "__sc4jValue";
    private static final @NotNull String WRAPPER_SUFFIX = "\n}; });";

    private static final @NotNull String MESSAGE_SEPARATOR = ": ";

    /**
     * Converts a compile error to the error record of the bootstrap; an unknown line or column ({@link ScriptSyntaxProblem#NO_POSITION}) becomes
     * {@code 0}.
     */
    private static @NotNull List<Object> toErrorRecord(@NotNull String errorName, @NotNull String message, int line, int column) {
        return List.of(errorName, message, Math.max(line, 0), Math.max(column, 0));
    }

    /**
     * Appends the accessors of names to an object literal.
     */
    private static void appendAccessors(@NotNull StringBuilder wrapper, @NotNull Set<String> names, @NotNull Set<String> constants) {
        wrapper.append('{');

        int index = 0;

        for (String name : names) {
            wrapper.append(index++ > 0 ? ", get " : "get ").append(name).append("() { return ").append(name).append("; }");

            if (!constants.contains(name)) {
                wrapper.append(", set ").append(name).append('(').append(VALUE_NAME).append(") { ").append(name).append(" = ").append(VALUE_NAME)
                       .append("; }");
            }
        }

        wrapper.append('}');
    }


    private final @NotNull String name;
    private final @NotNull String source;

    /**
     * Creates a {@link ScriptModule} instance.
     *
     * @param name   the script name
     * @param source the source
     */
    ScriptModule(@NotNull String name, @NotNull String source) {
        this.name   = name;
        this.source = source;
    }

    /**
     * Evaluates the wrapped source in a call of the bootstrap's module loading, which receives the module function.
     *
     * @param machine     the script machine
     * @param globalNames the names of the globals, which an assignment of the module does not make module-local
     * @return {@code null}, or the record of the error if the source does not compile or declares a name that starts with {@value ScriptModuleNameUtils#RESERVED_PREFIX}: its error name, message, line and column, the line and column {@code 0} when unknown
     * @throws ScriptException if the call runs out of memory or budget, or traps
     */
    @Nullable List<Object> evaluate(@NotNull ScriptMachine machine, @NotNull Set<String> globalNames) throws ScriptException {
        ScriptSyntaxProblem error = machine.checkSyntax(this.name, this.source);

        if (error != null) {
            return toErrorRecord(error.getErrorName(), error.getMessage(), error.getLine(), error.getColumn());
        }

        ScriptTree tree;

        try {
            tree = ScriptParser.parse(this.source);
        } catch (ScriptSyntaxException exception) {
            return toErrorRecord(ScriptErrorType.SYNTAX_ERROR.getName(), exception.getMessage(), exception.getLine(), exception.getColumn());
        }

        IdentifierNode reservedName = ScriptModuleNameUtils.findReservedName(tree);

        if (reservedName != null) {
            return toErrorRecord(ScriptErrorType.SYNTAX_ERROR.getName(),
                                 Exceptions.format("The name {0} starts with {1}, which the runtime reserves.",
                                                   reservedName.getName(), ScriptModuleNameUtils.RESERVED_PREFIX),
                                 reservedName.getLine(), reservedName.getColumn());
        }

        try {
            machine.run(this.name, this.createWrapperPrefix(tree, globalNames) + this.source + WRAPPER_SUFFIX);
        } catch (ScriptBudgetException | ScriptTrapException | ScriptMemoryException exception) {
            throw exception;
        } catch (ScriptException exception) {
            String errorName = exception.findErrorName() != null ? exception.findErrorName() : ScriptErrorType.SYNTAX_ERROR.getName();
            String message = exception.getMessage();
            String prefix = errorName + MESSAGE_SEPARATOR;

            return toErrorRecord(errorName, message.startsWith(prefix) ? message.substring(prefix.length()) : message, 0, 0);
        }

        return null;
    }

    /**
     * Creates the part of the wrapper before the source: the module function with the declarations of the hook names and the module-local
     * names, and the start of the body, which passes the bootstrap the accessors of the module's names.
     */
    private @NotNull String createWrapperPrefix(@NotNull ScriptTree tree, @NotNull Set<String> globalNames) {
        Map<String, ScriptBinding> rootBindings = tree.getRootScope().getBindings();
        Set<String> moduleLocalNames = ScriptModuleNameUtils.findModuleLocalNames(tree, globalNames);
        Set<String> ownNames = new LinkedHashSet<>();
        Set<String> otherNames = new LinkedHashSet<>();
        Set<String> constants = new LinkedHashSet<>();
        StringBuilder wrapper = new StringBuilder();

        for (ScriptBinding binding : rootBindings.values()) {
            if (binding.getKind() != ScriptBinding.Kind.ARGUMENTS) {
                ownNames.add(binding.getName());
            }

            if (binding.getKind() == ScriptBinding.Kind.CONST) {
                constants.add(binding.getName());
            }
        }

        ownNames.addAll(moduleLocalNames);

        for (String parameterName : ScriptModuleNameUtils.PARAMETER_NAMES) {
            if (!ownNames.contains(parameterName)) {
                otherNames.add(parameterName);
            }
        }

        wrapper.append(DEFINE_FUNCTION_NAME).append("(function (module, exports, require, log, defineHooks, ").append(DEFINE_SCOPE_NAME)
               .append(") { let ");

        ScriptHook[] hooks = ScriptHook.values();

        for (int index = 0; index < hooks.length; index++) {
            String hookName = hooks[index].getFunctionName();

            wrapper.append(index > 0 ? ", " : "").append(hookName);

            if (!ownNames.contains(hookName)) {
                otherNames.add(hookName);
            }
        }

        for (String moduleLocalName : moduleLocalNames) {
            if (ScriptHook.findByFunctionName(moduleLocalName) == null) {
                wrapper.append(", ").append(moduleLocalName);
            }
        }

        wrapper.append("; return function () { ").append(tree.getRootScope().isStrict() ? "'use strict'; " : "").append(DEFINE_SCOPE_NAME)
               .append('(');
        appendAccessors(wrapper, ownNames, constants);
        wrapper.append(", ");
        appendAccessors(wrapper, otherNames, constants);

        return wrapper.append("); ").toString();
    }
}
