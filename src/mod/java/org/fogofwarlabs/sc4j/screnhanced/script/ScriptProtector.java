package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptHook;
import org.fogofwarlabs.sc4j.screnhanced.script.syntax.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Protects the scripts of a protected map ({@code pack --protect}): the text of a script becomes short and hard to read and runs as the
 * original does.
 * <p>
 * The protector parses a script ({@link ScriptParser}), writes its tokens without the comments and without every whitespace that does not
 * separate two tokens, and renames the variables, parameters, functions, classes and catch variables that a function or a scope inside a
 * function declares, with their uses, to short names. It keeps every name that the runtime or another module looks up by name: the
 * declarations at the top level of a module (hooks, module variables and functions), {@code module.exports}, {@code exports} and
 * {@code require}, the globals and the script API, property names, labels and the text of literals. A shorthand property keeps its property
 * name ({@code {count}} becomes {@code {count:a}}).
 * <p>
 * No name is renamed in a scope that holds or encloses a {@code with} statement or a direct {@code eval} call, nor inside a {@code with}
 * statement. A catch variable that has the name of a variable visible at the catch clause keeps its name, as does that variable. A function
 * declared in a block of non-strict code keeps its name, as do the bindings of that name in the scopes from the block to its function, and no
 * binding of those scopes gets that name. The body of a function with a parameter that is not a plain name and the block of a catch clause
 * give no binding a name of their parameters.
 * <p>
 * The protected text keeps the line of every token: each protected line holds tokens of one original line only, and a line break between two
 * tokens, also one inside a comment, stays one line break; a protected line number maps to one original line ({@link #getLines()}). The
 * protector parses the protected text again and refuses a result whose tokens differ from the original beyond
 * the given names or whose names refer to other bindings than the original names.
 */
public final class ScriptProtector {
    /**
     * The first characters of a given name.
     */
    private static final @NotNull String NAME_START_CHARACTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ_";
    private static final @NotNull String NAME_PART_CHARACTERS = NAME_START_CHARACTERS + "0123456789";
    /**
     * The names besides the reserved words ({@link ScriptParser#isReservedWord}) that the protector never gives: contextual keywords, the
     * reserved words of older editions, and names with a meaning of their own.
     */
    private static final @NotNull Set<String> AVOIDED_NAMES = Set.of(
            "await", "async", "of", "get", "set", "abstract", "boolean", "byte", "char", "double", "final", "float", "goto", "int", "long",
            "native", "short", "synchronized", "throws", "transient", "volatile", "arguments", "eval", "undefined", "NaN", "Infinity"
    );

    /**
     * The characters next to which no whitespace is needed: they form no longer token with any neighbour.
     */
    private static final @NotNull String SEPARATOR_CHARACTERS = "(){}[];,";
    /**
     * The comment delimiters: like the punctuators ({@link ScriptSyntaxUtils#PUNCTUATORS}), two punctuator characters that are next to each
     * other in one of them keep a space.
     */
    private static final @NotNull List<String> COMMENT_DELIMITERS = List.of("//", "/*", "*/", "<!--", "-->");
    private static final @NotNull Set<String> JOINED_PAIRS = createJoinedPairs();

    private static final @NotNull String SHORTHAND_SEPARATOR = ":";
    private static final char SPACE = ' ';
    private static final char LINE_BREAK = '\n';
    private static final char CARRIAGE_RETURN = '\r';
    private static final char ESCAPE = '\\';

    /**
     * A token that the protected text must hold: its kind, its text and the original line of its token.
     */
    private static final class ExpectedToken {
        private final @NotNull ScriptTokenKind kind;
        private final @NotNull String text;
        private final int line;

        private ExpectedToken(@NotNull ScriptTokenKind kind, @NotNull String text, int line) {
            this.kind = kind;
            this.text = text;
            this.line = line;
        }
    }

    /**
     * Protects a script.
     *
     * @param scriptName the script name, used in messages
     * @param source     the script text
     * @return the protector with the protected text, its lines and the given names
     * @throws IOException if the script has a syntax error, or the protected text does not parse to the same program
     */
    public static @NotNull ScriptProtector protect(@NotNull String scriptName, @NotNull String source) throws IOException {
        ScriptProtector protector = new ScriptProtector(scriptName, parse(scriptName, source));

        protector.run();

        return protector;
    }

    /**
     * Protects every script of a package and adds their maps to a source map.
     *
     * @param scriptPackage the package
     * @param sourceMap     receives the map of each script
     * @return the package with the protected scripts, the same manifest and the same resources
     * @throws IOException if a script cannot be protected ({@link #protect})
     */
    public static @NotNull ScriptPackage protectPackage(@NotNull ScriptPackage scriptPackage, @NotNull ScriptSourceMap sourceMap) throws IOException {
        Map<String, byte[]> scripts = new LinkedHashMap<>();

        for (Map.Entry<String, byte[]> script : scriptPackage.getScripts().entrySet()) {
            ScriptProtector protector = protect(script.getKey(), new String(script.getValue(), StandardCharsets.UTF_8));

            scripts.put(script.getKey(), protector.getText().getBytes(StandardCharsets.UTF_8));
            sourceMap.addScript(script.getKey(), protector.getLines(), protector.getRenames());
        }

        return ScriptPackage.create(scriptPackage.getManifest(), scripts, scriptPackage.getResources());
    }

    private static @NotNull Set<String> createJoinedPairs() {
        Set<String> pairs = new HashSet<>();
        List<String> tokens = new ArrayList<>(ScriptSyntaxUtils.PUNCTUATORS);

        tokens.addAll(COMMENT_DELIMITERS);

        for (String token : tokens) {
            for (int index = 0; index + 1 < token.length(); index++) {
                pairs.add(token.substring(index, index + 2));
            }
        }

        return Set.copyOf(pairs);
    }

    /**
     * Parses a script.
     *
     * @throws IOException if the script has a syntax error
     */
    private static @NotNull ScriptTree parse(@NotNull String scriptName, @NotNull String source) throws IOException {
        try {
            return ScriptParser.parse(source);
        } catch (ScriptSyntaxException exception) {
            throw Exceptions.newIOException(exception, "The script {0} cannot be protected: {1} (line {2})", scriptName, exception.getMessage(),
                                            exception.getLine());
        }
    }

    /**
     * @return {@code true} if the protector never gives the name, {@code false} otherwise
     */
    private static boolean isAvoidedName(@NotNull String name) {
        return ScriptParser.isReservedWord(name) || AVOIDED_NAMES.contains(name);
    }

    /**
     * @return {@code true} if the character may be part of a name or a number, {@code false} if it is a punctuator or a quote
     */
    private static boolean isNamePart(char character) {
        return Character.isUnicodeIdentifierPart(character) || character == '$' || character == ESCAPE || Character.isSurrogate(character);
    }

    /**
     * @return {@code true} if two tokens need a space between them to stay two tokens, {@code false} otherwise
     */
    private static boolean needsSpace(@NotNull ScriptToken previous, char left, char right) {
        if (previous.getKind() == ScriptTokenKind.REGEXP && isNamePart(right)) {
            // A name right after a regular expression would read as its flags.
            return true;
        }

        if (SEPARATOR_CHARACTERS.indexOf(left) >= 0 || SEPARATOR_CHARACTERS.indexOf(right) >= 0) {
            return false;
        }

        boolean leftNamePart = isNamePart(left);
        boolean rightNamePart = isNamePart(right);

        if (leftNamePart && rightNamePart) {
            return true;
        }

        if (leftNamePart || rightNamePart) {
            // A number and a dot: "1 .x" must not become the number "1.".
            return left == '.' && Character.isDigit(right) || right == '.' && Character.isDigit(left);
        }

        return JOINED_PAIRS.contains(String.valueOf(left) + right);
    }

    /**
     * Creates the given name of an index: the names of one character first, then those of two, and so on.
     */
    private static @NotNull String createName(int index) {
        StringBuilder name = new StringBuilder();
        int rest = index / NAME_START_CHARACTERS.length();

        name.append(NAME_START_CHARACTERS.charAt(index % NAME_START_CHARACTERS.length()));

        while (rest > 0) {
            rest--;
            name.append(NAME_PART_CHARACTERS.charAt(rest % NAME_PART_CHARACTERS.length()));
            rest /= NAME_PART_CHARACTERS.length();
        }

        return name.toString();
    }

    /**
     * @return {@code true} if the scope is a function, the body or a static block of a class, or inside one, {@code false} otherwise
     */
    private static boolean isInFunction(@NotNull ScriptScope scope) {
        for (ScriptScope current = scope; current != null; current = current.getParent()) {
            if (current.getKind() == ScriptScope.Kind.FUNCTION || current.getKind() == ScriptScope.Kind.FUNCTION_BODY ||
                current.getKind() == ScriptScope.Kind.STATIC_BLOCK) {
                return true;
            }
        }

        return false;
    }

    /**
     * Finds the scope whose names a scope must not declare beside its own: the function scope of a function body scope and the catch scope
     * of the block of a catch clause, or the other way round.
     *
     * @return the scope, or {@code null} if the scope has none
     */
    private static @Nullable ScriptScope findLinkedScope(@NotNull ScriptScope scope) {
        ScriptScope parent = scope.getParent();

        if (parent != null && (scope.getKind() == ScriptScope.Kind.FUNCTION_BODY ||
                               scope.getKind() == ScriptScope.Kind.BLOCK && parent.getKind() == ScriptScope.Kind.CATCH)) {
            return parent;
        }

        for (ScriptScope child : scope.getChildren()) {
            boolean functionBody = scope.getKind() == ScriptScope.Kind.FUNCTION && child.getKind() == ScriptScope.Kind.FUNCTION_BODY;
            boolean catchBlock = scope.getKind() == ScriptScope.Kind.CATCH && scope.getOwner() instanceof CatchNode catchNode &&
                                 child.getOwner() == catchNode.getBody();

            if (functionBody || catchBlock) {
                return child;
            }
        }

        return null;
    }

    /**
     * @return the names that declare or refer to a binding, in source order
     */
    private static @NotNull List<IdentifierNode> listNames(@NotNull ScriptBinding binding) {
        List<IdentifierNode> names = new ArrayList<>(binding.getDeclarations());

        names.addAll(binding.getReferences());
        names.sort(Comparator.comparingInt(SyntaxNode::getStart));

        return names;
    }

    /**
     * @return the offset of the first name of a binding, or {@link Integer#MAX_VALUE} for a binding without names
     */
    private static int getFirstPosition(@NotNull ScriptBinding binding) {
        List<IdentifierNode> names = listNames(binding);

        return names.isEmpty() ? Integer.MAX_VALUE : names.getFirst().getStart();
    }

    /**
     * Lists the names of a tree that declare or refer to a variable, in visiting order.
     */
    private static @NotNull List<IdentifierNode> listVariableNames(@NotNull ScriptTree tree) {
        List<IdentifierNode> names = new ArrayList<>();

        tree.getProgram().visit(node -> {
            if (node instanceof IdentifierNode identifier &&
                (identifier.getRole() == IdentifierNode.Role.REFERENCE || identifier.getRole() == IdentifierNode.Role.DECLARATION)) {
                names.add(identifier);
            }

            return true;
        });

        return names;
    }

    /**
     * Checks whether a binding is the name of a function expression that nothing refers to. The name of a function expression with a parameter
     * or declaration of the same name has no binding, and it gains one where that name is renamed.
     *
     * @return {@code true} if the binding is the name of a function expression that nothing refers to, {@code false} otherwise
     */
    private static boolean isUnusedExpressionName(@NotNull ScriptBinding binding) {
        return binding.getKind() == ScriptBinding.Kind.FUNCTION_NAME && binding.getReferences().isEmpty();
    }


    private final @NotNull String scriptName;
    private final @NotNull ScriptTree tree;

    /**
     * The scopes of the tree, each before the scopes inside it.
     */
    private final @NotNull List<ScriptScope> scopes;
    /**
     * The scopes between each name of a binding and the scope of the binding, which the binding's names pass.
     */
    private final @NotNull Map<ScriptBinding, Set<ScriptScope>> passedScopes;
    /**
     * The scopes that the references to each global pass.
     */
    private final @NotNull Map<String, Set<ScriptScope>> globalPassedScopes;
    /**
     * The names that no renamed binding of a scope may get.
     */
    private final @NotNull Map<ScriptScope, Set<String>> reservedNames;

    /**
     * The scopes in which no name is renamed.
     */
    private final @NotNull Set<ScriptScope> fixedScopes;
    private final @NotNull Set<ScriptBinding> keptBindings;
    private final @NotNull Set<ScriptBinding> renamedBindings;
    private final @NotNull Map<ScriptBinding, String> newNames;

    private @NotNull String text;
    private int @NotNull [] lines;
    private @NotNull List<ScriptSourceMap.Rename> renames;

    /**
     * Creates a {@link ScriptProtector} instance that has not protected the script yet.
     *
     * @param scriptName the script name
     * @param tree       the parsed script
     */
    private ScriptProtector(@NotNull String scriptName, @NotNull ScriptTree tree) {
        this.scriptName = scriptName;
        this.tree       = tree;

        this.scopes             = tree.getRootScope().collectScopes();
        this.passedScopes       = new HashMap<>();
        this.globalPassedScopes = new HashMap<>();
        this.reservedNames      = new HashMap<>();

        this.fixedScopes     = new HashSet<>();
        this.keptBindings    = new HashSet<>();
        this.renamedBindings = new HashSet<>();
        this.newNames        = new HashMap<>();

        this.text    = tree.getSource();
        this.lines   = new int[0];
        this.renames = List.of();
    }

    /**
     * @return the protected text
     */
    public @NotNull String getText() {
        return this.text;
    }

    /**
     * @return the original line of each protected line: element {@code i} for the protected line {@code i + 1}; the array is not copied
     */
    public int @NotNull [] getLines() {
        return this.lines;
    }

    /**
     * @return the names the protector gave, by original line
     */
    public @NotNull List<ScriptSourceMap.Rename> getRenames() {
        return this.renames;
    }


    private void run() throws IOException {
        this.collectPassedScopes();
        this.fixDynamicScopes();
        this.selectRenamable();
        this.assignNames();

        Map<ScriptToken, String> replacements = this.createReplacements();
        List<ExpectedToken> expectedTokens = this.write(replacements);

        this.check(expectedTokens);
    }

    /**
     * Collects the scopes that the names of each binding and the references to each global pass; a binding that a name does not reach from
     * its scope keeps its name.
     */
    private void collectPassedScopes() {
        for (ScriptScope scope : this.scopes) {
            for (ScriptBinding binding : scope.getBindings().values()) {
                Set<ScriptScope> passed = new HashSet<>();

                for (IdentifierNode name : listNames(binding)) {
                    if (!this.addPassedScopes(this.tree.findScope(name), scope, passed)) {
                        this.keptBindings.add(binding);
                    }
                }

                this.passedScopes.put(binding, passed);
            }
        }

        for (Map.Entry<String, List<IdentifierNode>> global : this.tree.getUndeclaredReferences().entrySet()) {
            Set<ScriptScope> passed = new HashSet<>();

            for (IdentifierNode reference : global.getValue()) {
                this.addPassedScopes(this.tree.findScope(reference), null, passed);
            }

            this.globalPassedScopes.put(global.getKey(), passed);
        }
    }

    /**
     * Adds the scopes from a scope out to another scope, without it.
     *
     * @param until the scope at which the walk ends, or {@code null} for every scope out to the program
     * @return {@code true} if the walk reached {@code until}, {@code false} otherwise
     */
    private boolean addPassedScopes(@NotNull ScriptScope from, @Nullable ScriptScope until, @NotNull Set<ScriptScope> passed) {
        for (ScriptScope scope = from; scope != until; scope = scope.getParent()) {
            if (scope == null) {
                return false;
            }

            passed.add(scope);
        }

        return true;
    }

    /**
     * Fixes the names of the scopes that a {@code with} statement or a direct {@code eval} call can reach: the scopes that enclose it, and for
     * a {@code with} statement every scope inside it.
     */
    private void fixDynamicScopes() {
        for (ScriptScope scope : this.scopes) {
            if (scope.containsDirectEval()) {
                this.fixedScopes.add(scope);
            }

            if (scope.getKind() != ScriptScope.Kind.WITH) {
                continue;
            }

            for (ScriptScope outer = scope.getParent(); outer != null; outer = outer.getParent()) {
                this.fixedScopes.add(outer);
            }

            this.fixedScopes.addAll(scope.collectScopes());
        }
    }

    /**
     * Selects the bindings to rename: named bindings that a function or a scope inside a function declares, outside the fixed scopes, that
     * have no meaning of their own; then applies the rules of catch variables and of functions in blocks of non-strict code.
     */
    private void selectRenamable() {
        for (ScriptScope scope : this.scopes) {
            for (ScriptBinding binding : scope.getBindings().values()) {
                if (binding.getKind() == ScriptBinding.Kind.CATCH_PARAMETER) {
                    this.keepCatchName(scope, binding);
                } else if (binding.getKind() == ScriptBinding.Kind.FUNCTION && !scope.getKind().isVariableScope() && !scope.isStrict()) {
                    this.keepBlockFunctionName(scope, binding);
                }
            }
        }

        for (ScriptScope scope : this.scopes) {
            boolean local = !this.fixedScopes.contains(scope) && isInFunction(scope);

            for (ScriptBinding binding : scope.getBindings().values()) {
                if (local && !this.keptBindings.contains(binding) && binding.getKind() != ScriptBinding.Kind.ARGUMENTS &&
                    binding.getKind() != ScriptBinding.Kind.HOISTED_FUNCTION && !binding.getDeclarations().isEmpty() &&
                    !isAvoidedName(binding.getName())) {
                    this.renamedBindings.add(binding);
                }
            }
        }
    }

    /**
     * Keeps the name of a catch variable and of every binding of its name visible at the catch clause.
     */
    private void keepCatchName(@NotNull ScriptScope scope, @NotNull ScriptBinding binding) {
        for (ScriptScope outer = scope.getParent(); outer != null; outer = outer.getParent()) {
            ScriptBinding hidden = outer.findOwnBinding(binding.getName());

            if (hidden != null) {
                this.keptBindings.add(hidden);
                this.keptBindings.add(binding);
            }
        }
    }

    /**
     * Keeps the name of a function declared in a block of non-strict code and of the bindings of its name in the scopes from the block to its
     * function, and reserves the name in those scopes: the function binds its name in its function too unless one of them stands in the way.
     */
    private void keepBlockFunctionName(@NotNull ScriptScope scope, @NotNull ScriptBinding binding) {
        ScriptScope variableScope = scope.findVariableScope();
        ScriptScope lastScope = variableScope.getKind() == ScriptScope.Kind.FUNCTION_BODY && variableScope.getParent() != null
                                ? variableScope.getParent()
                                : variableScope;

        for (ScriptScope current = scope; current != null; current = current.getParent()) {
            ScriptBinding same = current.findOwnBinding(binding.getName());

            if (same != null) {
                this.keptBindings.add(same);
            }

            this.reservedNames.computeIfAbsent(current, ignored -> new HashSet<>()).add(binding.getName());

            if (current == lastScope) {
                break;
            }
        }
    }

    /**
     * Gives each renamed binding the first name, outer scopes first, that no other binding reachable from one of its names has, nor any kept
     * binding of the scopes its names pass, nor a name reserved there.
     */
    private void assignNames() {
        Map<ScriptScope, List<ScriptBinding>> passingBindings = new HashMap<>();
        Map<ScriptScope, List<String>> passingGlobals = new HashMap<>();

        for (Map.Entry<ScriptBinding, Set<ScriptScope>> passed : this.passedScopes.entrySet()) {
            for (ScriptScope scope : passed.getValue()) {
                passingBindings.computeIfAbsent(scope, ignored -> new ArrayList<>()).add(passed.getKey());
            }
        }

        for (Map.Entry<String, Set<ScriptScope>> passed : this.globalPassedScopes.entrySet()) {
            for (ScriptScope scope : passed.getValue()) {
                passingGlobals.computeIfAbsent(scope, ignored -> new ArrayList<>()).add(passed.getKey());
            }
        }

        for (ScriptScope scope : this.scopes) {
            List<ScriptBinding> renamed = new ArrayList<>();
            Set<String> taken = new HashSet<>(this.reservedNames.getOrDefault(scope, Set.of()));

            for (ScriptBinding binding : scope.getBindings().values()) {
                if (this.renamedBindings.contains(binding)) {
                    renamed.add(binding);
                } else {
                    taken.add(binding.getName());
                }
            }

            if (renamed.isEmpty()) {
                continue;
            }

            for (ScriptBinding passing : passingBindings.getOrDefault(scope, List.of())) {
                taken.add(this.getNewName(passing));
            }

            taken.addAll(passingGlobals.getOrDefault(scope, List.of()));

            ScriptScope linkedScope = findLinkedScope(scope);

            if (linkedScope != null) {
                for (ScriptBinding linked : linkedScope.getBindings().values()) {
                    if (!this.renamedBindings.contains(linked) || this.newNames.containsKey(linked)) {
                        taken.add(this.getNewName(linked));
                    }
                }
            }

            renamed.sort(Comparator.comparingInt(ScriptProtector::getFirstPosition));

            for (ScriptBinding binding : renamed) {
                Set<String> hidden = new HashSet<>();

                for (ScriptScope passedScope : this.passedScopes.get(binding)) {
                    hidden.addAll(this.reservedNames.getOrDefault(passedScope, Set.of()));

                    for (ScriptBinding inner : passedScope.getBindings().values()) {
                        if (!this.renamedBindings.contains(inner)) {
                            hidden.add(inner.getName());
                        }
                    }
                }

                String newName = this.findFreeName(taken, hidden);

                this.newNames.put(binding, newName);
                taken.add(newName);
            }
        }
    }

    /**
     * @return the name a binding has in the protected text
     */
    private @NotNull String getNewName(@NotNull ScriptBinding binding) {
        return this.newNames.getOrDefault(binding, binding.getName());
    }

    private @NotNull String findFreeName(@NotNull Set<String> taken, @NotNull Set<String> hidden) {
        for (int index = 0; ; index++) {
            String candidate = createName(index);

            if (!isAvoidedName(candidate) && !ScriptHook.isHookName(candidate) && !taken.contains(candidate) && !hidden.contains(candidate)) {
                return candidate;
            }
        }
    }

    /**
     * Creates the replacement of the token of every name of a renamed binding and lists the given names.
     *
     * @return the replacements by token
     * @throws IOException if the token of a name is no name token
     */
    private @NotNull Map<ScriptToken, String> createReplacements() throws IOException {
        Set<IdentifierNode> shorthandNames = this.collectShorthandNames();
        Map<ScriptToken, String> replacements = new HashMap<>();
        List<ScriptSourceMap.Rename> givenNames = new ArrayList<>();

        for (ScriptScope scope : this.scopes) {
            for (ScriptBinding binding : scope.getBindings().values()) {
                String newName = this.newNames.get(binding);

                if (newName == null || newName.equals(binding.getName())) {
                    continue;
                }

                List<IdentifierNode> names = listNames(binding);

                for (IdentifierNode name : names) {
                    ScriptToken token = name.getToken();

                    if (token.getKind() != ScriptTokenKind.NAME) {
                        throw Exceptions.newIOException("The script {0} cannot be protected: the name {1} at line {2} is not at its place.",
                                                        this.scriptName, binding.getName(), name.getLine());
                    }

                    replacements.put(token, shorthandNames.contains(name) ? token.getText() + SHORTHAND_SEPARATOR + newName : newName);
                }

                givenNames.add(new ScriptSourceMap.Rename(newName, binding.getName(), names.getFirst().getLine()));
            }
        }

        givenNames.sort(Comparator.comparingInt(ScriptSourceMap.Rename::getLine).thenComparing(ScriptSourceMap.Rename::getName));

        this.renames = List.copyOf(givenNames);

        return replacements;
    }

    /**
     * Collects the names of the shorthand properties, which are the property name and the variable at once.
     */
    private @NotNull Set<IdentifierNode> collectShorthandNames() {
        Set<IdentifierNode> names = new HashSet<>();

        this.tree.getProgram().visit(node -> {
            if (node instanceof PropertyNode property && property.isShorthand()) {
                switch (property.getValue()) {
                    case IdentifierNode identifier -> names.add(identifier);
                    case DefaultValueNode value when value.getTarget() instanceof IdentifierNode identifier -> names.add(identifier);
                    default -> {
                    }
                }
            }

            return true;
        });

        return names;
    }

    /**
     * Writes the protected text and the original line of each of its lines.
     *
     * @return the tokens that the protected text holds
     */
    private @NotNull List<ExpectedToken> write(@NotNull Map<ScriptToken, String> replacements) {
        StringBuilder output = new StringBuilder();
        List<Integer> outputLines = new ArrayList<>();
        List<ExpectedToken> expectedTokens = new ArrayList<>();
        ScriptToken previous = null;

        for (ScriptToken token : this.tree.getTokens()) {
            String replacement = replacements.get(token);
            String part = replacement != null ? replacement : token.getText();
            int line = token.getLine();

            if (previous == null) {
                outputLines.add(line);
            } else if (token.hasLineBreakBefore()) {
                output.append(LINE_BREAK);
                outputLines.add(line);
            } else if (needsSpace(previous, output.charAt(output.length() - 1), part.charAt(0))) {
                output.append(SPACE);
            }

            for (int index = 0; index < part.length(); index++) {
                char character = part.charAt(index);
                boolean joinedLineBreak = character == CARRIAGE_RETURN && index + 1 < part.length() && part.charAt(index + 1) == LINE_BREAK;

                if (ScriptSyntaxUtils.isLineTerminator(character) && !joinedLineBreak) {
                    outputLines.add(++line);
                }
            }

            output.append(part);
            this.addExpectedTokens(token, replacement, expectedTokens);

            previous = token;
        }

        this.text  = output.toString();
        this.lines = outputLines.stream().mapToInt(Integer::intValue).toArray();

        return expectedTokens;
    }

    private void addExpectedTokens(@NotNull ScriptToken token, @Nullable String replacement, @NotNull List<ExpectedToken> expectedTokens) {
        int line = token.getLine();

        if (replacement == null) {
            expectedTokens.add(new ExpectedToken(token.getKind(), token.getText(), line));
        } else if (replacement.startsWith(token.getText() + SHORTHAND_SEPARATOR)) {
            expectedTokens.add(new ExpectedToken(ScriptTokenKind.NAME, token.getText(), line));
            expectedTokens.add(new ExpectedToken(ScriptTokenKind.PUNCTUATOR, SHORTHAND_SEPARATOR, line));
            expectedTokens.add(new ExpectedToken(ScriptTokenKind.NAME, replacement.substring(token.getText().length() + 1), line));
        } else {
            expectedTokens.add(new ExpectedToken(ScriptTokenKind.NAME, replacement, line));
        }
    }

    /**
     * Parses the protected text and compares it with the original: the expected tokens on the lines that the line map gives, and the names of
     * variables in the same order, each referring to the binding that corresponds to that of its original name, or to the same global.
     *
     * @throws IOException if the protected text does not parse or differs
     */
    private void check(@NotNull List<ExpectedToken> expectedTokens) throws IOException {
        ScriptTree protectedTree;

        try {
            protectedTree = ScriptParser.parse(this.text);
        } catch (ScriptSyntaxException exception) {
            throw Exceptions.newIOException(exception, "The script {0} cannot be protected: the protected text does not parse: {1}", this.scriptName,
                                            exception.getMessage());
        }

        List<ScriptToken> tokens = protectedTree.getTokens();

        for (int index = 0; index < Math.min(tokens.size(), expectedTokens.size()); index++) {
            ScriptToken token = tokens.get(index);
            ExpectedToken expected = expectedTokens.get(index);
            int line = token.getLine();
            boolean same = token.getKind() == expected.kind && token.getText().equals(expected.text) && line >= 1 && line <= this.lines.length &&
                           this.lines[line - 1] == expected.line;

            if (!same) {
                throw Exceptions.newIOException("The script {0} cannot be protected: the protected text differs from line {1} on.", this.scriptName,
                                                expected.line);
            }
        }

        if (tokens.size() != expectedTokens.size()) {
            throw Exceptions.newIOException("The script {0} cannot be protected: the protected text has {1} tokens, the original {2}.", this.scriptName,
                                            tokens.size(), expectedTokens.size());
        }

        this.checkBindings(protectedTree);
    }

    /**
     * Compares the names of variables of the protected tree with those of the original tree, pair by pair.
     *
     * @throws IOException if a protected name has another name than expected or refers to a binding that does not correspond to the original one
     */
    private void checkBindings(@NotNull ScriptTree protectedTree) throws IOException {
        List<IdentifierNode> originalNames = listVariableNames(this.tree);
        List<IdentifierNode> protectedNames = listVariableNames(protectedTree);
        Map<ScriptBinding, ScriptBinding> protectedBindings = new HashMap<>();
        Map<ScriptBinding, ScriptBinding> originalBindings = new HashMap<>();

        for (int index = 0; index < Math.min(originalNames.size(), protectedNames.size()); index++) {
            IdentifierNode original = originalNames.get(index);
            IdentifierNode protectedName = protectedNames.get(index);
            ScriptBinding originalBinding = this.tree.findBinding(original);
            ScriptBinding protectedBinding = protectedTree.findBinding(protectedName);
            boolean same;

            if (originalBinding == null) {
                same = protectedName.getName().equals(original.getName()) && (protectedBinding == null || isUnusedExpressionName(protectedBinding));
            } else {
                same = protectedBinding != null && protectedName.getName().equals(this.getNewName(originalBinding)) &&
                       protectedBinding.getKind() == originalBinding.getKind() &&
                       protectedBindings.computeIfAbsent(originalBinding, ignored -> protectedBinding) == protectedBinding &&
                       originalBindings.computeIfAbsent(protectedBinding, ignored -> originalBinding) == originalBinding;
            }

            if (!same) {
                throw Exceptions.newIOException("The script {0} cannot be protected: the protected text differs from line {1} on.", this.scriptName,
                                                original.getLine());
            }
        }

        if (originalNames.size() != protectedNames.size()) {
            throw Exceptions.newIOException("The script {0} cannot be protected: the protected text has {1} names, the original {2}.", this.scriptName,
                                            protectedNames.size(), originalNames.size());
        }
    }
}
