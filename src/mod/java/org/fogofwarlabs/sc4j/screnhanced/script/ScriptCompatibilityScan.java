package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptDeclarations.Member;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptDeclarations.ValueType;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptHook;
import org.fogofwarlabs.sc4j.screnhanced.script.syntax.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Scans the scripts of a package for the use of gameplay members, the members of the script API that change the game state
 * ({@link ScriptDeclarations}), to pick the compatibility mark of the map: {@link ScriptCompatibility#ENHANCED_ONLY} if the scripts use one or
 * cannot be judged, {@link ScriptCompatibility#COMPATIBLE} otherwise.
 * <p>
 * Each script is parsed ({@link ScriptParser}). A member access {@code value.name} or {@code value['name']}, called or not, and a destructured
 * property is a use of a gameplay member when the scan knows the type of the value and that type's member changes the game state, or, without
 * a known type, when the name is that of a gameplay member only. The type of a value follows the declarations from the globals, the
 * parameters of hooks, {@code new} of a declared interface and literals, through members, method results and array elements, and through
 * variables and properties of the scripts' own objects whose every assignment has the same type. A name that the scripts give their own
 * objects (an object literal property or an assignment {@code value.name = ...}) counts only on a value of a known type. A decision hook
 * ({@code onBefore...}) is a use too.
 * <p>
 * The scan cannot judge, and warns of, a gameplay name that a declaration also has without changing the game (such as {@code set} of
 * {@code Map}) on a value of an unknown type, a computed member {@code value[key]} of a value of a type with gameplay members or a computed
 * member called on a value of an unknown type, {@code with}, and a script that does not parse.
 */
public final class ScriptCompatibilityScan {
    private static final int MAXIMUM_SOURCE_LENGTH = 40;
    private static final @NotNull String SOURCE_ELLIPSIS = "...";
    private static final @NotNull String WHITESPACE = "\\s+";
    private static final @NotNull String HOOKS_INTERFACE = "Hooks";
    private static final @NotNull String OBJECT_TYPE = "Object";
    private static final @NotNull String ARRAY_TYPE = "Array";
    private static final @NotNull String STRING_TYPE = "String";
    private static final @NotNull String NUMBER_TYPE = "Number";
    private static final @NotNull String BOOLEAN_TYPE = "Boolean";
    private static final @NotNull String REGULAR_EXPRESSION_TYPE = "RegExp";
    private static final @NotNull String ASSIGNMENT_OPERATOR = "=";
    private static final @NotNull String OR_OPERATOR = "||";
    private static final @NotNull String AND_OPERATOR = "&&";
    /**
     * The most declarations of one gameplay name that a reason lists.
     */
    private static final int MAXIMUM_LISTED_MEMBERS = 3;

    /**
     * One reason of the scan: a script, a line and what it uses or what cannot be judged.
     */
    public static final class Reason {
        private final @NotNull String file;
        private final int line;

        private final @NotNull String text;

        private Reason(@NotNull String file, int line, @NotNull String text) {
            this.file = file;
            this.line = line;

            this.text = text;
        }

        /**
         * @return the script name relative to the script folder with {@code /} separators
         */
        public @NotNull String getFile() {
            return this.file;
        }

        /**
         * @return the line from {@code 1}
         */
        public int getLine() {
            return this.line;
        }

        /**
         * @return what the line uses, such as {@code Player.setMinerals}, or what cannot be judged
         */
        public @NotNull String getText() {
            return this.text;
        }

        /**
         * @return the reason as {@code file:line: text}
         */
        @Override
        public @NotNull String toString() {
            return this.file + ':' + this.line + ": " + this.text;
        }
    }

    /**
     * Scans the scripts of a package with the declarations of the script API.
     *
     * @param scriptPackage the script package
     * @return the created {@link ScriptCompatibilityScan} instance
     * @throws IOException if the declarations cannot be read
     */
    public static @NotNull ScriptCompatibilityScan scan(@NotNull ScriptPackage scriptPackage) throws IOException {
        return new ScriptCompatibilityScan(ScriptDeclarations.read(), scriptPackage.getScripts());
    }

    /**
     * Finds the name of a member access {@code value.name} or {@code value['name']}.
     *
     * @return the name, or {@code null} for a private or a computed member without a string
     */
    private static @Nullable String findMemberName(@NotNull MemberNode member) {
        return switch (member.getProperty()) {
            case IdentifierNode name when !member.isComputed() -> name.getName();
            case LiteralNode literal when member.isComputed() && literal.getKind() == LiteralNode.Kind.STRING -> literal.getValue();
            default -> null;
        };
    }

    /**
     * @return {@code true} if the node is the target of a plain assignment or of a compound one, {@code false} otherwise
     */
    private static boolean isAssigned(@NotNull SyntaxNode node) {
        return node.getParent() instanceof AssignmentNode assignment && assignment.getTarget() == node;
    }

    private static @NotNull List<Reason> sortReasons(@NotNull Collection<Reason> reasons) {
        List<Reason> sorted = new ArrayList<>(reasons);

        sorted.sort(Comparator.comparing(Reason::getFile).thenComparingInt(Reason::getLine));

        return List.copyOf(sorted);
    }


    private final @NotNull ScriptDeclarations declarations;
    /**
     * The parsed scripts by their program node.
     */
    private final @NotNull Map<ProgramNode, ScriptTree> trees;

    /**
     * The values assigned to each variable and to each property name of the scripts' own objects; {@code null} for an assignment whose value
     * the scan does not follow.
     */
    private final @NotNull Map<ScriptBinding, List<@Nullable SyntaxNode>> variableWrites;
    private final @NotNull Map<String, List<@Nullable SyntaxNode>> propertyWrites;
    private final @NotNull Map<FunctionNode, List<String>> hookParameterTypes;

    private final @NotNull Map<ScriptBinding, ValueType> variableTypes;
    private final @NotNull Map<String, ValueType> propertyTypes;
    private final @NotNull Set<Object> inferring;

    private final @NotNull Map<String, Reason> uses;
    private final @NotNull Map<String, Reason> warnings;

    /**
     * Creates a {@link ScriptCompatibilityScan} instance and scans the scripts.
     *
     * @param declarations the declarations of the script API
     * @param scripts      the UTF-8 scripts by name
     */
    ScriptCompatibilityScan(@NotNull ScriptDeclarations declarations, @NotNull Map<String, byte[]> scripts) {
        this.declarations = declarations;
        this.trees        = new HashMap<>();

        this.variableWrites     = new HashMap<>();
        this.propertyWrites     = new HashMap<>();
        this.hookParameterTypes = new HashMap<>();

        this.variableTypes = new HashMap<>();
        this.propertyTypes = new HashMap<>();
        this.inferring     = new HashSet<>();

        this.uses     = new LinkedHashMap<>();
        this.warnings = new LinkedHashMap<>();

        Map<String, ScriptTree> scriptTrees = new TreeMap<>();

        for (Map.Entry<String, byte[]> script : new TreeMap<>(scripts).entrySet()) {
            try {
                ScriptTree tree = ScriptParser.parse(new String(script.getValue(), StandardCharsets.UTF_8));

                scriptTrees.put(script.getKey(), tree);
                this.trees.put(tree.getProgram(), tree);
            } catch (ScriptSyntaxException exception) {
                this.addWarning(script.getKey(), exception.getLine(), "the script cannot be read: " + exception.getMessage());
            }
        }

        for (Map.Entry<String, ScriptTree> tree : scriptTrees.entrySet()) {
            this.collectWrites(tree.getKey(), tree.getValue());
        }

        for (Map.Entry<String, ScriptTree> tree : scriptTrees.entrySet()) {
            this.checkUses(tree.getKey(), tree.getValue());
        }
    }

    /**
     * @return {@link ScriptCompatibility#ENHANCED_ONLY} if the scripts use a gameplay member or cannot be judged, {@link ScriptCompatibility#COMPATIBLE} otherwise
     */
    public @NotNull ScriptCompatibility getCompatibility() {
        return this.uses.isEmpty() && this.warnings.isEmpty() ? ScriptCompatibility.COMPATIBLE : ScriptCompatibility.ENHANCED_ONLY;
    }

    /**
     * @return the uses of gameplay members, the first line of each member, by script and line
     */
    public @NotNull List<@NotNull Reason> getUses() {
        return sortReasons(this.uses.values());
    }

    /**
     * @return what the scan cannot judge, by script and line
     */
    public @NotNull List<@NotNull Reason> getWarnings() {
        return sortReasons(this.warnings.values());
    }

    private void addUse(@NotNull String scriptName, @NotNull SyntaxNode node, @NotNull String text) {
        this.uses.putIfAbsent(text, new Reason(scriptName, node.getLine(), text));
    }

    private void addWarning(@NotNull String scriptName, int line, @NotNull String text) {
        this.warnings.putIfAbsent(scriptName + ':' + text, new Reason(scriptName, line, text));
    }

    /**
     * Finds the parsed script that holds a node.
     */
    private @NotNull ScriptTree findTree(@NotNull SyntaxNode node) {
        SyntaxNode root = node;

        while (root.getParent() != null) {
            root = root.getParent();
        }

        ScriptTree tree = this.trees.get(root);

        if (tree == null) {
            throw Exceptions.newIllegalStateException("A node of no scanned script.");
        }

        return tree;
    }

    private @Nullable ScriptBinding findBinding(@NotNull IdentifierNode name) {
        return this.findTree(name).findBinding(name);
    }

    /**
     * @return the source of a node with its whitespace runs as one space, at most {@value #MAXIMUM_SOURCE_LENGTH} characters and an ellipsis
     */
    private @NotNull String shorten(@NotNull SyntaxNode node) {
        String source = this.findTree(node).getSource().substring(node.getStart(), node.getEnd()).replaceAll(WHITESPACE, " ").strip();

        return source.length() <= MAXIMUM_SOURCE_LENGTH ? source : source.substring(0, MAXIMUM_SOURCE_LENGTH) + SOURCE_ELLIPSIS;
    }

    /**
     * Collects the assignments of variables and of properties of the scripts' own objects, the hooks with their parameter types, and the
     * decision hooks as uses.
     */
    private void collectWrites(@NotNull String scriptName, @NotNull ScriptTree tree) {
        tree.getProgram().visit(node -> {
            switch (node) {
                case DeclaratorNode declarator when declarator.getTarget() instanceof IdentifierNode name -> {
                    if (declarator.getInitializer() != null) {
                        this.addVariableWrite(name, declarator.getInitializer());
                    }

                    this.collectHook(scriptName, name.getName(), declarator.getInitializer());
                }
                case DeclaratorNode declarator -> this.addUnknownWrites(declarator.getTarget());
                case AssignmentNode assignment -> this.collectAssignment(scriptName, assignment);
                case UpdateNode update -> this.addUnknownWrites(update.getOperand());
                case ForInNode loop -> this.addUnknownWrites(loop.getLeft());
                case PropertyNode property when property.getParent() instanceof ObjectNode literal && !literal.isPattern() -> {
                    String name = property.findKeyName();

                    if (name != null) {
                        this.propertyWrites.computeIfAbsent(name, key -> new ArrayList<>()).add(property.getValue());
                        this.collectHook(scriptName, name, property.getValue());
                    }
                }
                case FunctionNode function when function.getName() != null && function.getKind() == FunctionNode.Kind.DECLARATION &&
                                                function.getParent() instanceof ProgramNode -> {
                    this.collectHook(scriptName, function.getName().getName(), function);
                }
                default -> {
                }
            }

            return true;
        });
    }

    private void collectAssignment(@NotNull String scriptName, @NotNull AssignmentNode assignment) {
        SyntaxNode target = assignment.getTarget();
        SyntaxNode value = assignment.getOperator().equals(ASSIGNMENT_OPERATOR) ? assignment.getValue() : null;

        switch (target) {
            case IdentifierNode name -> {
                this.addVariableWrite(name, value);
                this.collectHook(scriptName, name.getName(), assignment.getValue());
            }
            case MemberNode member when findMemberName(member) != null -> {
                String name = findMemberName(member);

                this.propertyWrites.computeIfAbsent(name, key -> new ArrayList<>()).add(value);

                if (!member.isComputed()) {
                    this.collectHook(scriptName, name, assignment.getValue());
                }
            }
            default -> this.addUnknownWrites(target);
        }
    }

    private void addVariableWrite(@NotNull IdentifierNode name, @Nullable SyntaxNode value) {
        ScriptBinding binding = this.findBinding(name);

        if (binding != null) {
            this.variableWrites.computeIfAbsent(binding, key -> new ArrayList<>()).add(value);
        }
    }

    /**
     * Marks the variables a node writes without a followed value: a name, or the names of a pattern or a declaration.
     */
    private void addUnknownWrites(@Nullable SyntaxNode target) {
        List<IdentifierNode> names = new ArrayList<>();

        if (target instanceof VariableNode variable) {
            for (DeclaratorNode declarator : variable.getDeclarators()) {
                ScriptSyntaxUtils.collectTargetNames(declarator.getTarget(), names);
            }
        } else if (target != null) {
            ScriptSyntaxUtils.collectTargetNames(target, names);
        }

        for (IdentifierNode name : names) {
            this.addVariableWrite(name, null);
        }
    }

    /**
     * Records a function bound to a hook name: its parameters get the hook's parameter types, and a decision hook is a use.
     */
    private void collectHook(@NotNull String scriptName, @NotNull String name, @Nullable SyntaxNode value) {
        ScriptHook hook = ScriptHook.findByFunctionName(name);

        if (hook == null || !(value instanceof FunctionNode function)) {
            return;
        }

        List<Member> members = this.declarations.findMembers(new ValueType(List.of(HOOKS_INTERFACE), null), name);

        if (!members.isEmpty()) {
            this.hookParameterTypes.put(function, members.getFirst().getParameterTypes());
        }

        if (hook.isDecision()) {
            this.addUse(scriptName, function, name + ", a decision hook");
        }
    }

    /**
     * Checks the member accesses, the computed members and the {@code with} statements of a script.
     */
    private void checkUses(@NotNull String scriptName, @NotNull ScriptTree tree) {
        tree.getProgram().visit(node -> {
            switch (node) {
                case MemberNode member when findMemberName(member) != null && !isAssigned(member) -> {
                    this.checkMember(scriptName, member.getObject(), findMemberName(member), member);
                }
                case MemberNode member when member.isComputed() && !(member.getProperty() instanceof LiteralNode literal &&
                                                                     (literal.getKind() == LiteralNode.Kind.STRING ||
                                                                      literal.getKind() == LiteralNode.Kind.NUMBER)) -> {
                    this.checkComputedMember(scriptName, member);
                }
                case ObjectNode literal when literal.isPattern() -> this.checkDestructuring(scriptName, literal);
                case WithNode statement -> this.addWarning(scriptName, statement.getLine(), "with cannot be checked");
                default -> {
                }
            }

            return true;
        });
    }

    private void checkMember(@NotNull String scriptName, @Nullable SyntaxNode receiver, @NotNull String name, @NotNull SyntaxNode node) {
        List<Member> gameplayMembers = this.declarations.getGameplayMembers().get(name);

        if (gameplayMembers == null) {
            return;
        }

        ValueType type = receiver == null ? null : this.inferType(receiver);

        if (type != null) {
            List<Member> members = this.declarations.findMembers(type, name);

            for (Member member : members) {
                if (member.isGameplay()) {
                    this.addUse(scriptName, node, member.toString());

                    return;
                }
            }

            return;
        }

        if (this.declarations.isDeclaredOtherwise(name)) {
            String target = receiver == null ? name : this.shorten(receiver) + '.' + name;

            this.addWarning(scriptName, node.getLine(), target + " cannot be checked: the type of the value is not known");
        } else if (!this.propertyWrites.containsKey(name)) {
            List<String> listed = new ArrayList<>();

            for (Member member : gameplayMembers.subList(0, Math.min(gameplayMembers.size(), MAXIMUM_LISTED_MEMBERS))) {
                listed.add(member.toString());
            }

            this.addUse(scriptName, node, String.join(" or ", listed));
        }
    }

    private void checkComputedMember(@NotNull String scriptName, @NotNull MemberNode member) {
        ValueType type = this.inferType(member.getObject());
        boolean called = member.getParent() instanceof CallNode call && call.getCallee() == member;

        if (type != null ? this.declarations.hasGameplayMembers(type) : called) {
            this.addWarning(scriptName, member.getLine(), this.shorten(member) + " cannot be checked: a computed member");
        }
    }

    private void checkDestructuring(@NotNull String scriptName, @NotNull ObjectNode literal) {
        SyntaxNode source = switch (literal.getParent()) {
            case DeclaratorNode declarator when declarator.getTarget() == literal -> declarator.getInitializer();
            case AssignmentNode assignment when assignment.getTarget() == literal -> assignment.getValue();
            case null, default -> null;
        };

        for (SyntaxNode element : literal.getProperties()) {
            String name = element instanceof PropertyNode property ? property.findKeyName() : null;

            if (name != null) {
                this.checkMember(scriptName, source, name, element);
            }
        }
    }

    /**
     * Infers the type of an expression.
     *
     * @return the type, or {@code null} if the scan cannot follow it
     */
    private @Nullable ValueType inferType(@NotNull SyntaxNode node) {
        return switch (node) {
            case ParenthesizedNode expression -> this.inferType(expression.getExpression());
            case IdentifierNode name -> this.inferName(name);
            case MemberNode member when !member.isComputed() && member.getProperty() instanceof IdentifierNode property -> {
                yield this.inferMember(this.inferType(member.getObject()), property.getName());
            }
            case MemberNode member when member.isComputed() -> this.inferElement(member);
            case CallNode call when call.isConstruction() -> this.inferConstruction(call);
            case CallNode call -> this.inferCall(call);
            case AssignmentNode assignment when assignment.getOperator().equals(ASSIGNMENT_OPERATOR) -> this.inferType(assignment.getValue());
            case ConditionalNode expression -> this.inferSame(expression.getConsequent(), expression.getAlternate());
            case BinaryNode expression when expression.getOperator().equals(OR_OPERATOR) || expression.getOperator().equals(AND_OPERATOR) -> {
                yield this.inferSame(expression.getLeft(), expression.getRight());
            }
            case ObjectNode ignored -> this.createType(OBJECT_TYPE);
            case ArrayNode ignored -> this.createType(ARRAY_TYPE);
            case TemplateNode template when template.getTag() == null -> this.createType(STRING_TYPE);
            case LiteralNode literal -> switch (literal.getKind()) {
                case STRING -> this.createType(STRING_TYPE);
                case NUMBER -> this.createType(NUMBER_TYPE);
                case REGEXP -> this.createType(REGULAR_EXPRESSION_TYPE);
                case BOOLEAN -> this.createType(BOOLEAN_TYPE);
                case BIGINT, NULL -> null;
            };
            case FunctionNode ignored -> this.createType(ScriptDeclarations.FUNCTION_TYPE);
            default -> null;
        };
    }

    private @NotNull ValueType createType(@NotNull String interfaceName) {
        return new ValueType(List.of(interfaceName), null);
    }

    private @Nullable ValueType inferSame(@NotNull SyntaxNode first, @NotNull SyntaxNode second) {
        ValueType type = this.inferType(first);

        return type != null && type.equals(this.inferType(second)) ? type : null;
    }

    private @Nullable ValueType inferName(@NotNull IdentifierNode name) {
        ScriptBinding binding = this.findBinding(name);

        if (binding == null) {
            Member global = this.declarations.findGlobal(name.getName());

            if (global == null) {
                return null;
            }

            return global.isMethod() ? this.createType(ScriptDeclarations.FUNCTION_TYPE) : this.declarations.resolveType(global.getType());
        }

        if (binding.getKind() == ScriptBinding.Kind.PARAMETER) {
            return this.inferParameter(binding);
        }

        List<SyntaxNode> writes = this.variableWrites.getOrDefault(binding, List.of());

        if (writes.isEmpty()) {
            boolean function = binding.getKind() == ScriptBinding.Kind.FUNCTION || binding.getKind() == ScriptBinding.Kind.FUNCTION_NAME ||
                               binding.getKind() == ScriptBinding.Kind.HOISTED_FUNCTION;

            return function ? this.createType(ScriptDeclarations.FUNCTION_TYPE) : null;
        }

        return this.inferWrites(binding, writes, this.variableTypes);
    }

    private @Nullable ValueType inferParameter(@NotNull ScriptBinding binding) {
        if (!(binding.getScope().getOwner() instanceof FunctionNode function)) {
            return null;
        }

        List<String> types = this.hookParameterTypes.get(function);
        List<SyntaxNode> parameters = function.getParameters();

        if (types == null) {
            return null;
        }

        for (int index = 0; index < parameters.size() && index < types.size(); index++) {
            if (parameters.get(index) instanceof IdentifierNode parameter && parameter.getName().equals(binding.getName())) {
                return this.declarations.resolveType(types.get(index));
            }
        }

        return null;
    }

    /**
     * Infers the type that every assignment of a variable or a property gives it.
     *
     * @return the type of every assignment, or {@code null} if one is not followed or two differ
     */
    private <K> @Nullable ValueType inferWrites(@NotNull K key, @NotNull List<@Nullable SyntaxNode> writes, @NotNull Map<K, ValueType> cache) {
        if (cache.containsKey(key)) {
            return cache.get(key);
        }

        if (!this.inferring.add(key)) {
            return null;
        }

        ValueType type = null;

        for (SyntaxNode write : writes) {
            ValueType writeType = write == null ? null : this.inferType(write);

            if (writeType == null || type != null && !type.equals(writeType)) {
                type = null;

                break;
            }

            type = writeType;
        }

        this.inferring.remove(key);
        cache.put(key, type);

        return type;
    }

    private @Nullable ValueType inferMember(@Nullable ValueType target, @NotNull String name) {
        if (target != null) {
            List<Member> members = this.declarations.findMembers(target, name);

            if (!members.isEmpty()) {
                Member member = members.getFirst();

                return member.isMethod() ? this.createType(ScriptDeclarations.FUNCTION_TYPE) : this.declarations.resolveType(member.getType());
            }
        }

        List<SyntaxNode> writes = this.propertyWrites.get(name);

        if (writes == null || this.declarations.isDeclaredName(name)) {
            return null;
        }

        return this.inferWrites(name, writes, this.propertyTypes);
    }

    private @Nullable ValueType inferElement(@NotNull MemberNode member) {
        if (member.getProperty() instanceof LiteralNode literal && literal.getKind() == LiteralNode.Kind.STRING) {
            return this.inferMember(this.inferType(member.getObject()), literal.getValue());
        }

        ValueType target = this.inferType(member.getObject());

        return target == null ? null : target.getElementType();
    }

    private @Nullable ValueType inferCall(@NotNull CallNode call) {
        if (call.getCallee() instanceof MemberNode member && !member.isComputed() && member.getProperty() instanceof IdentifierNode property) {
            ValueType target = this.inferType(member.getObject());
            List<Member> members = target == null ? List.of() : this.declarations.findMembers(target, property.getName());

            return members.isEmpty() || !members.getFirst().isMethod() ? null : this.declarations.resolveType(members.getFirst().getType());
        }

        if (call.getCallee() instanceof IdentifierNode name && this.findBinding(name) == null) {
            Member global = this.declarations.findGlobal(name.getName());

            return global == null || !global.isMethod() ? null : this.declarations.resolveType(global.getType());
        }

        return null;
    }

    private @Nullable ValueType inferConstruction(@NotNull CallNode call) {
        if (!(call.getCallee() instanceof IdentifierNode name)) {
            return null;
        }

        if (this.findBinding(name) != null) {
            return this.createType(OBJECT_TYPE);
        }

        return this.declarations.isInterface(name.getName()) ? this.createType(name.getName()) : null;
    }
}
