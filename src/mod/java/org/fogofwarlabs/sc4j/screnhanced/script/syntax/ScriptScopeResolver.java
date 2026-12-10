package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Builds the scopes of a parsed script, binds its declared names and resolves the names that refer to them, and reports the declarations
 * that the language refuses: a name declared twice in one scope with {@code let}, {@code const} or {@code class}, or a {@code var} that a
 * lexical declaration of an enclosing block shadows.
 */
final class ScriptScopeResolver {
    private static final @NotNull String ARGUMENTS_NAME = "arguments";
    private static final @NotNull String EVAL_NAME = "eval";


    /**
     * Finds the scope in which a node is evaluated: the scope of the nearest node around it that opens one, where the name of a function or
     * class declaration, the value of a {@code switch} and the object of a {@code with} belong to the scope around their statement.
     *
     * @param node      the node
     * @param scopes    the scopes by the node that opens them
     * @param rootScope the scope of the program
     * @return the scope
     */
    static @NotNull ScriptScope findScope(@NotNull SyntaxNode node, @NotNull Map<SyntaxNode, ScriptScope> scopes, @NotNull ScriptScope rootScope) {
        SyntaxNode child = node;
        SyntaxNode current = node.getParent();

        while (current != null) {
            ScriptScope scope = scopes.get(current);

            if (scope != null && !isOutside(current, child)) {
                return scope;
            }

            child   = current;
            current = current.getParent();
        }

        return rootScope;
    }

    /**
     * @return {@code true} if a child of a node that opens a scope is evaluated in the scope around the node, {@code false} otherwise
     */
    private static boolean isOutside(@NotNull SyntaxNode owner, @NotNull SyntaxNode child) {
        return switch (owner) {
            case FunctionNode function -> function.getKind() == FunctionNode.Kind.DECLARATION && function.getName() == child;
            case ClassNode classNode -> classNode.isDeclaration() && classNode.getName() == child;
            case SwitchNode switchNode -> switchNode.getDiscriminant() == child;
            case WithNode with -> with.getObject() == child;
            default -> false;
        };
    }

    /**
     * Checks whether a binding of a scope between a {@code var} declaration and its variable scope refuses the declaration. The plain name of a
     * {@code catch} clause does not refuse it.
     *
     * @return {@code true} if the binding refuses the declaration, {@code false} otherwise
     */
    private static boolean conflictsWithVariable(@NotNull ScriptBinding binding) {
        return switch (binding.getKind()) {
            case CATCH_PARAMETER -> !(binding.getScope().getOwner() instanceof CatchNode catchNode) ||
                                    !(catchNode.getParameter() instanceof IdentifierNode);
            case FUNCTION -> true;
            default -> binding.getKind().isLexical();
        };
    }

    private static boolean isLexical(@Nullable SyntaxNode node) {
        return node instanceof VariableNode variable && variable.getKind() != VariableNode.Kind.VAR;
    }


    private final @NotNull String source;
    private final @NotNull ProgramNode program;

    private final @NotNull ScriptScope rootScope;
    private final @NotNull Map<SyntaxNode, ScriptScope> scopes;
    private final @NotNull Map<IdentifierNode, ScriptBinding> bindings;
    private final @NotNull Map<String, List<IdentifierNode>> undeclaredReferences;

    /**
     * The names of the {@code var} declarations inside each block scope, which a lexical declaration of the block must not declare.
     */
    private final @NotNull Map<ScriptScope, Set<String>> variableNames;
    private final @NotNull List<FunctionNode> blockFunctions;
    private final @NotNull List<FunctionNode> namedExpressions;

    ScriptScopeResolver(@NotNull String source, @NotNull ProgramNode program) {
        this.source  = source;
        this.program = program;

        this.rootScope            = new ScriptScope(ScriptScope.Kind.PROGRAM, program, null, program.isStrict());
        this.scopes               = new HashMap<>();
        this.bindings             = new HashMap<>();
        this.undeclaredReferences = new LinkedHashMap<>();

        this.variableNames    = new HashMap<>();
        this.blockFunctions   = new ArrayList<>();
        this.namedExpressions = new ArrayList<>();

        this.scopes.put(program, this.rootScope);
    }

    /**
     * @return the scope of the program
     */
    @NotNull ScriptScope getRootScope() {
        return this.rootScope;
    }

    /**
     * @return the scopes by the node that opens them
     */
    @NotNull Map<SyntaxNode, ScriptScope> getScopes() {
        return this.scopes;
    }

    /**
     * @return the bindings by the name that declares or refers to them
     */
    @NotNull Map<IdentifierNode, ScriptBinding> getBindings() {
        return this.bindings;
    }

    /**
     * @return the names that refer to no binding of the script, by name in source order
     */
    @NotNull Map<String, List<IdentifierNode>> getUndeclaredReferences() {
        return this.undeclaredReferences;
    }


    /**
     * Builds the scopes, binds the declarations and resolves the references of the script.
     *
     * @throws ScriptSyntaxException if a declaration is refused
     */
    void resolve() throws ScriptSyntaxException {
        List<SyntaxNode> nodes = this.collectNodes();

        for (SyntaxNode node : nodes) {
            this.declare(node);
        }

        this.hoistBlockFunctions();
        this.bindExpressionNames();

        for (SyntaxNode node : nodes) {
            if (node instanceof IdentifierNode identifier && identifier.getRole() == IdentifierNode.Role.REFERENCE) {
                this.resolveReference(identifier);
            } else if (node instanceof CallNode call) {
                this.markDirectEval(call);
            }
        }
    }

    /**
     * @return the nodes of the script in source order, each before its children
     */
    private @NotNull List<SyntaxNode> collectNodes() {
        List<SyntaxNode> nodes = new ArrayList<>();
        Deque<SyntaxNode> pending = new ArrayDeque<>();

        pending.push(this.program);

        while (!pending.isEmpty()) {
            SyntaxNode node = pending.pop();
            List<SyntaxNode> children = node.getChildren();

            nodes.add(node);

            for (int index = children.size() - 1; index >= 0; index--) {
                pending.push(children.get(index));
            }
        }

        return nodes;
    }

    private @NotNull ScriptScope findScope(@NotNull SyntaxNode node) {
        return findScope(node, this.scopes, this.rootScope);
    }

    private @NotNull ScriptScope openScope(@NotNull ScriptScope.Kind kind, @NotNull SyntaxNode owner) {
        ScriptScope parent = this.findScope(owner);
        boolean strict = switch (owner) {
            case FunctionNode function -> function.isStrict();
            case ClassNode ignored -> true;
            default -> kind == ScriptScope.Kind.STATIC_BLOCK || parent.isStrict();
        };
        ScriptScope scope = new ScriptScope(kind, owner, parent, strict);

        parent.addChild(scope);
        this.scopes.put(owner, scope);

        return scope;
    }

    private void declare(@NotNull SyntaxNode node) throws ScriptSyntaxException {
        switch (node) {
            case FunctionNode function -> this.declareFunction(function);
            case ClassNode classNode -> this.declareClass(classNode);
            case BlockNode block -> this.openBlock(block);
            case SwitchNode switchNode -> this.openScope(ScriptScope.Kind.BLOCK, switchNode);
            case ForNode forNode when isLexical(forNode.getInitializer()) -> this.openScope(ScriptScope.Kind.BLOCK, forNode);
            case ForInNode forIn when isLexical(forIn.getLeft()) -> this.openScope(ScriptScope.Kind.BLOCK, forIn);
            case CatchNode catchNode -> this.declareCatch(catchNode);
            case ClassMemberNode member when member.getKind() == ClassMemberNode.Kind.STATIC_BLOCK -> this.openScope(ScriptScope.Kind.STATIC_BLOCK, member);
            case WithNode with -> this.openScope(ScriptScope.Kind.WITH, with);
            case VariableNode variable -> this.declareVariables(variable);
            default -> {
            }
        }
    }

    /**
     * Opens the scope of a block: a block statement opens a block scope, the body of a function with a parameter that is not a plain name a
     * function body scope, and the body of another function or of a static block none.
     */
    private void openBlock(@NotNull BlockNode block) {
        switch (block.getParent()) {
            case FunctionNode function -> {
                if (!function.hasSimpleParameters()) {
                    this.openScope(ScriptScope.Kind.FUNCTION_BODY, block);
                }
            }
            case ClassMemberNode ignored -> {
            }
            case null, default -> this.openScope(ScriptScope.Kind.BLOCK, block);
        }
    }

    private void declareFunction(@NotNull FunctionNode function) throws ScriptSyntaxException {
        IdentifierNode name = function.getName();

        if (function.getKind() == FunctionNode.Kind.DECLARATION && name != null) {
            ScriptScope scope = this.findScope(function);

            if (scope.getKind().isVariableScope()) {
                this.declareTopFunction(name, scope);
            } else {
                this.declareBlockFunction(function, name, scope);
            }
        } else if (name != null) {
            this.namedExpressions.add(function);
        }

        ScriptScope scope = this.openScope(ScriptScope.Kind.FUNCTION, function);
        List<IdentifierNode> parameters = new ArrayList<>();

        for (SyntaxNode parameter : function.getParameters()) {
            ScriptSyntaxUtils.collectTargetNames(parameter, parameters);
        }

        for (IdentifierNode parameter : parameters) {
            ScriptBinding binding = scope.findOwnBinding(parameter.getName());

            if (binding == null) {
                binding = scope.addBinding(parameter.getName(), ScriptBinding.Kind.PARAMETER);
            }

            this.bind(binding, parameter);
        }
    }

    /**
     * Declares a function declaration of a script or function body: it joins a {@code var}, a parameter or an earlier function of the name.
     */
    private void declareTopFunction(@NotNull IdentifierNode name, @NotNull ScriptScope scope) throws ScriptSyntaxException {
        ScriptBinding binding = scope.findOwnBinding(name.getName());

        if (binding == null) {
            binding = scope.addBinding(name.getName(), ScriptBinding.Kind.FUNCTION);
        } else if (binding.getKind().isLexical()) {
            throw this.createRedeclaration(name);
        }

        this.bind(binding, name);
    }

    /**
     * Declares a function declaration of a block: lexical in the block, where non-strict code may declare a plain function twice.
     */
    private void declareBlockFunction(@NotNull FunctionNode function, @NotNull IdentifierNode name, @NotNull ScriptScope scope) throws ScriptSyntaxException {
        boolean plain = !scope.isStrict() && !function.isAsync() && !function.isGenerator();
        ScriptBinding binding = scope.findOwnBinding(name.getName());

        if (binding == null) {
            this.checkBlockName(name, scope);
            binding = scope.addBinding(name.getName(), ScriptBinding.Kind.FUNCTION);
        } else if (!plain || binding.getKind() != ScriptBinding.Kind.FUNCTION || !this.isPlainFunction(binding)) {
            throw this.createRedeclaration(name);
        }

        this.bind(binding, name);

        if (plain) {
            this.blockFunctions.add(function);
        }
    }

    private boolean isPlainFunction(@NotNull ScriptBinding binding) {
        for (IdentifierNode declaration : binding.getDeclarations()) {
            if (declaration.getParent() instanceof FunctionNode function && (function.isAsync() || function.isGenerator())) {
                return false;
            }
        }

        return true;
    }

    private void declareClass(@NotNull ClassNode classNode) throws ScriptSyntaxException {
        IdentifierNode name = classNode.getName();

        if (classNode.isDeclaration() && name != null) {
            this.declareLexical(name, this.findScope(classNode), ScriptBinding.Kind.CLASS);
        }

        ScriptScope scope = this.openScope(ScriptScope.Kind.CLASS, classNode);

        if (!classNode.isDeclaration() && name != null) {
            this.bind(scope.addBinding(name.getName(), ScriptBinding.Kind.CLASS_NAME), name);
        }
    }

    private void declareCatch(@NotNull CatchNode catchNode) throws ScriptSyntaxException {
        ScriptScope scope = this.openScope(ScriptScope.Kind.CATCH, catchNode);
        SyntaxNode parameter = catchNode.getParameter();

        if (parameter == null) {
            return;
        }

        List<IdentifierNode> names = new ArrayList<>();

        ScriptSyntaxUtils.collectTargetNames(parameter, names);

        for (IdentifierNode name : names) {
            if (scope.findOwnBinding(name.getName()) != null) {
                throw this.createRedeclaration(name);
            }

            this.bind(scope.addBinding(name.getName(), ScriptBinding.Kind.CATCH_PARAMETER), name);
        }
    }

    private void declareVariables(@NotNull VariableNode variable) throws ScriptSyntaxException {
        ScriptScope scope = this.findScope(variable);
        List<IdentifierNode> names = new ArrayList<>();

        for (DeclaratorNode declarator : variable.getDeclarators()) {
            ScriptSyntaxUtils.collectTargetNames(declarator.getTarget(), names);
        }

        for (IdentifierNode name : names) {
            switch (variable.getKind()) {
                case VAR -> this.declareVariable(name, scope);
                case LET -> this.declareLexical(name, scope, ScriptBinding.Kind.LET);
                case CONST -> this.declareLexical(name, scope, ScriptBinding.Kind.CONST);
            }
        }
    }

    /**
     * Declares a {@code var} in its variable scope: it joins an earlier {@code var}, function or parameter of the name, also a parameter of
     * a function whose body has its own scope. No lexical declaration of a block between the declaration and its variable scope may declare
     * the name.
     *
     * @param scope the scope of the declaration
     */
    private void declareVariable(@NotNull IdentifierNode name, @NotNull ScriptScope scope) throws ScriptSyntaxException {
        ScriptScope variableScope = scope.findVariableScope();

        if (this.hasVariableConflict(name.getName(), scope, variableScope)) {
            throw this.createRedeclaration(name);
        }

        for (ScriptScope blockScope = scope; blockScope != null && blockScope != variableScope; blockScope = blockScope.getParent()) {
            this.variableNames.computeIfAbsent(blockScope, ignored -> new HashSet<>()).add(name.getName());
        }

        ScriptBinding binding = variableScope.findOwnBinding(name.getName());
        ScriptScope parent = variableScope.getParent();

        if (binding == null && variableScope.getKind() == ScriptScope.Kind.FUNCTION_BODY && parent != null) {
            ScriptBinding parameter = parent.findOwnBinding(name.getName());

            if (parameter != null && parameter.getKind() == ScriptBinding.Kind.PARAMETER) {
                binding = parameter;
            }
        }

        if (binding == null) {
            binding = variableScope.addBinding(name.getName(), ScriptBinding.Kind.VAR);
        } else if (binding.getKind().isLexical()) {
            throw this.createRedeclaration(name);
        }

        this.bind(binding, name);
    }

    /**
     * Declares a lexical name in its block; in the body of a function with a parameter that is not a plain name it may also have the name of a
     * parameter, as the engine allows.
     */
    private void declareLexical(@NotNull IdentifierNode name, @NotNull ScriptScope scope, @NotNull ScriptBinding.Kind kind) throws ScriptSyntaxException {
        if (scope.findOwnBinding(name.getName()) != null) {
            throw this.createRedeclaration(name);
        }

        this.checkBlockName(name, scope);
        this.bind(scope.addBinding(name.getName(), kind), name);
    }

    /**
     * Checks that a lexical declaration of a block declares no name of a {@code var} declaration inside the block, and in the block of a
     * {@code catch} clause not the clause's own name.
     */
    private void checkBlockName(@NotNull IdentifierNode name, @NotNull ScriptScope scope) throws ScriptSyntaxException {
        ScriptScope parent = scope.getParent();
        Set<String> blockVariableNames = this.variableNames.get(scope);

        if (blockVariableNames != null && blockVariableNames.contains(name.getName())) {
            throw this.createRedeclaration(name);
        }

        if (scope.getKind() == ScriptScope.Kind.BLOCK && parent != null && parent.getKind() == ScriptScope.Kind.CATCH &&
            parent.findOwnBinding(name.getName()) != null) {
            throw this.createRedeclaration(name);
        }
    }

    private void bind(@NotNull ScriptBinding binding, @NotNull IdentifierNode name) {
        binding.addDeclaration(name);
        this.bindings.put(name, binding);
    }

    private boolean hasVariableConflict(@NotNull String name, @Nullable ScriptScope from, @NotNull ScriptScope variableScope) {
        for (ScriptScope scope = from; scope != null && scope != variableScope; scope = scope.getParent()) {
            ScriptBinding binding = scope.findOwnBinding(name);

            if (binding != null && conflictsWithVariable(binding)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Binds the plain function declarations of blocks of non-strict code also in their variable scope, as a {@code var} would, unless a
     * lexical declaration or a parameter of the name stands in the way.
     */
    private void hoistBlockFunctions() {
        for (FunctionNode function : this.blockFunctions) {
            IdentifierNode name = function.getName();

            if (name == null) {
                continue;
            }

            ScriptScope blockScope = this.findScope(function);
            ScriptScope variableScope = blockScope.findVariableScope();
            ScriptBinding blockBinding = blockScope.findOwnBinding(name.getName());

            if (blockBinding == null || this.hasVariableConflict(name.getName(), blockScope.getParent(), variableScope) ||
                this.isParameterName(name.getName(), variableScope)) {
                continue;
            }

            ScriptBinding binding = variableScope.findOwnBinding(name.getName());

            if (binding == null) {
                binding = variableScope.addBinding(name.getName(), ScriptBinding.Kind.HOISTED_FUNCTION);
            } else if (binding.getKind().isLexical()) {
                continue;
            }

            blockBinding.setHoistedFunction(binding);
        }
    }

    private boolean isParameterName(@NotNull String name, @NotNull ScriptScope variableScope) {
        ScriptScope scope = variableScope.getKind() == ScriptScope.Kind.FUNCTION_BODY ? variableScope.getParent() : variableScope;
        ScriptBinding binding = scope != null ? scope.findOwnBinding(name) : null;

        return binding != null && binding.getKind() == ScriptBinding.Kind.PARAMETER;
    }

    /**
     * Binds the name of each function expression inside the function, unless a parameter or a declaration of the function has the name.
     */
    private void bindExpressionNames() {
        for (FunctionNode function : this.namedExpressions) {
            IdentifierNode name = function.getName();
            ScriptScope scope = this.scopes.get(function);

            if (name != null && scope != null && scope.findOwnBinding(name.getName()) == null) {
                this.bind(scope.addBinding(name.getName(), ScriptBinding.Kind.FUNCTION_NAME), name);
            }
        }
    }

    /**
     * Resolves a referring name to the binding of the nearest scope that binds it; {@code arguments} binds the arguments object of the nearest
     * function that is not an arrow function.
     */
    private void resolveReference(@NotNull IdentifierNode identifier) {
        String name = identifier.getName();

        for (ScriptScope scope = this.findScope(identifier); scope != null; scope = scope.getParent()) {
            ScriptBinding binding = scope.findOwnBinding(name);

            if (binding == null && name.equals(ARGUMENTS_NAME) && scope.getKind() == ScriptScope.Kind.FUNCTION &&
                scope.getOwner() instanceof FunctionNode function && function.getKind() != FunctionNode.Kind.ARROW) {
                binding = scope.addBinding(name, ScriptBinding.Kind.ARGUMENTS);
            }

            if (binding != null) {
                binding.addReference(identifier);
                this.bindings.put(identifier, binding);

                return;
            }
        }

        this.undeclaredReferences.computeIfAbsent(name, ignored -> new ArrayList<>()).add(identifier);
    }

    /**
     * Marks the scopes around a direct call of {@code eval}.
     */
    private void markDirectEval(@NotNull CallNode call) {
        if (call.isConstruction() || call.isOptional() ||
            !(call.getCallee() instanceof IdentifierNode callee) || !callee.getName().equals(EVAL_NAME)) {
            return;
        }

        for (ScriptScope scope = this.findScope(call); scope != null; scope = scope.getParent()) {
            scope.markDirectEval();
        }
    }

    private @NotNull ScriptSyntaxException createRedeclaration(@NotNull IdentifierNode name) {
        return ScriptTokenizer.createError(this.source, name.getStart(), "Identifier '{0}' has already been declared", name.getName());
    }
}
