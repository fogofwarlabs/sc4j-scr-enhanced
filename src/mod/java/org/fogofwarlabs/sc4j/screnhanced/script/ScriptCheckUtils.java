package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.fogofwarlabs.sc4j.engine.script.ScriptMachineSettings;
import org.fogofwarlabs.sc4j.engine.script.ScriptSyntaxProblem;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ImageReplacements;
import org.fogofwarlabs.sc4j.screnhanced.graphics.PictureFileUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptFinding.Severity;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptDatTables;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptGame;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptHook;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptModuleNameUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.syntax.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Checks a script folder before it is packed: the files {@link ScriptPackage#readFolder} reads, with the rules of the script runtime.
 * <p>
 * The manifest: present and valid, the main script in the folder, the script API {@value ScriptProjectUtils#API_VERSION} (a warning
 * otherwise). The names of the scripts and resources (errors of the folder {@value #FOLDER_FILE}).
 * <p>
 * Each script, read as UTF-8:
 * <ul>
 * <li>the source map file it names, which must be one ({@link ScriptCompiledMapUtils#inlineMap}; an error of the whole script otherwise);</li>
 * <li>the syntax error the script host reports when it compiles the script alone, with a note naming the TypeScript setting when the line starts
 * with {@code import} or {@code export}; else a declaration the runtime refuses when it loads the script ({@link ScriptParser});</li>
 * <li>after a successful compile, unless the script declares the name: references to the globals the runtime does not have ({@code eval},
 * {@code Date}, {@code WeakRef}, {@code FinalizationRegistry}, {@code java}, {@code Packages} and the timer globals) and calls of the
 * {@code Function} constructor (errors);</li>
 * <li>top-level functions with the form of a hook name that no hook has (warnings);</li>
 * <li>unless the script declares {@code defineHooks}: properties of an object literal given to {@code defineHooks} whose name no hook has, and
 * hooks that two {@code defineHooks} calls or a call and a top-level function define (errors);</li>
 * <li>a hook name assigned to {@code exports} or {@code module.exports}, which the runtime calls as a hook besides the modules that call it (a
 * warning, once per name);</li>
 * <li>unless the script declares {@code core}: names under {@code core.dat} that the DAT tables do not have, a table or a function of a table
 * (errors);</li>
 * <li>unless the script declares {@code local}: uses of {@code local.*} at the top level of a module or directly in a shared hook, a top-level
 * function or a method of {@code defineHooks} (errors);</li>
 * <li>a top-level name, or a name the module assigns without declaring it, that starts with
 * {@value ScriptModuleNameUtils#RESERVED_PREFIX} (an error).</li>
 * </ul>
 * <p>
 * Each resource named {@code *.grp}, {@code *.anim}, {@code *.png} or {@code *.dds}, read as the runtime reads a GRP, an anim or an image.
 * The size: the script trailer with every file stored as it is against the largest map file (a warning).
 */
public final class ScriptCheckUtils {
    /**
     * The file of a finding of the whole script folder.
     */
    public static final @NotNull String FOLDER_FILE = ".";

    private static final @NotNull String RESOURCE_FILE_PREFIX = ScriptPackage.RESOURCE_FOLDER + "/";
    private static final @NotNull String GRP_EXTENSION = ".grp";
    private static final @NotNull String ANIM_EXTENSION = ".anim";
    private static final @NotNull String PNG_EXTENSION = ".png";
    private static final @NotNull String DDS_EXTENSION = ".dds";
    private static final int FIRST_LINE = 1;
    /**
     * The seed of the script machine that compiles the scripts; the check runs no script code.
     */
    private static final long MACHINE_SEED = 0L;
    private static final @NotNull String LINE_BREAK = "\n";
    private static final @NotNull String ERROR_NAME_SEPARATOR = ": ";
    private static final @NotNull String FUNCTION_CONSTRUCTOR_NAME = "Function";
    private static final @NotNull String DEFINE_HOOKS_NAME = "defineHooks";
    private static final @NotNull String VOID_OPERATOR = "void";
    /**
     * The namespace of the DAT tables under {@code core}.
     */
    private static final @NotNull String DAT_NAMESPACE = "dat";
    /**
     * The global of the local information.
     */
    private static final @NotNull String LOCAL_NAME = "local";
    private static final @NotNull String TOP_LEVEL_PLACE = "the top level of a module";
    private static final @NotNull String GETTER_PREFIX = "get";
    private static final @NotNull String SETTER_PREFIX = "set";
    /**
     * The name of a module's exports and the property of {@code module} that holds them.
     */
    private static final @NotNull String EXPORTS_NAME = "exports";
    private static final @NotNull String MODULE_NAME = "module";
    /**
     * The globals a script does not have: removed from the runtime's standard objects, or Java and timer globals that the runtime never
     * defines.
     */
    private static final @NotNull Set<String> UNAVAILABLE_GLOBALS = Set.of(
            "eval", "Date", "WeakRef", "FinalizationRegistry", "java", "Packages", "setTimeout", "setInterval", "clearTimeout", "clearInterval"
    );
    /**
     * A line that starts with module syntax, which a script does not have.
     */
    private static final @NotNull Pattern MODULE_SYNTAX = Pattern.compile("^\\s*(import|export)\\b");
    private static final @NotNull String MODULE_SYNTAX_NOTE = "scripts have no import and export; use require and module.exports, or compile " +
                                                              "TypeScript with module commonjs";

    /**
     * Checks a script folder.
     *
     * @param host   the script host that creates the script machine of the check
     * @param folder the script folder
     * @return the findings: the manifest and the folder first, then the scripts and the resources by name, each by line
     * @throws IOException if the path is not a folder or a file of it cannot be read
     */
    public static @NotNull List<@NotNull ScriptFinding> check(@NotNull ScriptHost host, @NotNull LocalFolder folder) throws IOException {
        if (!folder.exists()) {
            throw Exceptions.newIOException("The script folder {0} is not a folder.", folder);
        }

        List<ScriptFinding> findings = new ArrayList<>();
        Map<String, byte[]> scripts = new TreeMap<>();
        Map<String, byte[]> resources = new TreeMap<>();

        Map<String, String> sourceMapErrors = new HashMap<>();

        ScriptPackage.readFolderFiles(folder, scripts, resources);

        for (Map.Entry<String, byte[]> script : scripts.entrySet()) {
            try {
                script.setValue(ScriptCompiledMapUtils.inlineMap(folder, script.getKey(), script.getValue()));
            } catch (IOException exception) {
                sourceMapErrors.put(script.getKey(), exception.getMessage());
            }
        }

        ScriptManifest manifest = checkManifest(folder, scripts, findings);
        boolean namesValid = true;

        try {
            ScriptPackage.checkNames(scripts.keySet(), resources.keySet());
        } catch (IOException exception) {
            findings.add(new ScriptFinding(FOLDER_FILE, ScriptFinding.NO_LINE, Severity.ERROR, exception.getMessage()));
            namesValid = false;
        }

        if (manifest != null && namesValid && scripts.containsKey(manifest.getMain())) {
            checkSizes(ScriptPackage.create(manifest, scripts, resources), findings);
        }

        checkScripts(host, scripts, sourceMapErrors, findings);
        checkResources(host, resources, findings);

        return findings;
    }

    /**
     * Counts the errors of findings.
     *
     * @param findings the findings
     * @return the number of findings with {@link Severity#ERROR}
     */
    public static int countErrors(@NotNull List<@NotNull ScriptFinding> findings) {
        int count = 0;

        for (ScriptFinding finding : findings) {
            if (finding.getSeverity() == Severity.ERROR) {
                count++;
            }
        }

        return count;
    }

    /**
     * Checks the manifest of a script folder.
     *
     * @return the manifest, or {@code null} if the folder has none or it is not valid
     */
    private static @Nullable ScriptManifest checkManifest(@NotNull LocalFolder folder, @NotNull Map<String, byte[]> scripts,
                                                          @NotNull List<ScriptFinding> findings) throws IOException {
        LocalFile manifestFile = folder.getFile(ScriptManifest.FILE_NAME);

        if (!manifestFile.exists()) {
            findings.add(new ScriptFinding(ScriptManifest.FILE_NAME, ScriptFinding.NO_LINE, Severity.ERROR,
                                           Exceptions.format("The script folder has no {0}.", ScriptManifest.FILE_NAME)));

            return null;
        }

        ScriptManifest manifest;

        try {
            manifest = ScriptManifest.parse(manifestFile.readAllBytes());
        } catch (IOException exception) {
            findings.add(new ScriptFinding(ScriptManifest.FILE_NAME, ScriptFinding.NO_LINE, Severity.ERROR, exception.getMessage()));

            return null;
        }

        if (!scripts.containsKey(manifest.getMain())) {
            findings.add(new ScriptFinding(ScriptManifest.FILE_NAME, ScriptFinding.NO_LINE, Severity.ERROR,
                                           Exceptions.format("The main script {0} is not in the script folder.", manifest.getMain())));
        }

        if (!manifest.getApi().equals(ScriptProjectUtils.API_VERSION)) {
            findings.add(new ScriptFinding(ScriptManifest.FILE_NAME, ScriptFinding.NO_LINE, Severity.WARNING,
                                           Exceptions.format("The manifest names the script API {0}; SC:R Enhanced has the script API {1}.",
                                                             manifest.getApi(), ScriptProjectUtils.API_VERSION)));
        }

        return manifest;
    }

    private static void checkSizes(@NotNull ScriptPackage scriptPackage, @NotNull List<ScriptFinding> findings) {
        long trailerSize = ScriptStorageUtils.getMaximumTrailerSize(scriptPackage);

        if (trailerSize > MpqArchive.MAXIMUM_FILE_SIZE) {
            findings.add(new ScriptFinding(FOLDER_FILE, ScriptFinding.NO_LINE, Severity.WARNING,
                                           Exceptions.format("The package takes {0} bytes before compression, more than the {1} bytes a map file " +
                                                             "may hold; packing fails unless it compresses enough.",
                                                             trailerSize, MpqArchive.MAXIMUM_FILE_SIZE)));
        }
    }

    /**
     * Checks every script with one script machine; a script with a source map error gets it as an error of the whole script.
     */
    private static void checkScripts(@NotNull ScriptHost host,
                                     @NotNull Map<String, byte[]> scripts, @NotNull Map<String, String> sourceMapErrors,
                                     @NotNull List<ScriptFinding> findings) {
        ScriptMachine machine = host.createMachine(new ScriptMachineSettings.Builder(MACHINE_SEED).build());

        try {
            for (Map.Entry<String, byte[]> script : scripts.entrySet()) {
                List<ScriptFinding> scriptFindings = new ArrayList<>();
                String sourceMapError = sourceMapErrors.get(script.getKey());

                if (sourceMapError != null) {
                    scriptFindings.add(new ScriptFinding(script.getKey(), ScriptFinding.NO_LINE, Severity.ERROR, sourceMapError));
                }

                checkScript(machine, script.getKey(), new String(script.getValue(), StandardCharsets.UTF_8), scriptFindings);
                scriptFindings.sort(Comparator.comparingInt(ScriptFinding::getLine));
                findings.addAll(scriptFindings);
            }
        } finally {
            machine.close();
        }
    }

    private static void checkScript(@NotNull ScriptMachine machine, @NotNull String name, @NotNull String source,
                                    @NotNull List<ScriptFinding> findings) {
        ScriptFinding syntaxError = findSyntaxError(machine, name, source);

        if (syntaxError != null) {
            findings.add(syntaxError);

            return;
        }

        ScriptTree tree;

        try {
            tree = ScriptParser.parse(source);
        } catch (ScriptSyntaxException exception) {
            findings.add(new ScriptFinding(name, exception.getLine(), Severity.ERROR, exception.getMessage()));

            return;
        }

        checkTree(name, tree, findings);
    }

    /**
     * Compiles a script alone, as the runtime does before it loads the script.
     *
     * @return the error that the script host reports, or {@code null} if the script compiles
     */
    private static @Nullable ScriptFinding findSyntaxError(@NotNull ScriptMachine machine, @NotNull String name, @NotNull String source) {
        ScriptSyntaxProblem error;

        try {
            error = machine.checkSyntax(name, source);
        } catch (ScriptException exception) {
            return new ScriptFinding(name, ScriptFinding.NO_LINE, Severity.ERROR, exception.getMessage());
        }

        if (error == null) {
            return null;
        }

        int line = Math.max(error.getLine(), FIRST_LINE);
        String[] sourceLines = source.split(LINE_BREAK, -1);
        String message = error.getErrorName() + ERROR_NAME_SEPARATOR + error.getMessage();

        if (line <= sourceLines.length && MODULE_SYNTAX.matcher(sourceLines[line - FIRST_LINE]).find()) {
            message = message + " (" + MODULE_SYNTAX_NOTE + ")";
        }

        return new ScriptFinding(name, line, Severity.ERROR, message);
    }

    /**
     * Checks the syntax tree of a script that compiles.
     */
    private static void checkTree(@NotNull String scriptName, @NotNull ScriptTree tree, @NotNull List<ScriptFinding> findings) {
        Set<String> declaredNames = collectDeclaredNames(tree);
        Set<String> exportedHooks = new HashSet<>();
        Set<String> topLevelFunctions = new HashSet<>();
        Map<String, SyntaxNode> definedHooks = new LinkedHashMap<>();
        IdentifierNode reservedName = ScriptModuleNameUtils.findReservedName(tree);

        if (reservedName != null) {
            findings.add(new ScriptFinding(scriptName, reservedName.getLine(), Severity.ERROR,
                                           Exceptions.format("The name {0} starts with {1}, which the runtime reserves: the module fails to load.",
                                                             reservedName.getName(), ScriptModuleNameUtils.RESERVED_PREFIX)));
        }

        tree.getProgram().visit(node -> {
            switch (node) {
                case IdentifierNode name when name.getRole() == IdentifierNode.Role.REFERENCE && UNAVAILABLE_GLOBALS.contains(name.getName()) &&
                                              !declaredNames.contains(name.getName()) -> {
                    findings.add(new ScriptFinding(scriptName, name.getLine(), Severity.ERROR,
                                                   Exceptions.format("{0} is not available to scripts.", name.getName())));
                }
                case CallNode call when isCallOf(call, FUNCTION_CONSTRUCTOR_NAME) && !declaredNames.contains(FUNCTION_CONSTRUCTOR_NAME) -> {
                    findings.add(new ScriptFinding(scriptName, call.getLine(), Severity.ERROR,
                                                   "The Function constructor throws: scripts cannot create functions from strings."));
                }
                case CallNode call when isCallOf(call, DEFINE_HOOKS_NAME) && !declaredNames.contains(DEFINE_HOOKS_NAME) -> {
                    checkDefineHooks(scriptName, call, definedHooks, findings);
                }
                case FunctionNode function -> checkHookFunction(scriptName, function, topLevelFunctions, findings);
                case VariableNode variable -> checkDeclaration(scriptName, variable, topLevelFunctions, findings);
                case AssignmentNode assignment -> checkExportedHook(scriptName, assignment, exportedHooks, findings);
                case MemberNode member when !member.isComputed() && member.getProperty() instanceof IdentifierNode property -> {
                    if (!declaredNames.contains(ScriptGame.CORE_NAME)) {
                        checkDatName(scriptName, member, property, findings);
                    }

                    if (!declaredNames.contains(LOCAL_NAME)) {
                        checkLocalUse(scriptName, member, property, findings);
                    }
                }
                default -> {
                }
            }

            return true;
        });

        for (Map.Entry<String, SyntaxNode> hook : definedHooks.entrySet()) {
            if (topLevelFunctions.contains(hook.getKey())) {
                findings.add(new ScriptFinding(scriptName, hook.getValue().getLine(), Severity.ERROR,
                                               Exceptions.format("The hook {0} is both a top-level function and defined with defineHooks: the " +
                                                                 "module fails to load.", hook.getKey())));
            }
        }
    }

    /**
     * @return {@code true} if the call, also with {@code new}, calls a name, {@code false} otherwise
     */
    private static boolean isCallOf(@NotNull CallNode call, @NotNull String name) {
        return call.getCallee() instanceof IdentifierNode callee && callee.getName().equals(name);
    }

    /**
     * Finds the code that runs a node later than the code around it: the nearest function, field initializer or static block around the node.
     *
     * @return the function or class member, or {@code null} if the node is at the top level of the script
     */
    private static @Nullable SyntaxNode findEnclosingFunction(@NotNull SyntaxNode node) {
        for (SyntaxNode parent = node.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof FunctionNode ||
                parent instanceof ClassMemberNode member && (member.getKind() == ClassMemberNode.Kind.FIELD ||
                                                             member.getKind() == ClassMemberNode.Kind.STATIC_BLOCK)) {
                return parent;
            }
        }

        return null;
    }

    /**
     * Reports what the runtime throws for in a {@code defineHooks} call with an object literal: a property whose name no hook has and a hook
     * that an earlier call defined. Collects the defined hooks by name.
     */
    private static void checkDefineHooks(@NotNull String scriptName, @NotNull CallNode call, @NotNull Map<String, SyntaxNode> definedHooks,
                                         @NotNull List<ScriptFinding> findings) {
        if (call.getArguments().isEmpty() || !(call.getArguments().getFirst() instanceof ObjectNode hooks)) {
            return;
        }

        for (SyntaxNode element : hooks.getProperties()) {
            String hookName = element instanceof PropertyNode property ? property.findKeyName() : null;

            if (hookName == null) {
                continue;
            }

            if (ScriptHook.findByFunctionName(hookName) == null) {
                findings.add(new ScriptFinding(scriptName, element.getLine(), Severity.ERROR,
                                               Exceptions.format("{0} is not a known hook: defineHooks throws.", hookName)));
            } else if (definedHooks.putIfAbsent(hookName, element) != null) {
                findings.add(new ScriptFinding(scriptName, element.getLine(), Severity.ERROR,
                                               Exceptions.format("The hook {0} is defined twice with defineHooks: defineHooks throws.", hookName)));
            }
        }
    }

    /**
     * Reports a name under {@code core.dat} that the DAT tables ({@link ScriptDatTables}) do not have: a table, or a function of a table.
     */
    private static void checkDatName(@NotNull String scriptName, @NotNull MemberNode member, @NotNull IdentifierNode property,
                                     @NotNull List<ScriptFinding> findings) {
        String name = property.getName();

        if (isCoreDat(member.getObject())) {
            if (ScriptDatTables.findTable(name) == null) {
                findings.add(new ScriptFinding(scriptName, property.getLine(), Severity.ERROR,
                                               Exceptions.format("core.dat has no table {0}.", name)));
            }

            return;
        }

        if (!(member.getObject() instanceof MemberNode tableMember) || tableMember.isComputed() ||
            !(tableMember.getProperty() instanceof IdentifierNode tableName) || !isCoreDat(tableMember.getObject())) {
            return;
        }

        ScriptDatTables.Table table = ScriptDatTables.findTable(tableName.getName());

        if (table == null) {
            return;
        }

        for (ScriptDatTables.Column column : table.getColumns()) {
            if (name.equals(GETTER_PREFIX + column.getName()) || column.isWritable() && name.equals(SETTER_PREFIX + column.getName())) {
                return;
            }
        }

        findings.add(new ScriptFinding(scriptName, property.getLine(), Severity.ERROR,
                                       Exceptions.format("core.dat.{0} has no function {1}.", table.getName(), name)));
    }

    /**
     * Reports a use of the local information ({@code local.*}) that always runs as shared code, where it throws: at the top level of a module or
     * directly in a hook that is not a local hook, a top-level function or a method of an object literal given to {@code defineHooks} at the top
     * level. A use in a nested function, a field initializer or a static block is not reported.
     */
    private static void checkLocalUse(@NotNull String scriptName, @NotNull MemberNode member, @NotNull IdentifierNode property,
                                      @NotNull List<ScriptFinding> findings) {
        if (!(member.getObject() instanceof IdentifierNode target) || !target.getName().equals(LOCAL_NAME)) {
            return;
        }

        SyntaxNode enclosing = findEnclosingFunction(member);
        String place = TOP_LEVEL_PLACE;

        if (enclosing != null) {
            if (!(enclosing instanceof FunctionNode function) || findEnclosingFunction(function) != null) {
                return;
            }

            IdentifierNode functionName = function.getName();
            String hookName = null;

            if (function.getParent() instanceof PropertyNode hookProperty && hookProperty.getValue() == function &&
                hookProperty.getParent() instanceof ObjectNode literal && literal.getParent() instanceof CallNode call &&
                isCallOf(call, DEFINE_HOOKS_NAME)) {
                hookName = hookProperty.findKeyName();
            } else if (functionName != null) {
                hookName = functionName.getName();
            }

            ScriptHook hook = hookName != null ? ScriptHook.findByFunctionName(hookName) : null;

            if (hook == null || hook.isLocal()) {
                return;
            }

            place = hook.getFunctionName();
        }

        findings.add(new ScriptFinding(scriptName, property.getLine(), Severity.ERROR,
                                       Exceptions.format("local.{0} throws in {1}, which is shared code: read it in a local hook " +
                                                         "(onLocal*, onRender).",
                                                         property.getName(), place)));
    }

    /**
     * @return {@code true} if the node is {@code core.dat}, {@code false} otherwise
     */
    private static boolean isCoreDat(@NotNull SyntaxNode node) {
        return node instanceof MemberNode member && !member.isComputed() && member.getObject() instanceof IdentifierNode target &&
               target.getName().equals(ScriptGame.CORE_NAME) && member.getProperty() instanceof IdentifierNode property &&
               property.getName().equals(DAT_NAMESPACE);
    }

    /**
     * Collects the names a script declares: variables, functions, classes, parameters and catch variables.
     */
    private static @NotNull Set<String> collectDeclaredNames(@NotNull ScriptTree tree) {
        Set<String> names = new HashSet<>();

        for (ScriptScope scope : tree.getRootScope().collectScopes()) {
            for (ScriptBinding binding : scope.getBindings().values()) {
                if (!binding.getDeclarations().isEmpty()) {
                    names.add(binding.getName());
                }
            }
        }

        return names;
    }

    /**
     * Warns of a top-level function with the form of a hook name that no hook has, as the runtime warns when the script loads. Collects the names
     * of the top-level functions.
     */
    private static void checkHookFunction(@NotNull String scriptName, @NotNull FunctionNode function, @NotNull Set<String> topLevelFunctions,
                                          @NotNull List<ScriptFinding> findings) {
        IdentifierNode functionName = function.getName();

        if (function.getKind() == FunctionNode.Kind.DECLARATION && functionName != null && findEnclosingFunction(function) == null) {
            topLevelFunctions.add(functionName.getName());
            checkHookName(scriptName, functionName.getName(), function.getLine(), findings);
        }
    }

    private static void checkHookName(@NotNull String scriptName, @NotNull String functionName, int line, @NotNull List<ScriptFinding> findings) {
        if (ScriptHook.isHookName(functionName) && ScriptHook.findByFunctionName(functionName) == null) {
            findings.add(new ScriptFinding(scriptName, line, Severity.WARNING,
                                           Exceptions.format("{0} is not a known hook and is not called.", functionName)));
        }
    }

    /**
     * Warns of a function with a hook name assigned to {@code exports.name} or {@code module.exports.name}, as TypeScript writes an exported
     * function: the runtime calls it as a hook of the module, and a module that calls it runs it again. An assignment of {@code void 0}, also at
     * the end of a chain {@code exports.a = exports.b = void 0}, which TypeScript writes before the exports, is not reported.
     */
    private static void checkExportedHook(@NotNull String scriptName, @NotNull AssignmentNode assignment, @NotNull Set<String> exportedHooks,
                                          @NotNull List<ScriptFinding> findings) {
        SyntaxNode value = assignment.getValue();

        while (value instanceof AssignmentNode chained) {
            value = chained.getValue();
        }

        if (!(assignment.getTarget() instanceof MemberNode target) || target.isComputed() ||
            !(target.getProperty() instanceof IdentifierNode property) ||
            value instanceof UnaryNode unary && unary.getOperator().equals(VOID_OPERATOR)) {
            return;
        }

        String name = property.getName();
        boolean exports = target.getObject() instanceof IdentifierNode object && object.getName().equals(EXPORTS_NAME) ||
                          target.getObject() instanceof MemberNode moduleExports && !moduleExports.isComputed() &&
                          moduleExports.getObject() instanceof IdentifierNode module && module.getName().equals(MODULE_NAME) &&
                          moduleExports.getProperty() instanceof IdentifierNode exportsProperty && exportsProperty.getName().equals(EXPORTS_NAME);

        if (exports && ScriptHook.findByFunctionName(name) != null && exportedHooks.add(name)) {
            findings.add(new ScriptFinding(scriptName, assignment.getLine(), Severity.WARNING,
                                           Exceptions.format("{0} is exported, but its name makes it a hook of this module: the runtime " +
                                                             "calls it besides any caller; give a helper another name.", name)));
        }
    }

    /**
     * Warns of a top-level variable that holds a function with the form of a hook name that no hook has. Collects the names of the top-level
     * variables that hold a function.
     */
    private static void checkDeclaration(@NotNull String scriptName, @NotNull VariableNode variable, @NotNull Set<String> topLevelFunctions,
                                         @NotNull List<ScriptFinding> findings) {
        boolean topLevel = findEnclosingFunction(variable) == null &&
                           (variable.getKind() == VariableNode.Kind.VAR || variable.getParent() instanceof ProgramNode);

        if (!topLevel) {
            return;
        }

        for (DeclaratorNode declarator : variable.getDeclarators()) {
            if (declarator.getTarget() instanceof IdentifierNode name && declarator.getInitializer() instanceof FunctionNode) {
                topLevelFunctions.add(name.getName());
                checkHookName(scriptName, name.getName(), declarator.getLine(), findings);
            }
        }
    }

    /**
     * Reads every {@value #GRP_EXTENSION}, {@value #ANIM_EXTENSION}, {@value #PNG_EXTENSION} and {@value #DDS_EXTENSION} resource as the runtime
     * reads a GRP, an anim or an image.
     */
    private static void checkResources(@NotNull ScriptHost host, @NotNull Map<String, byte[]> resources, @NotNull List<ScriptFinding> findings) {
        ImageReplacements reader = new ImageReplacements(host.getWork(), () -> null);

        for (Map.Entry<String, byte[]> resource : resources.entrySet()) {
            String name = resource.getKey();
            String lowerName = name.toLowerCase(Locale.ROOT);
            byte[] content = resource.getValue();

            try {
                if (lowerName.endsWith(GRP_EXTENSION)) {
                    reader.readGrp(content, 0, content.length, name);
                } else if (lowerName.endsWith(ANIM_EXTENSION)) {
                    reader.readAnim(content, 0, content.length, name);
                } else if (lowerName.endsWith(PNG_EXTENSION) || lowerName.endsWith(DDS_EXTENSION)) {
                    PictureFileUtils.read(content, name);
                }
            } catch (IOException | RuntimeException exception) {
                findings.add(new ScriptFinding(RESOURCE_FILE_PREFIX + name, ScriptFinding.NO_LINE, Severity.ERROR,
                                               Exceptions.format("The resource cannot be read: {0}", exception.getMessage())));
            }
        }
    }

    private ScriptCheckUtils() {
    }
}
