package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.screnhanced.script.syntax.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Finds the names of a module's top level ({@link ScriptModule}).
 * <p>
 * The module-local names are the names that a module assigns without declaring them, outside strict code and outside a {@code with}
 * statement, with {@code =} or as the variable of a {@code for}-{@code in} or {@code for}-{@code of} loop, and the names of the properties its
 * top-level {@code this} gets with {@code =}; neither a declared name, a parameter of the module wrapper nor a global counts. They belong to
 * the module, as the module's own top-level names and the hook names do. A top-level name and a module-local name must not start with
 * {@value #RESERVED_PREFIX}, which the module wrapper uses.
 */
public final class ScriptModuleNameUtils {
    /**
     * The prefix of the names of the module wrapper.
     */
    public static final @NotNull String RESERVED_PREFIX = "__sc4j";

    /**
     * The parameters of the module wrapper: the names that each module has besides the hook names.
     */
    public static final @NotNull Set<String> PARAMETER_NAMES = Set.of("module", "exports", "require", "log", "defineHooks");

    private static final @NotNull String ASSIGNMENT_OPERATOR = "=";

    /**
     * The names that are no variable of the module: the {@code arguments} of the module body, and the names strict code cannot assign.
     */
    private static final @NotNull Set<String> EXCLUDED_NAMES = Set.of("arguments", "eval", "let", "await");

    /**
     * Finds the module-local names of a module.
     *
     * @param tree        the syntax tree of the module
     * @param globalNames the names of the globals
     * @return the names in source order
     */
    public static @NotNull Set<@NotNull String> findModuleLocalNames(@NotNull ScriptTree tree, @NotNull Set<String> globalNames) {
        Set<String> names = new LinkedHashSet<>();

        for (IdentifierNode name : findModuleLocalCandidates(tree)) {
            if (!globalNames.contains(name.getName())) {
                names.add(name.getName());
            }
        }

        return names;
    }

    /**
     * Finds the first top-level name or module-local name of a module that starts with {@value #RESERVED_PREFIX}.
     *
     * @param tree the syntax tree of the module
     * @return the name, or {@code null} if the module has none
     */
    public static @Nullable IdentifierNode findReservedName(@NotNull ScriptTree tree) {
        IdentifierNode first = null;

        for (ScriptBinding binding : tree.getRootScope().getBindings().values()) {
            ScriptBinding declared = binding.getHoistedFunction() != null ? binding.getHoistedFunction() : binding;

            if (binding.getName().startsWith(RESERVED_PREFIX) && !declared.getDeclarations().isEmpty()) {
                first = findFirst(first, declared.getDeclarations().getFirst());
            }
        }

        for (IdentifierNode name : findModuleLocalCandidates(tree)) {
            if (name.getName().startsWith(RESERVED_PREFIX)) {
                first = findFirst(first, name);
            }
        }

        return first;
    }

    private static @NotNull IdentifierNode findFirst(@Nullable IdentifierNode first, @NotNull IdentifierNode name) {
        return first == null || name.getStart() < first.getStart() ? name : first;
    }

    /**
     * Finds the names of the module-local assignments of a module, globals included, by their first assignment in source order.
     */
    private static @NotNull Iterable<IdentifierNode> findModuleLocalCandidates(@NotNull ScriptTree tree) {
        Map<String, ScriptBinding> rootBindings = tree.getRootScope().getBindings();
        Map<String, IdentifierNode> names = new LinkedHashMap<>();

        tree.getProgram().visit(node -> {
            switch (node) {
                case AssignmentNode assignment when assignment.getOperator().equals(ASSIGNMENT_OPERATOR) -> {
                    addAssignedNames(tree, assignment.getTarget(), names);
                    addThisPropertyName(assignment.getTarget(), names);
                }
                case ForInNode loop -> addAssignedNames(tree, loop.getLeft(), names);
                default -> {
                }
            }

            return true;
        });

        names.keySet().removeIf(name -> rootBindings.containsKey(name) || PARAMETER_NAMES.contains(name) || EXCLUDED_NAMES.contains(name));

        return names.values();
    }

    /**
     * Adds the names in the target of an assignment that no binding of the script declares, outside strict code and {@code with} statements:
     * a name, or the names of an array or object pattern.
     */
    private static void addAssignedNames(@NotNull ScriptTree tree, @NotNull SyntaxNode target, @NotNull Map<String, IdentifierNode> names) {
        List<IdentifierNode> targetNames = new ArrayList<>();

        ScriptSyntaxUtils.collectTargetNames(target, targetNames);

        for (IdentifierNode name : targetNames) {
            if (name.getRole() == IdentifierNode.Role.REFERENCE && tree.findBinding(name) == null && !isInStrictOrWith(tree.findScope(name))) {
                names.putIfAbsent(name.getName(), name);
            }
        }
    }

    /**
     * @return {@code true} if the code of a scope is strict or inside a {@code with} statement, {@code false} otherwise
     */
    private static boolean isInStrictOrWith(@NotNull ScriptScope scope) {
        if (scope.isStrict()) {
            return true;
        }

        for (ScriptScope around = scope; around != null; around = around.getParent()) {
            if (around.getKind() == ScriptScope.Kind.WITH) {
                return true;
            }
        }

        return false;
    }

    /**
     * Adds the name of a property of the top-level {@code this} that an assignment target names, unless strict code reserves it.
     */
    private static void addThisPropertyName(@NotNull SyntaxNode target, @NotNull Map<String, IdentifierNode> names) {
        if (!(target instanceof MemberNode member) || member.isComputed() || !(member.getObject() instanceof KeywordNode keyword) ||
            keyword.getKind() != KeywordNode.Kind.THIS || !(member.getProperty() instanceof IdentifierNode property) ||
            ScriptParser.isReservedWord(property.getName())) {
            return;
        }

        for (SyntaxNode parent = member.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof FunctionNode function && function.getKind() != FunctionNode.Kind.ARROW ||
                parent instanceof ClassMemberNode classMember && (classMember.getKind() == ClassMemberNode.Kind.FIELD ||
                                                                  classMember.getKind() == ClassMemberNode.Kind.STATIC_BLOCK)) {
                return;
            }
        }

        names.putIfAbsent(property.getName(), property);
    }


    private ScriptModuleNameUtils() {
    }
}
