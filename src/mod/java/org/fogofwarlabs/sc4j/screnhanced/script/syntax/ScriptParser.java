package org.fogofwarlabs.sc4j.screnhanced.script.syntax;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Parses the text of a script as an ES2023 Script, as QuickJS, the engine of the script machine, compiles it, into a syntax tree with its
 * tokens, comments, scopes and bindings.
 * <p>
 * The parser applies the grammar with its automatic semicolon insertion, the {@code /} that starts a regular expression where an expression
 * starts, strict mode from a {@code "use strict"} directive and in classes, and the early errors of names, labels, assignment targets, parameters,
 * declarations and private names. It does not check the pattern of a regular expression, and it parses neither modules ({@code import} and
 * {@code export} declarations) nor syntax after ES2023 other than the regular expression flag {@code v}.
 * <p>
 * Where QuickJS compiles a text that the language refuses, the parser accepts it as well: {@code new a?.b} as {@code (new a)?.b}, a rest
 * parameter of a setter, {@code for (let.x of y)}, {@code delete} of a private name at the end of an optional chain, and a lexical declaration
 * of a function body that has the name of a parameter when the parameters are not plain names.
 */
public final class ScriptParser {
    private static final @NotNull Set<String> KEYWORDS = Set.of(
            "break", "case", "catch", "class", "const", "continue", "debugger", "default", "delete", "do", "else", "enum", "export", "extends",
            "false", "finally", "for", "function", "if", "import", "in", "instanceof", "new", "null", "return", "super", "switch", "this", "throw",
            "true", "try", "typeof", "var", "void", "while", "with"
    );
    private static final @NotNull Set<String> STRICT_RESERVED_WORDS = Set.of(
            "implements", "interface", "let", "package", "private", "protected", "public", "static", "yield"
    );
    /**
     * The keywords that cannot start an expression.
     */
    private static final @NotNull Set<String> STATEMENT_KEYWORDS = Set.of(
            "break", "case", "catch", "const", "continue", "debugger", "default", "do", "else", "enum", "export", "extends", "finally", "for", "if",
            "in", "instanceof", "return", "switch", "throw", "try", "var", "while", "with"
    );

    /**
     * The punctuators that can start an expression.
     */
    private static final @NotNull Set<String> EXPRESSION_PUNCTUATORS = Set.of("(", "[", "{", "+", "-", "!", "~", "++", "--", "/", "/=");

    private static final @NotNull Map<String, Integer> BINARY_PRECEDENCES = Map.ofEntries(
            Map.entry("??", 1), Map.entry("||", 1), Map.entry("&&", 2), Map.entry("|", 3), Map.entry("^", 4), Map.entry("&", 5),
            Map.entry("==", 6), Map.entry("!=", 6), Map.entry("===", 6), Map.entry("!==", 6),
            Map.entry("<", 7), Map.entry(">", 7), Map.entry("<=", 7), Map.entry(">=", 7),
            Map.entry("<<", 8), Map.entry(">>", 8), Map.entry(">>>", 8),
            Map.entry("+", 9), Map.entry("-", 9),
            Map.entry("*", 10), Map.entry("/", 10), Map.entry("%", 10)
    );
    private static final int NO_PRECEDENCE = -1;
    /**
     * The precedence of {@code &&}, at which the operands of {@code ??} are parsed so that it does not mix with {@code ||} and {@code &&}.
     */
    private static final int AND_PRECEDENCE = 2;
    private static final int RELATIONAL_PRECEDENCE = 7;

    private static final @NotNull Set<String> ASSIGNMENT_OPERATORS = Set.of(
            "=", "+=", "-=", "*=", "/=", "%=", "**=", "<<=", ">>=", ">>>=", "&=", "|=", "^=", "&&=", "||=", "??="
    );
    private static final @NotNull Set<String> PREFIX_PUNCTUATORS = Set.of("!", "~", "+", "-", "++", "--");
    private static final @NotNull Set<String> PREFIX_KEYWORDS = Set.of("typeof", "void", "delete");

    private static final @NotNull String USE_STRICT = "use strict";
    private static final @NotNull String CONSTRUCTOR_NAME = "constructor";
    private static final @NotNull String PROTOTYPE_NAME = "prototype";
    private static final @NotNull String PROTO_NAME = "__proto__";
    private static final @NotNull String EVAL_NAME = "eval";
    private static final @NotNull String ARGUMENTS_NAME = "arguments";

    /**
     * The offset of an error that a cover grammar has not seen.
     */
    private static final int NO_POSITION = -1;

    /**
     * The parameter count of a method that may have any number of parameters.
     */
    private static final int ANY_PARAMETER_COUNT = -1;
    private static final int GETTER_PARAMETER_COUNT = 0;
    private static final int SETTER_PARAMETER_COUNT = 1;

    /**
     * The bits of a declared private name: a getter, a setter, both for other members, and the static bit.
     */
    private static final int PRIVATE_GETTER = 1;
    private static final int PRIVATE_SETTER = 2;
    private static final int PRIVATE_OTHER = PRIVATE_GETTER | PRIVATE_SETTER;
    private static final int PRIVATE_STATIC = 4;

    /**
     * Where a statement stands, which decides the declarations it may be.
     */
    private enum StatementContext {
        /**
         * A statement list: a script, a block, a function body or a case.
         */
        LIST,
        /**
         * The body of an {@code if} or an {@code else}: a function declaration in non-strict code.
         */
        IF_BODY,
        /**
         * The body of a labelled statement in a statement list: a function declaration in non-strict code.
         */
        LABELLED,
        /**
         * The body of a loop or a {@code with}, or of a labelled statement elsewhere: no declaration.
         */
        OTHER
    }

    /**
     * The state of the function whose code is parsed, or of the script.
     */
    private static final class FunctionContext {
        /**
         * Creates the {@link FunctionContext} instance of the script.
         *
         * @return the created {@link FunctionContext} instance
         */
        private static @NotNull FunctionContext createScript() {
            return new FunctionContext(false, false, false, false, false, false, false, false, false);
        }

        /**
         * Creates a {@link FunctionContext} instance of a function declaration or expression.
         *
         * @return the created {@link FunctionContext} instance
         */
        private static @NotNull FunctionContext createFunction(boolean async, boolean generator, boolean strict) {
            return new FunctionContext(async, generator, true, false, false, true, false, false, strict);
        }

        /**
         * Creates a {@link FunctionContext} instance of a method, a getter, a setter or a constructor.
         *
         * @return the created {@link FunctionContext} instance
         */
        private static @NotNull FunctionContext createMethod(boolean async, boolean generator, boolean superCallAllowed, boolean strict) {
            return new FunctionContext(async, generator, true, superCallAllowed, true, true, false, false, strict);
        }

        /**
         * Creates a {@link FunctionContext} instance of an arrow function, which takes {@code super}, {@code new.target}, {@code arguments}
         * and strict mode from the code around it.
         *
         * @return the created {@link FunctionContext} instance
         */
        private static @NotNull FunctionContext createArrow(boolean async, @NotNull FunctionContext outer) {
            return new FunctionContext(async, false, true, outer.superCallAllowed, outer.superPropertyAllowed, outer.newTargetAllowed,
                                       outer.argumentsForbidden, false, outer.strict);
        }

        /**
         * Creates the {@link FunctionContext} instance of the initializer of a class field.
         *
         * @return the created {@link FunctionContext} instance
         */
        private static @NotNull FunctionContext createFieldInitializer() {
            return new FunctionContext(false, false, false, false, true, true, true, false, true);
        }

        /**
         * Creates the {@link FunctionContext} instance of a static block of a class.
         *
         * @return the created {@link FunctionContext} instance
         */
        private static @NotNull FunctionContext createStaticBlock() {
            return new FunctionContext(false, false, false, false, true, true, true, true, true);
        }


        private final boolean async;
        private final boolean generator;
        private final boolean returnAllowed;
        private final boolean superCallAllowed;
        private final boolean superPropertyAllowed;
        private final boolean newTargetAllowed;
        private final boolean argumentsForbidden;
        private final boolean staticBlock;

        private final @NotNull List<Label> labels;

        private boolean strict;
        private @Nullable ScriptToken useStrictToken;
        private int loopDepth;
        private int breakableDepth;

        private FunctionContext(boolean async, boolean generator, boolean returnAllowed, boolean superCallAllowed, boolean superPropertyAllowed,
                                boolean newTargetAllowed, boolean argumentsForbidden, boolean staticBlock, boolean strict) {
            this.async                = async;
            this.generator            = generator;
            this.returnAllowed        = returnAllowed;
            this.superCallAllowed     = superCallAllowed;
            this.superPropertyAllowed = superPropertyAllowed;
            this.newTargetAllowed     = newTargetAllowed;
            this.argumentsForbidden   = argumentsForbidden;
            this.staticBlock          = staticBlock;

            this.labels = new ArrayList<>();

            this.strict         = strict;
            this.useStrictToken = null;
            this.loopDepth      = 0;
            this.breakableDepth = 0;
        }
    }

    /**
     * A label of the labelled statements around the code that is parsed.
     */
    private static final class Label {
        private final @NotNull String name;

        private boolean loop;
        /**
         * The offset of the statement the label labels, through the labels after it.
         */
        private int statementStart;

        private Label(@NotNull String name, boolean loop, int statementStart) {
            this.name = name;

            this.loop           = loop;
            this.statementStart = statementStart;
        }
    }

    /**
     * The private names of a class whose body is parsed: those it declares and those it uses.
     */
    private static final class ClassContext {
        private final @NotNull Map<String, Integer> declaredNames;
        private final @NotNull List<PrivateNameNode> usedNames;

        private ClassContext() {
            this.declaredNames = new HashMap<>();
            this.usedNames     = new ArrayList<>();
        }
    }

    /**
     * The errors of an object literal that only a pattern may have, kept until the parser knows whether the literal is a pattern.
     */
    private static final class CoverErrors {
        /**
         * The offset of the first {@code =} of a shorthand property with a default value, {@code {name = value}}.
         */
        private int shorthandAssign;
        /**
         * The offset of the second {@code __proto__} property of an object literal.
         */
        private int doubleProto;

        private CoverErrors() {
            this.shorthandAssign = NO_POSITION;
            this.doubleProto     = NO_POSITION;
        }

        private boolean hasErrors() {
            return this.shorthandAssign != NO_POSITION || this.doubleProto != NO_POSITION;
        }
    }

    /**
     * The key of a property, a method or a class member.
     */
    private static final class PropertyKey {
        private final @NotNull SyntaxNode node;
        private final boolean computed;

        private PropertyKey(@NotNull SyntaxNode node, boolean computed) {
            this.node     = node;
            this.computed = computed;
        }

        /**
         * @return the name of a key that is an identifier name or a string, or {@code null}
         */
        private @Nullable String findName() {
            return PropertyNode.findKeyName(this.node, this.computed);
        }
    }

    /**
     * Parses a script.
     *
     * @param source the text of the script
     * @return the parsed script
     * @throws ScriptSyntaxException if the text is not a valid script
     */
    public static @NotNull ScriptTree parse(@NotNull String source) throws ScriptSyntaxException {
        ScriptParser parser = new ScriptParser(source);
        ProgramNode program = parser.parseProgram();

        program.linkChildren();

        ScriptScopeResolver resolver = new ScriptScopeResolver(source, program);

        resolver.resolve();

        return new ScriptTree(source, program, parser.tokens, parser.tokenizer.getComments(), resolver);
    }

    /**
     * Checks whether a name is a keyword or a word that strict code reserves, which no variable of strict code may have.
     *
     * @param name a name
     * @return {@code true} if the name is a keyword or a strict reserved word, {@code false} otherwise
     */
    public static boolean isReservedWord(@NotNull String name) {
        return KEYWORDS.contains(name) || STRICT_RESERVED_WORDS.contains(name);
    }

    private static boolean isArrow(@NotNull SyntaxNode node) {
        return node instanceof FunctionNode function && function.getKind() == FunctionNode.Kind.ARROW;
    }

    /**
     * @return {@code true} if a member or call is part of an optional chain, {@code false} otherwise
     */
    private static boolean isOptionalChain(@NotNull SyntaxNode node) {
        SyntaxNode current = node;

        while (true) {
            switch (current) {
                case MemberNode member -> {
                    if (member.isOptional()) {
                        return true;
                    }

                    current = member.getObject();
                }
                case CallNode call -> {
                    if (call.isOptional()) {
                        return true;
                    }

                    current = call.getCallee();
                }
                default -> {
                    return false;
                }
            }
        }
    }


    private final @NotNull String source;
    private final @NotNull ScriptTokenizer tokenizer;

    private final @NotNull List<ScriptToken> tokens;
    private @NotNull ScriptToken token;
    private @Nullable ScriptToken peekedToken;
    private @Nullable ScriptToken lastToken;

    private @NotNull FunctionContext context;
    private final @NotNull Deque<ClassContext> classes;

    /**
     * The offset of the token at which an arrow function may start: the start of the assignment expression that is parsed.
     */
    private int potentialArrowAt;
    /**
     * The offsets of the first {@code yield} and {@code await} expression and {@code await} name since the parameters of a function started.
     */
    private int yieldPosition;
    private int awaitPosition;
    private int awaitIdentifierPosition;
    private boolean argumentsTrailingComma;
    /**
     * {@code true} while the head of a {@code for await} loop is parsed, where {@code async of} is a name and {@code of}.
     */
    private boolean forAwaitHead;

    private ScriptParser(@NotNull String source) throws ScriptSyntaxException {
        this.source    = source;
        this.tokenizer = new ScriptTokenizer(source);

        this.tokens      = new ArrayList<>();
        this.token       = this.tokenizer.next();
        this.peekedToken = null;
        this.lastToken   = null;

        this.context = FunctionContext.createScript();
        this.classes = new ArrayDeque<>();

        this.potentialArrowAt        = NO_POSITION;
        this.yieldPosition           = NO_POSITION;
        this.awaitPosition           = NO_POSITION;
        this.awaitIdentifierPosition = NO_POSITION;
        this.argumentsTrailingComma  = false;
        this.forAwaitHead            = false;
    }


    private void next() throws ScriptSyntaxException {
        this.tokens.add(this.token);
        this.lastToken = this.token;

        if (this.peekedToken != null) {
            this.token       = this.peekedToken;
            this.peekedToken = null;
        } else {
            this.token = this.tokenizer.next();
        }
    }

    private @NotNull ScriptToken peek() throws ScriptSyntaxException {
        if (this.peekedToken == null) {
            this.peekedToken = this.tokenizer.next();
        }

        return this.peekedToken;
    }

    private boolean eatPunctuator(@NotNull String punctuator) throws ScriptSyntaxException {
        if (!this.token.isPunctuator(punctuator)) {
            return false;
        }

        this.next();

        return true;
    }

    private void expectPunctuator(@NotNull String punctuator) throws ScriptSyntaxException {
        if (!this.eatPunctuator(punctuator)) {
            throw this.createUnexpected();
        }
    }

    /**
     * @return {@code true} if a semicolon may be inserted before the current token, {@code false} otherwise
     */
    private boolean canInsertSemicolon() {
        return this.token.getKind() == ScriptTokenKind.END || this.token.isPunctuator("}") || this.token.hasLineBreakBefore();
    }

    private void consumeSemicolon() throws ScriptSyntaxException {
        if (!this.eatPunctuator(";") && !this.canInsertSemicolon()) {
            throw this.createUnexpected();
        }
    }

    private @NotNull ScriptSyntaxException createError(int offset, @NotNull String message, @Nullable Object @NotNull ... arguments) {
        return ScriptTokenizer.createError(this.source, offset, message, arguments);
    }

    private @NotNull ScriptSyntaxException createUnexpected() {
        ScriptToken unexpected = this.token;

        return switch (unexpected.getKind()) {
            case END -> this.createError(unexpected.getStart(), "Unexpected end of input");
            case NUMBER, BIGINT -> this.createError(unexpected.getStart(), "Unexpected number");
            case STRING -> this.createError(unexpected.getStart(), "Unexpected string");
            case TEMPLATE -> this.createError(unexpected.getStart(), "Unexpected template string");
            case REGEXP -> this.createError(unexpected.getStart(), "Unexpected regular expression");
            case NAME -> KEYWORDS.contains(unexpected.getText())
                         ? this.createError(unexpected.getStart(), "Unexpected token '{0}'", unexpected.getText())
                         : this.createError(unexpected.getStart(), "Unexpected identifier '{0}'", unexpected.getText());
            default -> this.createError(unexpected.getStart(), "Unexpected token '{0}'", unexpected.getText());
        };
    }

    /**
     * Sets the place of a node from the start of a token to the end of the last token read.
     */
    private <T extends SyntaxNode> @NotNull T finish(@NotNull T node, @NotNull ScriptToken start) {
        node.locate(start.getStart(), this.findLastEnd(), start.getLine(), start.getColumn());

        return node;
    }

    /**
     * Sets the place of a node from the start of a node to the end of the last token read.
     */
    private <T extends SyntaxNode> @NotNull T finish(@NotNull T node, @NotNull SyntaxNode start) {
        node.locate(start.getStart(), this.findLastEnd(), start.getLine(), start.getColumn());

        return node;
    }

    private int findLastEnd() {
        return this.lastToken == null ? 0 : this.lastToken.getEnd();
    }

    private @NotNull IdentifierNode createIdentifier(@NotNull ScriptToken nameToken, @NotNull IdentifierNode.Role role) {
        IdentifierNode identifier = new IdentifierNode(nameToken, this.readValue(nameToken), role);

        identifier.locate(nameToken.getStart(), nameToken.getEnd(), nameToken.getLine(), nameToken.getColumn());

        return identifier;
    }

    private @NotNull String readValue(@NotNull ScriptToken valueToken) {
        String value = valueToken.getValue();

        return value != null ? value : valueToken.getText();
    }

    private @NotNull LiteralNode createLiteral(@NotNull ScriptToken literalToken) {
        LiteralNode.Kind kind = switch (literalToken.getKind()) {
            case STRING -> LiteralNode.Kind.STRING;
            case BIGINT -> LiteralNode.Kind.BIGINT;
            case REGEXP -> LiteralNode.Kind.REGEXP;
            case NAME -> literalToken.getText().equals("null") ? LiteralNode.Kind.NULL : LiteralNode.Kind.BOOLEAN;
            default -> LiteralNode.Kind.NUMBER;
        };
        LiteralNode literal = new LiteralNode(kind, literalToken.getText(), this.readValue(literalToken), literalToken.getRegExpFlags());

        literal.locate(literalToken.getStart(), literalToken.getEnd(), literalToken.getLine(), literalToken.getColumn());

        return literal;
    }

    private void checkLegacyOctal(@NotNull ScriptToken literalToken) throws ScriptSyntaxException {
        if (!literalToken.isLegacyOctal() || !this.context.strict) {
            return;
        }

        throw this.createError(literalToken.getStart(), literalToken.getKind() == ScriptTokenKind.STRING
                                                        ? "Octal escape sequences are not allowed in strict mode"
                                                        : "Octal literals are not allowed in strict mode");
    }

    /**
     * Checks that a name may be an identifier where it stands: a variable, a declared name or a label.
     */
    private void checkIdentifierName(@NotNull String name, boolean escaped, int offset, @NotNull IdentifierNode.Role role) throws ScriptSyntaxException {
        if (KEYWORDS.contains(name)) {
            throw escaped
                  ? this.createError(offset, "Keyword must not contain escaped characters")
                  : this.createError(offset, "Unexpected token '{0}'", name);
        }

        if (this.context.strict && STRICT_RESERVED_WORDS.contains(name)) {
            throw this.createError(offset, "Unexpected strict mode reserved word '{0}'", name);
        }

        if (name.equals("yield") && this.context.generator) {
            throw this.createError(offset, "Unexpected identifier 'yield' in a generator");
        }

        if (name.equals("await")) {
            if (this.context.async || this.context.staticBlock) {
                throw this.createError(offset, "Unexpected reserved word 'await'");
            }

            if (this.awaitIdentifierPosition == NO_POSITION) {
                this.awaitIdentifierPosition = offset;
            }
        }

        if (role == IdentifierNode.Role.DECLARATION && this.context.strict && (name.equals(EVAL_NAME) || name.equals(ARGUMENTS_NAME))) {
            throw this.createError(offset, "Unexpected eval or arguments in strict mode");
        }

        if (role == IdentifierNode.Role.REFERENCE && name.equals(ARGUMENTS_NAME) && this.context.argumentsForbidden) {
            throw this.createError(offset, "'arguments' is not allowed in class field initializer or static initialization block");
        }
    }

    private void checkExpressionErrors(@NotNull CoverErrors errors) throws ScriptSyntaxException {
        if (errors.shorthandAssign != NO_POSITION) {
            throw this.createError(errors.shorthandAssign, "Invalid shorthand property initializer");
        }

        if (errors.doubleProto != NO_POSITION) {
            throw this.createError(errors.doubleProto, "Duplicate __proto__ fields are not allowed in object literals");
        }
    }


    private @NotNull ProgramNode parseProgram() throws ScriptSyntaxException {
        List<SyntaxNode> body = this.parseStatements(true);
        ProgramNode program = new ProgramNode(body, this.context.strict);

        program.locate(0, this.source.length(), 1, 1);

        return program;
    }

    /**
     * Parses the statements of a script or a function body with its directives, up to the end of the text or to the <code>}</code> of the body.
     */
    private @NotNull List<SyntaxNode> parseStatements(boolean program) throws ScriptSyntaxException {
        List<SyntaxNode> body = new ArrayList<>();
        List<ScriptToken> legacyDirectives = new ArrayList<>();
        boolean directives = true;

        while (program ? this.token.getKind() != ScriptTokenKind.END : !this.token.isPunctuator("}")) {
            ScriptToken first = this.token;
            SyntaxNode statement = this.parseStatement(StatementContext.LIST);

            if (directives) {
                directives = this.readDirective(statement, first, legacyDirectives);
            }

            body.add(statement);
        }

        return body;
    }

    /**
     * Reads a statement of the directive prologue: a {@code "use strict"} directive makes the function or the script strict.
     *
     * @return {@code true} if the statement is a directive, {@code false} otherwise, where the prologue ends
     */
    private boolean readDirective(@NotNull SyntaxNode statement, @NotNull ScriptToken first, @NotNull List<ScriptToken> legacyDirectives) throws ScriptSyntaxException {
        if (!(statement instanceof ExpressionStatementNode expressionStatement) ||
            !(expressionStatement.getExpression() instanceof LiteralNode literal) || literal.getKind() != LiteralNode.Kind.STRING) {
            return false;
        }

        String text = literal.getText();
        String directive = text.substring(1, text.length() - 1);

        expressionStatement.setDirective(directive);

        if (!directive.equals(USE_STRICT)) {
            if (first.isLegacyOctal()) {
                legacyDirectives.add(first);
            }

            return true;
        }

        if (!legacyDirectives.isEmpty()) {
            throw this.createError(legacyDirectives.getFirst().getStart(), "Octal escape sequences are not allowed in strict mode");
        }

        this.context.strict = true;

        if (this.context.useStrictToken == null) {
            this.context.useStrictToken = first;
        }

        return true;
    }

    private @NotNull SyntaxNode parseStatement(@NotNull StatementContext statementContext) throws ScriptSyntaxException {
        ScriptToken start = this.token;

        if (start.isPunctuator("{")) {
            return this.parseBlock();
        }

        if (start.isPunctuator(";")) {
            this.next();

            return this.finish(new EmptyNode(), start);
        }

        if (start.isName("let") && this.isLetDeclaration(statementContext)) {
            this.requireStatementList(start, statementContext);

            return this.parseVariableStatement(start, VariableNode.Kind.LET);
        }

        if (start.isName("async") && this.isAsyncFunction()) {
            if (statementContext != StatementContext.LIST) {
                throw this.createError(start.getStart(), "Async functions can only be declared at the top level or inside a block");
            }

            this.next();

            return this.parseFunction(start, true, true);
        }

        if (start.isName("import") && !this.peek().isPunctuator("(") && !this.peek().isPunctuator(".")) {
            throw this.createError(start.getStart(), "Cannot use import statement outside a module");
        }

        if (start.getKind() == ScriptTokenKind.NAME && !start.isEscaped()) {
            SyntaxNode statement = switch (start.getText()) {
                case "var" -> this.parseVariableStatement(start, VariableNode.Kind.VAR);
                case "const" -> {
                    this.requireStatementList(start, statementContext);

                    yield this.parseVariableStatement(start, VariableNode.Kind.CONST);
                }
                case "function" -> this.parseFunctionStatement(start, statementContext);
                case "class" -> {
                    this.requireStatementList(start, statementContext);

                    yield this.parseClass(start, true);
                }
                case "if" -> this.parseIf(start);
                case "for" -> this.parseFor(start);
                case "while" -> this.parseWhile(start);
                case "do" -> this.parseDoWhile(start);
                case "return" -> this.parseReturn(start);
                case "break", "continue" -> this.parseJump(start);
                case "throw" -> this.parseThrow(start);
                case "try" -> this.parseTry(start);
                case "switch" -> this.parseSwitch(start);
                case "with" -> this.parseWith(start);
                case "debugger" -> {
                    this.next();
                    this.consumeSemicolon();

                    yield this.finish(new DebuggerNode(), start);
                }
                case "export" -> throw this.createError(start.getStart(), "Unexpected token 'export'");
                default -> null;
            };

            if (statement != null) {
                return statement;
            }
        }

        return this.parseExpressionStatement(start, statementContext);
    }

    private void requireStatementList(@NotNull ScriptToken start, @NotNull StatementContext statementContext) throws ScriptSyntaxException {
        if (statementContext != StatementContext.LIST) {
            throw this.createError(start.getStart(), "Lexical declaration cannot appear in a single-statement context");
        }
    }

    /**
     * @return {@code true} if the current {@code let} starts a declaration, {@code false} otherwise, where it is a name
     */
    private boolean isLetDeclaration(@NotNull StatementContext statementContext) throws ScriptSyntaxException {
        ScriptToken next = this.peek();

        if (next.isPunctuator("[")) {
            return true;
        }

        boolean declarationStart = next.isPunctuator("{") ||
                                   next.getKind() == ScriptTokenKind.NAME && (next.isEscaped() || !KEYWORDS.contains(next.getText()));

        return declarationStart && (statementContext == StatementContext.LIST || !next.hasLineBreakBefore());
    }

    /**
     * @return {@code true} if the current {@code async} starts an async function, {@code false} otherwise
     */
    private boolean isAsyncFunction() throws ScriptSyntaxException {
        ScriptToken next = this.peek();

        return next.isName("function") && !next.hasLineBreakBefore();
    }

    private @NotNull SyntaxNode parseExpressionStatement(@NotNull ScriptToken start, @NotNull StatementContext statementContext) throws ScriptSyntaxException {
        SyntaxNode expression = this.parseExpression(false, null);

        if (expression instanceof IdentifierNode identifier && this.token.isPunctuator(":")) {
            return this.parseLabelled(start, identifier, statementContext);
        }

        this.consumeSemicolon();

        return this.finish(new ExpressionStatementNode(expression), start);
    }

    private @NotNull SyntaxNode parseLabelled(@NotNull ScriptToken start, @NotNull IdentifierNode identifier,
                                              @NotNull StatementContext statementContext) throws ScriptSyntaxException {
        List<Label> labels = this.context.labels;
        String name = identifier.getName();

        this.next();

        for (Label label : labels) {
            if (label.name.equals(name)) {
                throw this.createError(identifier.getStart(), "Label '{0}' has already been declared", name);
            }
        }

        boolean loop = this.token.isName("for") || this.token.isName("while") || this.token.isName("do");

        for (int index = labels.size() - 1; index >= 0; index--) {
            Label label = labels.get(index);

            if (label.statementStart != start.getStart()) {
                break;
            }

            label.statementStart = this.token.getStart();
            label.loop           = loop;
        }

        labels.add(new Label(name, loop, this.token.getStart()));
        identifier.setRole(IdentifierNode.Role.LABEL);

        boolean list = statementContext == StatementContext.LIST || statementContext == StatementContext.LABELLED;
        SyntaxNode body = this.parseStatement(list ? StatementContext.LABELLED : StatementContext.OTHER);

        labels.removeLast();

        return this.finish(new LabelNode(identifier, body), start);
    }

    private @NotNull BlockNode parseBlock() throws ScriptSyntaxException {
        ScriptToken start = this.token;
        List<SyntaxNode> body = new ArrayList<>();

        this.expectPunctuator("{");

        while (!this.token.isPunctuator("}")) {
            body.add(this.parseStatement(StatementContext.LIST));
        }

        this.next();

        return this.finish(new BlockNode(body), start);
    }

    private @NotNull VariableNode parseVariableStatement(@NotNull ScriptToken start, @NotNull VariableNode.Kind kind) throws ScriptSyntaxException {
        this.next();

        VariableNode declaration = this.parseVariableDeclarations(start, kind, false, false);

        this.consumeSemicolon();

        return this.finish(declaration, start);
    }

    /**
     * Parses the declarators of a declaration after its keyword.
     *
     * @param forHead {@code true} in the head of a {@code for} loop, where the parser checks the initializers once it knows the kind of the loop
     */
    private @NotNull VariableNode parseVariableDeclarations(@NotNull ScriptToken start, @NotNull VariableNode.Kind kind, boolean noIn,
                                                            boolean forHead) throws ScriptSyntaxException {
        List<DeclaratorNode> declarators = new ArrayList<>();
        boolean lexical = kind != VariableNode.Kind.VAR;

        do {
            ScriptToken declaratorStart = this.token;
            SyntaxNode target = this.parseBindingTarget(lexical);
            SyntaxNode initializer = null;

            if (this.eatPunctuator("=")) {
                initializer = this.parseMaybeAssign(noIn, null);
            } else if (!forHead) {
                this.checkDeclaratorInitializer(kind, target);
            }

            declarators.add(this.finish(new DeclaratorNode(target, initializer), declaratorStart));
        } while (this.eatPunctuator(","));

        return this.finish(new VariableNode(kind, declarators), start);
    }

    /**
     * Checks a declarator without an initializer: a {@code const} and a pattern need one.
     */
    private void checkDeclaratorInitializer(@NotNull VariableNode.Kind kind, @NotNull SyntaxNode target) throws ScriptSyntaxException {
        if (kind == VariableNode.Kind.CONST) {
            throw this.createError(this.token.getStart(), "Missing initializer in const declaration");
        }

        if (!(target instanceof IdentifierNode)) {
            throw this.createError(this.token.getStart(), "Missing initializer in destructuring declaration");
        }
    }

    private @NotNull SyntaxNode parseBindingTarget(boolean lexical) throws ScriptSyntaxException {
        if (this.token.isPunctuator("[")) {
            return this.parseArrayPattern(lexical);
        }

        if (this.token.isPunctuator("{")) {
            return this.parseObjectPattern(lexical);
        }

        return this.parseBindingIdentifier(lexical);
    }

    private @NotNull IdentifierNode parseBindingIdentifier(boolean lexical) throws ScriptSyntaxException {
        ScriptToken nameToken = this.token;

        if (nameToken.getKind() != ScriptTokenKind.NAME) {
            throw this.createUnexpected();
        }

        String name = this.readValue(nameToken);

        this.checkIdentifierName(name, nameToken.isEscaped(), nameToken.getStart(), IdentifierNode.Role.DECLARATION);

        if (lexical && name.equals("let")) {
            throw this.createError(nameToken.getStart(), "let is disallowed as a lexically bound name");
        }

        this.next();

        return this.createIdentifier(nameToken, IdentifierNode.Role.DECLARATION);
    }

    private @NotNull SyntaxNode parseBindingElement(boolean lexical) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        SyntaxNode target = this.parseBindingTarget(lexical);

        if (!this.eatPunctuator("=")) {
            return target;
        }

        return this.finish(new DefaultValueNode(target, this.parseMaybeAssign(false, null)), start);
    }

    private @NotNull ArrayNode parseArrayPattern(boolean lexical) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        List<SyntaxNode> elements = new ArrayList<>();

        this.next();

        while (!this.token.isPunctuator("]")) {
            if (this.eatPunctuator(",")) {
                elements.add(null);
                continue;
            }

            if (this.token.isPunctuator("...")) {
                ScriptToken restStart = this.token;

                this.next();
                elements.add(this.finish(new RestNode(this.parseBindingTarget(lexical)), restStart));

                if (!this.token.isPunctuator("]")) {
                    throw this.createError(this.token.getStart(), "Rest element must be last element");
                }

                break;
            }

            elements.add(this.parseBindingElement(lexical));

            if (!this.token.isPunctuator("]")) {
                this.expectPunctuator(",");
            }
        }

        this.next();

        return this.finish(new ArrayNode(elements, false, true), start);
    }

    private @NotNull ObjectNode parseObjectPattern(boolean lexical) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        List<SyntaxNode> properties = new ArrayList<>();

        this.next();

        while (!this.token.isPunctuator("}")) {
            ScriptToken propertyStart = this.token;

            if (this.token.isPunctuator("...")) {
                this.next();
                properties.add(this.finish(new RestNode(this.parseBindingIdentifier(lexical)), propertyStart));

                if (!this.token.isPunctuator("}")) {
                    throw this.createError(this.token.getStart(), "Rest element must be last element");
                }

                break;
            }

            PropertyKey key = this.parsePropertyName(false);

            if (this.eatPunctuator(":")) {
                SyntaxNode value = this.parseBindingElement(lexical);

                properties.add(this.finish(new PropertyNode(PropertyNode.Kind.VALUE, key.node, key.computed, false, value), propertyStart));
            } else {
                if (key.computed || !(key.node instanceof IdentifierNode identifier)) {
                    throw this.createUnexpected();
                }

                this.checkIdentifierName(identifier.getName(), identifier.isEscaped(), identifier.getStart(), IdentifierNode.Role.DECLARATION);

                if (lexical && identifier.getName().equals("let")) {
                    throw this.createError(identifier.getStart(), "let is disallowed as a lexically bound name");
                }

                identifier.setRole(IdentifierNode.Role.DECLARATION);

                SyntaxNode value = identifier;

                if (this.eatPunctuator("=")) {
                    value = this.finish(new DefaultValueNode(identifier, this.parseMaybeAssign(false, null)), identifier);
                }

                properties.add(this.finish(new PropertyNode(PropertyNode.Kind.VALUE, identifier, false, true, value), propertyStart));
            }

            if (!this.token.isPunctuator("}")) {
                this.expectPunctuator(",");
            }
        }

        this.next();

        return this.finish(new ObjectNode(properties, false, true), start);
    }

    private @NotNull FunctionNode parseFunctionStatement(@NotNull ScriptToken start, @NotNull StatementContext statementContext) throws ScriptSyntaxException {
        if (statementContext != StatementContext.LIST) {
            boolean allowed = !this.context.strict && (statementContext == StatementContext.IF_BODY || statementContext == StatementContext.LABELLED);

            if (!allowed) {
                throw this.createError(start.getStart(), this.context.strict
                                                         ? "In strict mode code, functions can only be declared at top level or inside a block"
                                                         : "Functions can only be declared at top level, inside a block, or as the body of an if statement");
            }

            if (this.peek().isPunctuator("*")) {
                throw this.createError(start.getStart(), "Generators can only be declared at the top level or inside a block");
            }
        }

        return this.parseFunction(start, true, false);
    }

    /**
     * Parses a function declaration or expression from its {@code function} keyword, after {@code async} if it has one.
     */
    private @NotNull FunctionNode parseFunction(@NotNull ScriptToken start, boolean statement, boolean async) throws ScriptSyntaxException {
        this.next();

        boolean generator = this.eatPunctuator("*");
        IdentifierNode name = null;

        if (statement) {
            if (this.token.getKind() != ScriptTokenKind.NAME) {
                throw this.createError(this.token.getStart(), "Function statements require a function name");
            }

            name = this.parseBindingIdentifier(false);
        }

        FunctionContext outer = this.context;

        this.context = FunctionContext.createFunction(async, generator, outer.strict);

        if (!statement && this.token.getKind() == ScriptTokenKind.NAME) {
            name = this.parseBindingIdentifier(false);
        }

        FunctionNode function = this.parseFunctionRest(start, statement ? FunctionNode.Kind.DECLARATION : FunctionNode.Kind.EXPRESSION, name, false);

        this.context = outer;

        return function;
    }

    /**
     * Parses the parameters and the body of a function in the function's context and checks its parameters.
     *
     * @param uniqueParameters {@code true} if the parameters must have different names, as those of a method
     */
    private @NotNull FunctionNode parseFunctionRest(@NotNull ScriptToken start, @NotNull FunctionNode.Kind kind, @Nullable IdentifierNode name,
                                                    boolean uniqueParameters) throws ScriptSyntaxException {
        int outerYieldPosition = this.yieldPosition;
        int outerAwaitPosition = this.awaitPosition;
        int outerAwaitIdentifierPosition = this.awaitIdentifierPosition;

        this.yieldPosition           = NO_POSITION;
        this.awaitPosition           = NO_POSITION;
        this.awaitIdentifierPosition = NO_POSITION;

        List<SyntaxNode> parameters = this.parseParameters();

        if (this.yieldPosition != NO_POSITION) {
            throw this.createError(this.yieldPosition, "Yield expression not allowed in formal parameter");
        }

        if (this.awaitPosition != NO_POSITION) {
            throw this.createError(this.awaitPosition, "Illegal await-expression in formal parameters of async function");
        }

        BlockNode body = this.parseFunctionBody();

        this.yieldPosition           = outerYieldPosition;
        this.awaitPosition           = outerAwaitPosition;
        this.awaitIdentifierPosition = outerAwaitIdentifierPosition;

        FunctionNode function = this.finish(new FunctionNode(kind, name, parameters, body, this.context.async, this.context.generator,
                                                             this.context.strict), start);

        this.checkParameters(function, uniqueParameters);

        return function;
    }

    private @NotNull List<SyntaxNode> parseParameters() throws ScriptSyntaxException {
        List<SyntaxNode> parameters = new ArrayList<>();

        this.expectPunctuator("(");

        while (!this.token.isPunctuator(")")) {
            if (this.token.isPunctuator("...")) {
                ScriptToken restStart = this.token;

                this.next();
                parameters.add(this.finish(new RestNode(this.parseBindingTarget(false)), restStart));

                if (this.token.isPunctuator("=")) {
                    throw this.createError(this.token.getStart(), "Rest parameter may not have a default initializer");
                }

                if (!this.token.isPunctuator(")")) {
                    throw this.createError(this.token.getStart(), "Rest parameter must be last formal parameter");
                }

                break;
            }

            parameters.add(this.parseBindingElement(false));

            if (!this.token.isPunctuator(")")) {
                this.expectPunctuator(",");
            }
        }

        this.next();

        return parameters;
    }

    private @NotNull BlockNode parseFunctionBody() throws ScriptSyntaxException {
        ScriptToken start = this.token;

        this.expectPunctuator("{");

        List<SyntaxNode> body = this.parseStatements(false);

        this.next();

        return this.finish(new BlockNode(body), start);
    }

    /**
     * Checks the parameters of a parsed function: a {@code "use strict"} directive needs plain parameters, strict code refuses {@code eval},
     * {@code arguments} and the strict reserved words as names, and strict code, parameters that are not plain names, arrow functions and
     * methods refuse a name twice.
     */
    private void checkParameters(@NotNull FunctionNode function, boolean uniqueParameters) throws ScriptSyntaxException {
        boolean simple = function.hasSimpleParameters();
        ScriptToken useStrictToken = this.context.useStrictToken;

        if (useStrictToken != null && !simple) {
            throw this.createError(useStrictToken.getStart(), "Illegal 'use strict' directive in function with non-simple parameter list");
        }

        List<IdentifierNode> names = new ArrayList<>();

        for (SyntaxNode parameter : function.getParameters()) {
            ScriptSyntaxUtils.collectTargetNames(parameter, names);
        }

        if (function.isStrict()) {
            if (function.getName() != null) {
                this.checkStrictBindingName(function.getName());
            }

            for (IdentifierNode name : names) {
                this.checkStrictBindingName(name);
            }
        }

        if (function.isStrict() || !simple || uniqueParameters) {
            Set<String> seen = new HashSet<>();

            for (IdentifierNode name : names) {
                if (!seen.add(name.getName())) {
                    throw this.createError(name.getStart(), "Duplicate parameter name not allowed in this context");
                }
            }
        }
    }

    private void checkStrictBindingName(@NotNull IdentifierNode name) throws ScriptSyntaxException {
        if (name.getName().equals(EVAL_NAME) || name.getName().equals(ARGUMENTS_NAME)) {
            throw this.createError(name.getStart(), "Unexpected eval or arguments in strict mode");
        }

        if (STRICT_RESERVED_WORDS.contains(name.getName())) {
            throw this.createError(name.getStart(), "Unexpected strict mode reserved word '{0}'", name.getName());
        }
    }

    private @NotNull ClassNode parseClass(@NotNull ScriptToken start, boolean statement) throws ScriptSyntaxException {
        FunctionContext classContext = this.context;
        boolean outerStrict = classContext.strict;

        this.next();
        classContext.strict = true;

        IdentifierNode name = null;

        if (this.token.getKind() == ScriptTokenKind.NAME && !this.token.isName("extends")) {
            name = this.parseBindingIdentifier(true);
        } else if (statement) {
            throw this.createError(this.token.getStart(), "A class name is required");
        }

        SyntaxNode superClass = null;

        if (this.token.isName("extends")) {
            this.next();
            superClass = this.parseExpressionSubscripts(null, false);
        }

        this.expectPunctuator("{");

        ClassContext privateNames = new ClassContext();
        List<ClassMemberNode> members = new ArrayList<>();
        boolean constructorSeen = false;

        this.classes.push(privateNames);

        while (!this.token.isPunctuator("}")) {
            if (this.eatPunctuator(";")) {
                continue;
            }

            ClassMemberNode member = this.parseClassMember(superClass != null, privateNames);

            if (member.getKind() == ClassMemberNode.Kind.CONSTRUCTOR) {
                if (constructorSeen) {
                    throw this.createError(member.getStart(), "A class may only have one constructor");
                }

                constructorSeen = true;
            }

            members.add(member);
        }

        this.next();
        this.classes.pop();

        for (PrivateNameNode used : privateNames.usedNames) {
            if (privateNames.declaredNames.containsKey(used.getName())) {
                continue;
            }

            ClassContext outerClass = this.classes.peek();

            if (outerClass == null) {
                throw this.createError(used.getStart(), "Private field '#{0}' must be declared in an enclosing class", used.getName());
            }

            outerClass.usedNames.add(used);
        }

        classContext.strict = outerStrict;

        return this.finish(new ClassNode(statement, name, superClass, members), start);
    }

    private @NotNull ClassMemberNode parseClassMember(boolean derived, @NotNull ClassContext privateNames) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        boolean staticMember = false;
        boolean async = false;
        boolean generator = false;
        ClassMemberNode.Kind accessor = null;
        PropertyKey key = null;

        if (this.token.isName("static")) {
            ScriptToken staticToken = this.token;

            this.next();

            if (this.token.isPunctuator("{")) {
                return this.parseStaticBlock(start);
            }

            if (this.isClassMemberEnd()) {
                key = new PropertyKey(this.createIdentifier(staticToken, IdentifierNode.Role.PROPERTY), false);
            } else {
                staticMember = true;
            }
        }

        if (key == null && this.token.isName("async")) {
            ScriptToken asyncToken = this.token;

            this.next();

            if (this.isClassMemberEnd() || this.token.hasLineBreakBefore()) {
                key = new PropertyKey(this.createIdentifier(asyncToken, IdentifierNode.Role.PROPERTY), false);
            } else {
                async = true;
            }
        }

        if (key == null && this.eatPunctuator("*")) {
            generator = true;
        }

        if (key == null && !async && !generator && (this.token.isName("get") || this.token.isName("set"))) {
            ScriptToken accessorToken = this.token;

            this.next();

            if (this.isClassMemberEnd()) {
                key = new PropertyKey(this.createIdentifier(accessorToken, IdentifierNode.Role.PROPERTY), false);
            } else {
                accessor = accessorToken.isName("get") ? ClassMemberNode.Kind.GETTER : ClassMemberNode.Kind.SETTER;
            }
        }

        if (key == null) {
            key = this.parsePropertyName(true);
        }

        String keyName = key.findName();

        if (key.node instanceof PrivateNameNode privateName && privateName.getName().equals(CONSTRUCTOR_NAME)) {
            throw this.createError(key.node.getStart(), "Classes may not have a private field named '#constructor'");
        }

        if (staticMember && PROTOTYPE_NAME.equals(keyName)) {
            throw this.createError(key.node.getStart(), "Classes may not have a static property named 'prototype'");
        }

        if (this.token.isPunctuator("(") || async || generator || accessor != null) {
            boolean constructor = !staticMember && CONSTRUCTOR_NAME.equals(keyName);

            if (constructor && (accessor != null || async || generator)) {
                throw this.createError(key.node.getStart(), "Class constructor may not be an accessor, an async method or a generator");
            }

            ClassMemberNode.Kind kind = constructor ? ClassMemberNode.Kind.CONSTRUCTOR : accessor != null ? accessor : ClassMemberNode.Kind.METHOD;
            int parameterCount = switch (kind) {
                case GETTER -> GETTER_PARAMETER_COUNT;
                case SETTER -> SETTER_PARAMETER_COUNT;
                default -> ANY_PARAMETER_COUNT;
            };
            FunctionNode value = this.parseMethod(async, generator, constructor && derived, parameterCount);

            if (key.node instanceof PrivateNameNode privateName) {
                this.declarePrivateName(privateNames, privateName, kind, staticMember);
            }

            return this.finish(new ClassMemberNode(kind, staticMember, key.node, key.computed, value), start);
        }

        if (CONSTRUCTOR_NAME.equals(keyName)) {
            throw this.createError(key.node.getStart(), "Classes may not have a field named 'constructor'");
        }

        SyntaxNode value = null;

        if (this.eatPunctuator("=")) {
            FunctionContext outer = this.context;

            this.context = FunctionContext.createFieldInitializer();
            value        = this.parseMaybeAssign(false, null);
            this.context = outer;
        }

        this.consumeSemicolon();

        if (key.node instanceof PrivateNameNode privateName) {
            this.declarePrivateName(privateNames, privateName, ClassMemberNode.Kind.FIELD, staticMember);
        }

        return this.finish(new ClassMemberNode(ClassMemberNode.Kind.FIELD, staticMember, key.node, key.computed, value), start);
    }

    /**
     * Checks whether the current token ends a class member name, which makes a {@code static}, {@code async}, {@code get} or {@code set}
     * before it the name.
     *
     * @return {@code true} if the current token ends a class member name, {@code false} otherwise
     */
    private boolean isClassMemberEnd() {
        return this.token.isPunctuator("(") || this.token.isPunctuator("=") || this.token.isPunctuator(";") || this.token.isPunctuator("}") ||
               this.token.getKind() == ScriptTokenKind.END;
    }

    private @NotNull ClassMemberNode parseStaticBlock(@NotNull ScriptToken start) throws ScriptSyntaxException {
        ScriptToken blockStart = this.token;
        FunctionContext outer = this.context;
        List<SyntaxNode> body = new ArrayList<>();

        this.context = FunctionContext.createStaticBlock();
        this.next();

        while (!this.token.isPunctuator("}")) {
            body.add(this.parseStatement(StatementContext.LIST));
        }

        this.next();
        this.context = outer;

        BlockNode block = this.finish(new BlockNode(body), blockStart);

        return this.finish(new ClassMemberNode(ClassMemberNode.Kind.STATIC_BLOCK, true, null, false, block), start);
    }

    private void declarePrivateName(@NotNull ClassContext privateNames, @NotNull PrivateNameNode name, @NotNull ClassMemberNode.Kind kind,
                                    boolean staticMember) throws ScriptSyntaxException {
        int bits = switch (kind) {
            case GETTER -> PRIVATE_GETTER;
            case SETTER -> PRIVATE_SETTER;
            default -> PRIVATE_OTHER;
        } | (staticMember ? PRIVATE_STATIC : 0);
        Integer existing = privateNames.declaredNames.get(name.getName());

        if (existing != null && ((existing & bits & PRIVATE_OTHER) != 0 || (existing & PRIVATE_STATIC) != (bits & PRIVATE_STATIC))) {
            throw this.createError(name.getStart(), "Identifier '#{0}' has already been declared", name.getName());
        }

        privateNames.declaredNames.put(name.getName(), existing == null ? bits : existing | bits);
    }

    private void usePrivateName(@NotNull PrivateNameNode name) throws ScriptSyntaxException {
        ClassContext privateNames = this.classes.peek();

        if (privateNames == null) {
            throw this.createError(name.getStart(), "Private field '#{0}' must be declared in an enclosing class", name.getName());
        }

        privateNames.usedNames.add(name);
    }

    /**
     * Parses a method, getter, setter or constructor from its parameters.
     *
     * @param parameterCount the number of parameters the method must have, or {@value #ANY_PARAMETER_COUNT}
     */
    private @NotNull FunctionNode parseMethod(boolean async, boolean generator, boolean superCallAllowed, int parameterCount) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        FunctionContext outer = this.context;

        this.context = FunctionContext.createMethod(async, generator, superCallAllowed, outer.strict);

        FunctionNode function = this.parseFunctionRest(start, FunctionNode.Kind.METHOD, null, true);

        this.context = outer;

        List<SyntaxNode> parameters = function.getParameters();

        if (parameterCount == GETTER_PARAMETER_COUNT && !parameters.isEmpty()) {
            throw this.createError(start.getStart(), "Getter must not have any formal parameters");
        }

        if (parameterCount == SETTER_PARAMETER_COUNT && parameters.size() != SETTER_PARAMETER_COUNT) {
            throw this.createError(start.getStart(), "Setter must have exactly one formal parameter");
        }

        return function;
    }

    private @NotNull PropertyKey parsePropertyName(boolean classMember) throws ScriptSyntaxException {
        ScriptToken keyToken = this.token;

        switch (keyToken.getKind()) {
            case NAME -> {
                this.next();

                return new PropertyKey(this.createIdentifier(keyToken, IdentifierNode.Role.PROPERTY), false);
            }
            case STRING, NUMBER, BIGINT -> {
                this.checkLegacyOctal(keyToken);
                this.next();

                return new PropertyKey(this.createLiteral(keyToken), false);
            }
            case PRIVATE_NAME -> {
                if (classMember) {
                    this.next();

                    return new PropertyKey(this.createPrivateName(keyToken), false);
                }
            }
            case PUNCTUATOR -> {
                if (keyToken.isPunctuator("[")) {
                    this.next();

                    SyntaxNode expression = this.parseMaybeAssign(false, null);

                    this.expectPunctuator("]");

                    return new PropertyKey(expression, true);
                }
            }
            default -> {
            }
        }

        throw this.createUnexpected();
    }

    private @NotNull PrivateNameNode createPrivateName(@NotNull ScriptToken nameToken) {
        PrivateNameNode name = new PrivateNameNode(this.readValue(nameToken));

        name.locate(nameToken.getStart(), nameToken.getEnd(), nameToken.getLine(), nameToken.getColumn());

        return name;
    }

    private @NotNull SyntaxNode parseIf(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();
        this.expectPunctuator("(");

        SyntaxNode test = this.parseExpression(false, null);

        this.expectPunctuator(")");

        SyntaxNode consequent = this.parseStatement(StatementContext.IF_BODY);
        SyntaxNode alternate = null;

        if (this.token.isName("else")) {
            this.next();
            alternate = this.parseStatement(StatementContext.IF_BODY);
        }

        return this.finish(new IfNode(test, consequent, alternate), start);
    }

    private @NotNull SyntaxNode parseLoopBody() throws ScriptSyntaxException {
        this.context.loopDepth++;
        this.context.breakableDepth++;

        SyntaxNode body = this.parseStatement(StatementContext.OTHER);

        this.context.loopDepth--;
        this.context.breakableDepth--;

        return body;
    }

    private @NotNull SyntaxNode parseWhile(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();
        this.expectPunctuator("(");

        SyntaxNode test = this.parseExpression(false, null);

        this.expectPunctuator(")");

        SyntaxNode body = this.parseLoopBody();

        return this.finish(new WhileNode(test, body, false), start);
    }

    private @NotNull SyntaxNode parseDoWhile(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();

        SyntaxNode body = this.parseLoopBody();

        if (!this.token.isName("while")) {
            throw this.createUnexpected();
        }

        this.next();
        this.expectPunctuator("(");

        SyntaxNode test = this.parseExpression(false, null);

        this.expectPunctuator(")");
        this.eatPunctuator(";");

        return this.finish(new WhileNode(test, body, true), start);
    }

    private @NotNull SyntaxNode parseFor(@NotNull ScriptToken start) throws ScriptSyntaxException {
        boolean await = false;

        this.next();

        if (this.token.isName("await")) {
            if (!this.context.async) {
                throw this.createError(this.token.getStart(), "for await is only valid in async functions");
            }

            await = true;
            this.next();
        }

        this.expectPunctuator("(");

        if (this.token.isPunctuator(";")) {
            if (await) {
                throw this.createUnexpected();
            }

            return this.parseForRest(start, null);
        }

        ScriptToken initStart = this.token;
        VariableNode.Kind kind = null;

        if (initStart.isName("var")) {
            kind = VariableNode.Kind.VAR;
        } else if (initStart.isName("const")) {
            kind = VariableNode.Kind.CONST;
        } else if (initStart.isName("let") && this.isLetDeclaration(StatementContext.LIST)) {
            kind = VariableNode.Kind.LET;
        }

        if (kind != null) {
            this.next();

            VariableNode declaration = this.parseVariableDeclarations(initStart, kind, true, true);
            List<DeclaratorNode> declarators = declaration.getDeclarators();

            if ((this.token.isName("in") || this.token.isName("of")) && declarators.size() == 1) {
                boolean of = this.token.isName("of");
                DeclaratorNode declarator = declarators.getFirst();
                boolean initializerAllowed = !of && !this.context.strict && kind == VariableNode.Kind.VAR &&
                                             declarator.getTarget() instanceof IdentifierNode;

                if (await && !of) {
                    throw this.createUnexpected();
                }

                if (declarator.getInitializer() != null && !initializerAllowed) {
                    throw this.createError(declarator.getStart(), "for-{0} loop variable declaration may not have an initializer", of ? "of" : "in");
                }

                return this.parseForIn(start, of, await, declaration);
            }

            if (await) {
                throw this.createUnexpected();
            }

            for (DeclaratorNode declarator : declarators) {
                if (declarator.getInitializer() == null) {
                    this.checkDeclaratorInitializer(kind, declarator.getTarget());
                }
            }

            return this.parseForRest(start, declaration);
        }

        boolean startsWithAsync = initStart.isName("async");
        CoverErrors errors = new CoverErrors();

        this.forAwaitHead = await;

        SyntaxNode initializer = this.parseExpression(true, errors);

        this.forAwaitHead = false;

        if (this.token.isName("in") || this.token.isName("of")) {
            boolean of = this.token.isName("of");

            if (await && !of) {
                throw this.createUnexpected();
            }

            if (of && !await && startsWithAsync && initializer instanceof IdentifierNode) {
                throw this.createError(initializer.getStart(), "The left-hand side of a for-of loop may not be 'async'");
            }

            SyntaxNode target;

            if (initializer instanceof ObjectNode || initializer instanceof ArrayNode) {
                target = this.toAssignable(initializer, false);
            } else {
                this.checkExpressionErrors(errors);
                target = this.checkSimpleTarget(initializer, "Invalid left-hand side in for-loop");
            }

            return this.parseForIn(start, of, await, target);
        }

        this.checkExpressionErrors(errors);

        if (await) {
            throw this.createUnexpected();
        }

        return this.parseForRest(start, initializer);
    }

    private @NotNull SyntaxNode parseForRest(@NotNull ScriptToken start, @Nullable SyntaxNode initializer) throws ScriptSyntaxException {
        this.expectPunctuator(";");

        SyntaxNode test = this.token.isPunctuator(";") ? null : this.parseExpression(false, null);

        this.expectPunctuator(";");

        SyntaxNode update = this.token.isPunctuator(")") ? null : this.parseExpression(false, null);

        this.expectPunctuator(")");

        SyntaxNode body = this.parseLoopBody();

        return this.finish(new ForNode(initializer, test, update, body), start);
    }

    private @NotNull SyntaxNode parseForIn(@NotNull ScriptToken start, boolean of, boolean await, @NotNull SyntaxNode left) throws ScriptSyntaxException {
        this.next();

        SyntaxNode right = of ? this.parseMaybeAssign(false, null) : this.parseExpression(false, null);

        this.expectPunctuator(")");

        SyntaxNode body = this.parseLoopBody();

        return this.finish(new ForInNode(of, await, left, right, body), start);
    }

    private @NotNull SyntaxNode parseReturn(@NotNull ScriptToken start) throws ScriptSyntaxException {
        if (!this.context.returnAllowed) {
            throw this.createError(start.getStart(), "Illegal return statement");
        }

        this.next();

        SyntaxNode argument = this.token.isPunctuator(";") || this.canInsertSemicolon() ? null : this.parseExpression(false, null);

        this.consumeSemicolon();

        return this.finish(new ReturnNode(argument), start);
    }

    private @NotNull SyntaxNode parseJump(@NotNull ScriptToken start) throws ScriptSyntaxException {
        boolean continuing = start.isName("continue");
        IdentifierNode label = null;

        this.next();

        if (this.token.getKind() == ScriptTokenKind.NAME && !this.canInsertSemicolon()) {
            ScriptToken labelToken = this.token;
            String name = this.readValue(labelToken);
            Label target = null;

            this.checkIdentifierName(name, labelToken.isEscaped(), labelToken.getStart(), IdentifierNode.Role.LABEL);
            this.next();
            label = this.createIdentifier(labelToken, IdentifierNode.Role.LABEL);

            for (Label candidate : this.context.labels) {
                if (candidate.name.equals(name)) {
                    target = candidate;
                }
            }

            if (target == null) {
                throw this.createError(labelToken.getStart(), "Undefined label '{0}'", name);
            }

            if (continuing && !target.loop) {
                throw this.createError(labelToken.getStart(), "Illegal continue statement: '{0}' does not denote an iteration statement", name);
            }
        } else if (continuing ? this.context.loopDepth == 0 : this.context.breakableDepth == 0) {
            throw this.createError(start.getStart(), continuing
                                                     ? "Illegal continue statement: no surrounding iteration statement"
                                                     : "Illegal break statement");
        }

        this.consumeSemicolon();

        return this.finish(new JumpNode(continuing, label), start);
    }

    private @NotNull SyntaxNode parseThrow(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();

        if (this.token.hasLineBreakBefore()) {
            throw this.createError(this.token.getStart(), "Illegal newline after throw");
        }

        SyntaxNode argument = this.parseExpression(false, null);

        this.consumeSemicolon();

        return this.finish(new ThrowNode(argument), start);
    }

    private @NotNull SyntaxNode parseTry(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();

        BlockNode block = this.parseBlock();
        CatchNode handler = null;
        BlockNode finalizer = null;

        if (this.token.isName("catch")) {
            ScriptToken catchStart = this.token;
            SyntaxNode parameter = null;

            this.next();

            if (this.eatPunctuator("(")) {
                parameter = this.parseBindingTarget(false);
                this.expectPunctuator(")");
            }

            BlockNode body = this.parseBlock();

            handler = this.finish(new CatchNode(parameter, body), catchStart);
        }

        if (this.token.isName("finally")) {
            this.next();
            finalizer = this.parseBlock();
        }

        if (handler == null && finalizer == null) {
            throw this.createError(this.token.getStart(), "Missing catch or finally after try");
        }

        return this.finish(new TryNode(block, handler, finalizer), start);
    }

    private @NotNull SyntaxNode parseSwitch(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();
        this.expectPunctuator("(");

        SyntaxNode discriminant = this.parseExpression(false, null);
        List<SwitchCaseNode> cases = new ArrayList<>();
        boolean defaultSeen = false;

        this.expectPunctuator(")");
        this.expectPunctuator("{");
        this.context.breakableDepth++;

        while (!this.token.isPunctuator("}")) {
            ScriptToken caseStart = this.token;
            SyntaxNode test = null;
            List<SyntaxNode> body = new ArrayList<>();

            if (caseStart.isName("case")) {
                this.next();
                test = this.parseExpression(false, null);
            } else if (caseStart.isName("default")) {
                if (defaultSeen) {
                    throw this.createError(caseStart.getStart(), "More than one default clause in switch statement");
                }

                defaultSeen = true;
                this.next();
            } else {
                throw this.createUnexpected();
            }

            this.expectPunctuator(":");

            while (!this.token.isPunctuator("}") && !this.token.isName("case") && !this.token.isName("default")) {
                body.add(this.parseStatement(StatementContext.LIST));
            }

            cases.add(this.finish(new SwitchCaseNode(test, body), caseStart));
        }

        this.next();
        this.context.breakableDepth--;

        return this.finish(new SwitchNode(discriminant, cases), start);
    }

    private @NotNull SyntaxNode parseWith(@NotNull ScriptToken start) throws ScriptSyntaxException {
        if (this.context.strict) {
            throw this.createError(start.getStart(), "Strict mode code may not include a with statement");
        }

        this.next();
        this.expectPunctuator("(");

        SyntaxNode object = this.parseExpression(false, null);

        this.expectPunctuator(")");

        SyntaxNode body = this.parseStatement(StatementContext.OTHER);

        return this.finish(new WithNode(object, body), start);
    }


    /**
     * Parses an expression, a comma expression included.
     *
     * @param noIn   {@code true} in the head of a {@code for} loop, where {@code in} is no operator
     * @param errors the errors that only a pattern may have, or {@code null} if the expression cannot be a pattern
     */
    private @NotNull SyntaxNode parseExpression(boolean noIn, @Nullable CoverErrors errors) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        SyntaxNode expression = this.parseMaybeAssign(noIn, errors);

        if (!this.token.isPunctuator(",")) {
            return expression;
        }

        List<SyntaxNode> expressions = new ArrayList<>();

        expressions.add(expression);

        while (this.eatPunctuator(",")) {
            expressions.add(this.parseMaybeAssign(noIn, errors));
        }

        return this.finish(new SequenceNode(expressions), start);
    }

    private @NotNull SyntaxNode parseMaybeAssign(boolean noIn, @Nullable CoverErrors errors) throws ScriptSyntaxException {
        if (this.token.isName("yield") && this.context.generator) {
            return this.parseYield(noIn);
        }

        CoverErrors coverErrors = errors != null ? errors : new CoverErrors();
        ScriptToken start = this.token;

        if (start.isPunctuator("(") || start.getKind() == ScriptTokenKind.NAME) {
            this.potentialArrowAt = start.getStart();
        }

        SyntaxNode left = this.parseMaybeConditional(noIn, coverErrors);

        if (this.token.getKind() == ScriptTokenKind.PUNCTUATOR && ASSIGNMENT_OPERATORS.contains(this.token.getText())) {
            String operator = this.token.getText();

            if (operator.equals("=")) {
                left = this.toAssignable(left, false);

                if (coverErrors.shorthandAssign >= left.getStart()) {
                    coverErrors.shorthandAssign = NO_POSITION;
                }

                if (coverErrors.doubleProto >= left.getStart()) {
                    coverErrors.doubleProto = NO_POSITION;
                }
            } else {
                this.checkSimpleTarget(left, "Invalid left-hand side in assignment");
            }

            this.next();

            SyntaxNode value = this.parseMaybeAssign(noIn, null);

            return this.finish(new AssignmentNode(operator, left, value), start);
        }

        if (errors == null) {
            this.checkExpressionErrors(coverErrors);
        }

        return left;
    }

    private @NotNull SyntaxNode parseYield(boolean noIn) throws ScriptSyntaxException {
        ScriptToken start = this.token;

        if (this.yieldPosition == NO_POSITION) {
            this.yieldPosition = start.getStart();
        }

        this.next();

        if (this.canInsertSemicolon() || !this.token.isPunctuator("*") && !this.startsExpression()) {
            return this.finish(new YieldNode(null, false), start);
        }

        boolean delegate = this.eatPunctuator("*");
        SyntaxNode argument = this.parseMaybeAssign(noIn, null);

        return this.finish(new YieldNode(argument, delegate), start);
    }

    /**
     * @return {@code true} if the current token can start an expression, {@code false} otherwise
     */
    private boolean startsExpression() {
        return switch (this.token.getKind()) {
            case NAME -> this.token.isEscaped() || !STATEMENT_KEYWORDS.contains(this.token.getText());
            case PUNCTUATOR -> EXPRESSION_PUNCTUATORS.contains(this.token.getText());
            case END -> false;
            default -> true;
        };
    }

    private @NotNull SyntaxNode parseMaybeConditional(boolean noIn, @NotNull CoverErrors errors) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        SyntaxNode expression = this.parseExpressionOperators(noIn, errors);

        if (errors.hasErrors() || isArrow(expression) || !this.eatPunctuator("?")) {
            return expression;
        }

        SyntaxNode consequent = this.parseMaybeAssign(false, null);

        this.expectPunctuator(":");

        SyntaxNode alternate = this.parseMaybeAssign(noIn, null);

        return this.finish(new ConditionalNode(expression, consequent, alternate), start);
    }

    private @NotNull SyntaxNode parseExpressionOperators(boolean noIn, @NotNull CoverErrors errors) throws ScriptSyntaxException {
        SyntaxNode expression = this.token.getKind() == ScriptTokenKind.PRIVATE_NAME
                                ? this.parsePrivateIn(noIn)
                                : this.parseMaybeUnary(errors, false, false, noIn);

        if (errors.hasErrors() || isArrow(expression)) {
            return expression;
        }

        return this.parseExpressionOperator(expression, NO_PRECEDENCE, noIn);
    }

    /**
     * Parses the binary operations after a left operand whose operators bind tighter than a precedence.
     */
    private @NotNull SyntaxNode parseExpressionOperator(@NotNull SyntaxNode left, int minimumPrecedence, boolean noIn) throws ScriptSyntaxException {
        SyntaxNode result = left;

        while (true) {
            int precedence = this.findBinaryPrecedence(noIn);

            if (precedence <= minimumPrecedence) {
                return result;
            }

            String operator = this.token.getText();
            boolean logical = operator.equals("||") || operator.equals("&&");
            boolean coalesce = operator.equals("??");

            if (coalesce) {
                precedence = AND_PRECEDENCE;
            }

            this.next();

            SyntaxNode operand = this.token.getKind() == ScriptTokenKind.PRIVATE_NAME && precedence < RELATIONAL_PRECEDENCE
                                 ? this.parsePrivateIn(noIn)
                                 : this.parseMaybeUnary(null, false, false, noIn);
            SyntaxNode right = this.parseExpressionOperator(operand, precedence, noIn);

            result = this.finish(new BinaryNode(operator, result, right), result);

            if (logical && this.token.isPunctuator("??") || coalesce && (this.token.isPunctuator("||") || this.token.isPunctuator("&&"))) {
                throw this.createError(this.token.getStart(), "Logical expressions and coalesce expressions cannot be mixed; wrap either in parentheses");
            }
        }
    }

    private int findBinaryPrecedence(boolean noIn) {
        if (this.token.getKind() == ScriptTokenKind.PUNCTUATOR) {
            return BINARY_PRECEDENCES.getOrDefault(this.token.getText(), NO_PRECEDENCE);
        }

        if (this.token.isName("instanceof") || this.token.isName("in") && !noIn) {
            return RELATIONAL_PRECEDENCE;
        }

        return NO_PRECEDENCE;
    }

    /**
     * Parses the private name of {@code #name in object}.
     */
    private @NotNull SyntaxNode parsePrivateIn(boolean noIn) throws ScriptSyntaxException {
        PrivateNameNode name = this.createPrivateName(this.token);

        this.next();

        if (!this.token.isName("in") || noIn) {
            throw this.createError(name.getStart(), "Unexpected private name '#{0}'", name.getName());
        }

        this.usePrivateName(name);

        return name;
    }

    /**
     * Parses a unary expression and the exponentiation after it.
     *
     * @param sawUnary {@code true} if the expression is the operand of a unary operator, which {@code **} must not follow
     * @param update   {@code true} if the expression is the operand of a prefix {@code ++} or {@code --}, which leaves {@code **} to the caller
     */
    private @NotNull SyntaxNode parseMaybeUnary(@Nullable CoverErrors errors, boolean sawUnary, boolean update, boolean noIn) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        boolean unary = sawUnary;
        SyntaxNode expression;

        if (start.isName("await") && (this.context.async || this.context.staticBlock)) {
            if (this.context.staticBlock) {
                throw this.createError(start.getStart(), "await is not allowed in class static initialization blocks");
            }

            expression = this.parseAwait(noIn);
            unary      = true;
        } else if (this.isPrefixOperator()) {
            String operator = start.getText();
            boolean prefixUpdate = operator.equals("++") || operator.equals("--");

            this.next();

            SyntaxNode operand = this.parseMaybeUnary(null, true, prefixUpdate, noIn);

            if (prefixUpdate) {
                this.checkSimpleTarget(operand, "Invalid left-hand side expression in prefix operation");
                expression = this.finish(new UpdateNode(operator, true, operand), start);
            } else {
                if (operator.equals("delete")) {
                    this.checkDelete(operand);
                }

                expression = this.finish(new UnaryNode(operator, operand), start);
                unary      = true;
            }
        } else {
            expression = this.parseExpressionSubscripts(errors, noIn);

            if (errors != null && errors.hasErrors() || isArrow(expression)) {
                return expression;
            }

            while ((this.token.isPunctuator("++") || this.token.isPunctuator("--")) && !this.token.hasLineBreakBefore()) {
                String operator = this.token.getText();

                this.checkSimpleTarget(expression, "Invalid left-hand side expression in postfix operation");
                this.next();
                expression = this.finish(new UpdateNode(operator, false, expression), start);
            }
        }

        if (update || !this.token.isPunctuator("**")) {
            return expression;
        }

        if (unary) {
            throw this.createError(this.token.getStart(), "Unary operator used immediately before exponentiation expression; parentheses must be " +
                                                          "used to disambiguate operator precedence");
        }

        this.next();

        SyntaxNode right = this.parseMaybeUnary(null, false, false, noIn);

        return this.finish(new BinaryNode("**", expression, right), start);
    }

    private boolean isPrefixOperator() {
        return this.token.getKind() == ScriptTokenKind.PUNCTUATOR && PREFIX_PUNCTUATORS.contains(this.token.getText()) ||
               this.token.getKind() == ScriptTokenKind.NAME && !this.token.isEscaped() && PREFIX_KEYWORDS.contains(this.token.getText());
    }

    private void checkDelete(@NotNull SyntaxNode operand) throws ScriptSyntaxException {
        SyntaxNode target = operand;

        while (target instanceof ParenthesizedNode parenthesized) {
            target = parenthesized.getExpression();
        }

        if (this.context.strict && target instanceof IdentifierNode) {
            throw this.createError(operand.getStart(), "Delete of an unqualified identifier in strict mode");
        }

        if (target instanceof MemberNode member && member.getProperty() instanceof PrivateNameNode && !isOptionalChain(member)) {
            throw this.createError(operand.getStart(), "Private fields can not be deleted");
        }
    }

    private @NotNull SyntaxNode parseAwait(boolean noIn) throws ScriptSyntaxException {
        ScriptToken start = this.token;

        if (this.awaitPosition == NO_POSITION) {
            this.awaitPosition = start.getStart();
        }

        this.next();

        SyntaxNode argument = this.parseMaybeUnary(null, true, false, noIn);

        return this.finish(new AwaitNode(argument), start);
    }

    private @NotNull SyntaxNode parseExpressionSubscripts(@Nullable CoverErrors errors, boolean noIn) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        SyntaxNode expression = this.parseExpressionAtom(errors, noIn);

        if (isArrow(expression)) {
            return expression;
        }

        SyntaxNode result = this.parseSubscripts(expression, start, false, noIn);

        // An object literal with a pattern's error is no pattern once a member or a call follows it.
        if (result != expression && errors != null &&
            (errors.shorthandAssign >= expression.getStart() || errors.doubleProto >= expression.getStart())) {
            this.checkExpressionErrors(errors);
        }

        return result;
    }

    /**
     * Parses the member accesses, calls, optional chains and tagged templates after an expression.
     *
     * @param noCalls {@code true} for the callee of {@code new}, which takes no call and ends before an optional chain
     */
    private @NotNull SyntaxNode parseSubscripts(@NotNull SyntaxNode base, @NotNull ScriptToken start, boolean noCalls, boolean noIn) throws ScriptSyntaxException {
        boolean maybeAsyncArrow = !noCalls && base instanceof IdentifierNode identifier && identifier.getName().equals("async") &&
                                  !identifier.isEscaped() && base.getStart() == this.potentialArrowAt && this.token.isPunctuator("(") &&
                                  !this.token.hasLineBreakBefore();
        boolean chained = false;
        SyntaxNode expression = base;

        while (true) {
            if (this.token.isPunctuator("?.")) {
                // QuickJS reads new a?.b as (new a)?.b.
                if (noCalls) {
                    return expression;
                }

                this.next();
                chained = true;

                if (this.token.isPunctuator("(")) {
                    List<SyntaxNode> arguments = this.parseArguments(null);

                    expression = this.finish(new CallNode(expression, arguments, true, false), start);
                } else if (this.eatPunctuator("[")) {
                    SyntaxNode property = this.parseExpression(false, null);

                    this.expectPunctuator("]");
                    expression = this.finish(new MemberNode(expression, property, true, true), start);
                } else if (this.token.getKind() == ScriptTokenKind.TEMPLATE) {
                    throw this.createError(this.token.getStart(), "Invalid tagged template on optional chain");
                } else {
                    SyntaxNode property = this.parseMemberName();

                    expression = this.finish(new MemberNode(expression, property, false, true), start);
                }
            } else if (this.eatPunctuator(".")) {
                SyntaxNode property = this.parseMemberName();

                expression = this.finish(new MemberNode(expression, property, false, false), start);
            } else if (this.eatPunctuator("[")) {
                SyntaxNode property = this.parseExpression(false, null);

                this.expectPunctuator("]");
                expression = this.finish(new MemberNode(expression, property, true, false), start);
            } else if (!noCalls && this.token.isPunctuator("(")) {
                if (maybeAsyncArrow && expression == base) {
                    SyntaxNode arrow = this.parseAsyncArrowOrCall(start, base, noIn);

                    if (isArrow(arrow)) {
                        return arrow;
                    }

                    expression = arrow;
                } else {
                    List<SyntaxNode> arguments = this.parseArguments(null);

                    expression = this.finish(new CallNode(expression, arguments, false, false), start);
                }
            } else if (this.token.isTemplateStart()) {
                if (chained) {
                    throw this.createError(this.token.getStart(), "Invalid tagged template on optional chain");
                }

                expression = this.parseTemplate(expression);
            } else {
                return expression;
            }
        }
    }

    /**
     * Parses {@code async(...)}: an async arrow function if {@code =>} follows the arguments, a call of {@code async} otherwise.
     */
    private @NotNull SyntaxNode parseAsyncArrowOrCall(@NotNull ScriptToken start, @NotNull SyntaxNode callee, boolean noIn) throws ScriptSyntaxException {
        int outerYieldPosition = this.yieldPosition;
        int outerAwaitPosition = this.awaitPosition;
        int outerAwaitIdentifierPosition = this.awaitIdentifierPosition;
        CoverErrors errors = new CoverErrors();

        this.yieldPosition           = NO_POSITION;
        this.awaitPosition           = NO_POSITION;
        this.awaitIdentifierPosition = NO_POSITION;

        List<SyntaxNode> arguments = this.parseArguments(errors);
        boolean trailingComma = this.argumentsTrailingComma;

        if (this.token.isPunctuator("=>") && !this.token.hasLineBreakBefore()) {
            if (trailingComma && !arguments.isEmpty() && arguments.getLast() instanceof SpreadNode) {
                throw this.createError(arguments.getLast().getStart(), "Rest parameter must be last formal parameter");
            }

            if (this.awaitIdentifierPosition != NO_POSITION) {
                throw this.createError(this.awaitIdentifierPosition, "Cannot use 'await' as identifier inside an async function");
            }

            if (this.yieldPosition != NO_POSITION) {
                throw this.createError(this.yieldPosition, "Yield expression not allowed in formal parameter");
            }

            this.yieldPosition           = outerYieldPosition;
            this.awaitPosition           = outerAwaitPosition;
            this.awaitIdentifierPosition = outerAwaitIdentifierPosition;

            return this.parseArrow(start, arguments, true, noIn);
        }

        this.checkExpressionErrors(errors);

        this.yieldPosition           = outerYieldPosition != NO_POSITION ? outerYieldPosition : this.yieldPosition;
        this.awaitPosition           = outerAwaitPosition != NO_POSITION ? outerAwaitPosition : this.awaitPosition;
        this.awaitIdentifierPosition = outerAwaitIdentifierPosition != NO_POSITION ? outerAwaitIdentifierPosition : this.awaitIdentifierPosition;

        return this.finish(new CallNode(callee, arguments, false, false), start);
    }

    /**
     * Parses the name after {@code .} or {@code ?.}: any identifier name, or a private name.
     */
    private @NotNull SyntaxNode parseMemberName() throws ScriptSyntaxException {
        ScriptToken nameToken = this.token;

        if (nameToken.getKind() == ScriptTokenKind.NAME) {
            this.next();

            return this.createIdentifier(nameToken, IdentifierNode.Role.PROPERTY);
        }

        if (nameToken.getKind() == ScriptTokenKind.PRIVATE_NAME) {
            PrivateNameNode name = this.createPrivateName(nameToken);

            this.next();
            this.usePrivateName(name);

            return name;
        }

        throw this.createUnexpected();
    }

    private @NotNull List<SyntaxNode> parseArguments(@Nullable CoverErrors errors) throws ScriptSyntaxException {
        List<SyntaxNode> arguments = new ArrayList<>();
        boolean trailingComma = false;

        this.expectPunctuator("(");

        while (!this.token.isPunctuator(")")) {
            if (this.token.isPunctuator("...")) {
                ScriptToken spreadStart = this.token;

                this.next();
                arguments.add(this.finish(new SpreadNode(this.parseMaybeAssign(false, errors)), spreadStart));
            } else {
                arguments.add(this.parseMaybeAssign(false, errors));
            }

            if (this.token.isPunctuator(")")) {
                break;
            }

            this.expectPunctuator(",");
            trailingComma = this.token.isPunctuator(")");
        }

        this.next();
        this.argumentsTrailingComma = trailingComma;

        return arguments;
    }

    private @NotNull SyntaxNode parseExpressionAtom(@Nullable CoverErrors errors, boolean noIn) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        boolean canBeArrow = this.potentialArrowAt == start.getStart();

        switch (start.getKind()) {
            case NAME -> {
                return this.parseNameAtom(start, canBeArrow, noIn);
            }
            case NUMBER, BIGINT, STRING -> {
                this.checkLegacyOctal(start);
                this.next();

                return this.createLiteral(start);
            }
            case TEMPLATE -> {
                if (start.isTemplateStart()) {
                    return this.parseTemplate(null);
                }
            }
            case PUNCTUATOR -> {
                switch (start.getText()) {
                    case "(" -> {
                        return this.parseParenthesized(start, canBeArrow, noIn);
                    }
                    case "[" -> {
                        return this.parseArrayLiteral(errors);
                    }
                    case "{" -> {
                        return this.parseObjectLiteral(errors);
                    }
                    case "/", "/=" -> {
                        ScriptToken regExp = this.tokenizer.rescanRegExp(start);

                        this.peekedToken = null;
                        this.token       = regExp;
                        this.next();

                        return this.createLiteral(regExp);
                    }
                    default -> {
                    }
                }
            }
            default -> {
            }
        }

        throw this.createUnexpected();
    }

    private @NotNull SyntaxNode parseNameAtom(@NotNull ScriptToken start, boolean canBeArrow, boolean noIn) throws ScriptSyntaxException {
        if (!start.isEscaped()) {
            switch (start.getText()) {
                case "this" -> {
                    this.next();

                    return this.finish(new KeywordNode(KeywordNode.Kind.THIS), start);
                }
                case "null", "true", "false" -> {
                    this.next();

                    return this.createLiteral(start);
                }
                case "super" -> {
                    return this.parseSuper(start);
                }
                case "function" -> {
                    return this.parseFunction(start, false, false);
                }
                case "class" -> {
                    return this.parseClass(start, false);
                }
                case "new" -> {
                    return this.parseNew(start);
                }
                case "import" -> {
                    return this.parseImport(start);
                }
                case "async" -> {
                    if (this.isAsyncFunction()) {
                        this.next();

                        return this.parseFunction(start, false, true);
                    }
                }
                default -> {
                }
            }
        }

        if (canBeArrow && start.isName("async")) {
            this.next();

            ScriptToken parameterToken = this.token;
            boolean parameterName = parameterToken.getKind() == ScriptTokenKind.NAME &&
                                    (parameterToken.isEscaped() || !KEYWORDS.contains(parameterToken.getText()));

            if (parameterName && !parameterToken.hasLineBreakBefore() && !(this.forAwaitHead && parameterToken.isName("of"))) {
                FunctionContext outer = this.context;

                this.context = FunctionContext.createArrow(true, outer);

                IdentifierNode parameter = this.parseBindingIdentifier(false);

                this.context = outer;

                if (!this.token.isPunctuator("=>") || this.token.hasLineBreakBefore()) {
                    throw this.createError(parameter.getStart(), "Unexpected identifier '{0}'", parameter.getName());
                }

                return this.parseArrow(start, List.of(parameter), true, noIn);
            }

            IdentifierNode identifier = this.createIdentifier(start, IdentifierNode.Role.REFERENCE);

            if (this.token.isPunctuator("=>") && !this.token.hasLineBreakBefore()) {
                return this.parseArrow(start, List.of(identifier), false, noIn);
            }

            return identifier;
        }

        IdentifierNode identifier = this.parseIdentifierReference();

        if (canBeArrow && this.token.isPunctuator("=>") && !this.token.hasLineBreakBefore()) {
            return this.parseArrow(start, List.of(identifier), false, noIn);
        }

        return identifier;
    }

    private @NotNull IdentifierNode parseIdentifierReference() throws ScriptSyntaxException {
        ScriptToken nameToken = this.token;

        this.checkIdentifierName(this.readValue(nameToken), nameToken.isEscaped(), nameToken.getStart(), IdentifierNode.Role.REFERENCE);
        this.next();

        return this.createIdentifier(nameToken, IdentifierNode.Role.REFERENCE);
    }

    private @NotNull SyntaxNode parseSuper(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();

        boolean allowed = this.token.isPunctuator("(")
                          ? this.context.superCallAllowed
                          : (this.token.isPunctuator(".") || this.token.isPunctuator("[")) && this.context.superPropertyAllowed;

        if (!allowed) {
            throw this.createError(start.getStart(), "'super' keyword unexpected here");
        }

        return this.finish(new KeywordNode(KeywordNode.Kind.SUPER), start);
    }

    private @NotNull SyntaxNode parseNew(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();

        if (this.eatPunctuator(".")) {
            if (!this.token.isName("target")) {
                throw this.createUnexpected();
            }

            if (!this.context.newTargetAllowed) {
                throw this.createError(start.getStart(), "new.target expression is not allowed here");
            }

            this.next();

            return this.finish(new KeywordNode(KeywordNode.Kind.NEW_TARGET), start);
        }

        if (this.token.isName("import")) {
            throw this.createError(this.token.getStart(), "Cannot use new with import");
        }

        ScriptToken calleeStart = this.token;
        SyntaxNode callee = this.parseSubscripts(this.parseExpressionAtom(null, false), calleeStart, true, false);
        List<SyntaxNode> arguments = this.token.isPunctuator("(") ? this.parseArguments(null) : new ArrayList<>();

        return this.finish(new CallNode(callee, arguments, false, true), start);
    }

    /**
     * Parses a dynamic import {@code import(specifier)} with an optional second argument; scripts have no {@code import.meta}.
     */
    private @NotNull SyntaxNode parseImport(@NotNull ScriptToken start) throws ScriptSyntaxException {
        this.next();

        if (this.token.isPunctuator(".")) {
            throw this.createError(start.getStart(), "Cannot use 'import.meta' outside a module");
        }

        KeywordNode callee = this.finish(new KeywordNode(KeywordNode.Kind.IMPORT), start);
        List<SyntaxNode> arguments = new ArrayList<>();

        this.expectPunctuator("(");
        arguments.add(this.parseMaybeAssign(false, null));

        if (this.eatPunctuator(",") && !this.token.isPunctuator(")")) {
            arguments.add(this.parseMaybeAssign(false, null));
            this.eatPunctuator(",");
        }

        this.expectPunctuator(")");

        return this.finish(new CallNode(callee, arguments, false, false), start);
    }

    /**
     * Parses a parenthesized expression, or the parameters of an arrow function if {@code =>} follows.
     */
    private @NotNull SyntaxNode parseParenthesized(@NotNull ScriptToken start, boolean canBeArrow, boolean noIn) throws ScriptSyntaxException {
        int outerYieldPosition = this.yieldPosition;
        int outerAwaitPosition = this.awaitPosition;
        CoverErrors errors = new CoverErrors();
        List<SyntaxNode> items = new ArrayList<>();
        ScriptToken trailingComma = null;
        ScriptToken spreadStart = null;

        this.yieldPosition = NO_POSITION;
        this.awaitPosition = NO_POSITION;
        this.next();

        ScriptToken innerStart = this.token;

        while (!this.token.isPunctuator(")")) {
            if (!items.isEmpty()) {
                ScriptToken comma = this.token;

                this.expectPunctuator(",");

                if (this.token.isPunctuator(")")) {
                    trailingComma = comma;
                    break;
                }
            }

            if (this.token.isPunctuator("...")) {
                spreadStart = this.token;
                this.next();
                items.add(this.finish(new RestNode(this.parseBindingTarget(false)), spreadStart));

                if (this.token.isPunctuator(",")) {
                    throw this.createError(this.token.getStart(), "Rest parameter must be last formal parameter");
                }

                break;
            }

            items.add(this.parseMaybeAssign(false, errors));
        }

        ScriptToken innerEnd = this.lastToken;

        this.expectPunctuator(")");

        if (canBeArrow && this.token.isPunctuator("=>") && !this.token.hasLineBreakBefore()) {
            if (this.yieldPosition != NO_POSITION) {
                throw this.createError(this.yieldPosition, "Yield expression not allowed in formal parameter");
            }

            if (this.awaitPosition != NO_POSITION) {
                throw this.createError(this.awaitPosition, "Illegal await-expression in formal parameters of async function");
            }

            this.yieldPosition = outerYieldPosition;
            this.awaitPosition = outerAwaitPosition;

            return this.parseArrow(start, items, false, noIn);
        }

        if (items.isEmpty()) {
            throw this.createError(this.lastToken.getStart(), "Unexpected token ')'");
        }

        if (trailingComma != null) {
            throw this.createError(trailingComma.getStart(), "Unexpected token ','");
        }

        if (spreadStart != null) {
            throw this.createError(spreadStart.getStart(), "Unexpected token '...'");
        }

        this.checkExpressionErrors(errors);

        this.yieldPosition = outerYieldPosition != NO_POSITION ? outerYieldPosition : this.yieldPosition;
        this.awaitPosition = outerAwaitPosition != NO_POSITION ? outerAwaitPosition : this.awaitPosition;

        SyntaxNode expression = items.getFirst();

        if (items.size() > 1) {
            expression = new SequenceNode(items);
            expression.locate(innerStart.getStart(), innerEnd.getEnd(), innerStart.getLine(), innerStart.getColumn());
        }

        return this.finish(new ParenthesizedNode(expression), start);
    }

    /**
     * Parses an arrow function from its {@code =>}, with the parameters parsed as expressions before it.
     */
    private @NotNull FunctionNode parseArrow(@NotNull ScriptToken start, @NotNull List<SyntaxNode> items, boolean async, boolean noIn) throws ScriptSyntaxException {
        FunctionContext outer = this.context;
        List<SyntaxNode> parameters = new ArrayList<>();

        this.context = FunctionContext.createArrow(async, outer);

        for (int index = 0; index < items.size(); index++) {
            SyntaxNode item = items.get(index);

            if (item instanceof SpreadNode spread) {
                if (index != items.size() - 1) {
                    throw this.createError(spread.getStart(), "Rest parameter must be last formal parameter");
                }

                RestNode rest = new RestNode(this.toRestTarget(spread.getArgument(), true));

                rest.locate(spread);
                parameters.add(rest);
            } else {
                parameters.add(this.toAssignable(item, true));
            }
        }

        if (async) {
            List<IdentifierNode> names = new ArrayList<>();

            for (SyntaxNode parameter : parameters) {
                ScriptSyntaxUtils.collectTargetNames(parameter, names);
            }

            for (IdentifierNode name : names) {
                if (name.getName().equals("await")) {
                    throw this.createError(name.getStart(), "Cannot use 'await' as identifier inside an async function");
                }
            }
        }

        int outerYieldPosition = this.yieldPosition;
        int outerAwaitPosition = this.awaitPosition;
        int outerAwaitIdentifierPosition = this.awaitIdentifierPosition;

        this.expectPunctuator("=>");

        SyntaxNode body = this.token.isPunctuator("{") ? this.parseFunctionBody() : this.parseMaybeAssign(noIn, null);

        this.yieldPosition           = outerYieldPosition;
        this.awaitPosition           = outerAwaitPosition;
        this.awaitIdentifierPosition = outerAwaitIdentifierPosition;

        FunctionNode arrow = new FunctionNode(FunctionNode.Kind.ARROW, null, parameters, body, async, false, this.context.strict);
        FunctionNode function = this.finish(arrow, start);

        this.checkParameters(function, true);
        this.context = outer;

        return function;
    }

    /**
     * Turns the argument of a rest element into its target, which has no default value.
     */
    private @NotNull SyntaxNode toRestTarget(@NotNull SyntaxNode node, boolean binding) throws ScriptSyntaxException {
        if (node instanceof AssignmentNode) {
            throw this.createError(node.getStart(), "Rest elements cannot have a default value");
        }

        return this.toAssignable(node, binding);
    }

    private @NotNull SyntaxNode parseArrayLiteral(@Nullable CoverErrors errors) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        List<SyntaxNode> elements = new ArrayList<>();
        boolean trailingComma = false;

        this.next();

        while (!this.token.isPunctuator("]")) {
            if (this.eatPunctuator(",")) {
                elements.add(null);
                continue;
            }

            if (this.token.isPunctuator("...")) {
                ScriptToken spreadStart = this.token;

                this.next();
                elements.add(this.finish(new SpreadNode(this.parseMaybeAssign(false, errors)), spreadStart));
            } else {
                elements.add(this.parseMaybeAssign(false, errors));
            }

            if (this.token.isPunctuator("]")) {
                break;
            }

            this.expectPunctuator(",");
            trailingComma = this.token.isPunctuator("]");
        }

        this.next();

        return this.finish(new ArrayNode(elements, trailingComma, false), start);
    }

    private @NotNull SyntaxNode parseObjectLiteral(@Nullable CoverErrors errors) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        List<SyntaxNode> properties = new ArrayList<>();
        boolean trailingComma = false;
        boolean protoSeen = false;

        this.next();

        while (!this.token.isPunctuator("}")) {
            SyntaxNode property = this.parseObjectMember(errors);

            if (property instanceof PropertyNode propertyNode && this.isProtoProperty(propertyNode)) {
                if (protoSeen && errors == null) {
                    throw this.createError(propertyNode.getKey().getStart(), "Duplicate __proto__ fields are not allowed in object literals");
                }

                if (protoSeen && errors.doubleProto == NO_POSITION) {
                    errors.doubleProto = propertyNode.getKey().getStart();
                }

                protoSeen = true;
            }

            properties.add(property);

            if (this.token.isPunctuator("}")) {
                break;
            }

            this.expectPunctuator(",");
            trailingComma = this.token.isPunctuator("}");
        }

        this.next();

        return this.finish(new ObjectNode(properties, trailingComma, false), start);
    }

    private boolean isProtoProperty(@NotNull PropertyNode property) {
        if (property.getKind() != PropertyNode.Kind.VALUE || property.isComputed() || property.isShorthand()) {
            return false;
        }

        return switch (property.getKey()) {
            case IdentifierNode identifier -> identifier.getName().equals(PROTO_NAME);
            case LiteralNode literal -> literal.getKind() == LiteralNode.Kind.STRING && literal.getValue().equals(PROTO_NAME);
            default -> false;
        };
    }

    private @NotNull SyntaxNode parseObjectMember(@Nullable CoverErrors errors) throws ScriptSyntaxException {
        ScriptToken start = this.token;

        if (this.eatPunctuator("...")) {
            return this.finish(new SpreadNode(this.parseMaybeAssign(false, errors)), start);
        }

        boolean async = false;
        boolean generator = false;
        PropertyNode.Kind accessor = null;
        PropertyKey key = null;

        if (this.token.isName("async")) {
            ScriptToken asyncToken = this.token;

            this.next();

            if ((this.isPropertyNameStart() || this.token.isPunctuator("*")) && !this.token.hasLineBreakBefore()) {
                async = true;
            } else {
                key = new PropertyKey(this.createIdentifier(asyncToken, IdentifierNode.Role.PROPERTY), false);
            }
        }

        if (key == null && this.eatPunctuator("*")) {
            generator = true;
        }

        if (key == null && !async && !generator && (this.token.isName("get") || this.token.isName("set"))) {
            ScriptToken accessorToken = this.token;

            this.next();

            if (this.isPropertyNameStart()) {
                accessor = accessorToken.isName("get") ? PropertyNode.Kind.GETTER : PropertyNode.Kind.SETTER;
            } else {
                key = new PropertyKey(this.createIdentifier(accessorToken, IdentifierNode.Role.PROPERTY), false);
            }
        }

        if (key == null) {
            key = this.parsePropertyName(false);
        }

        if (async || generator || accessor != null || this.token.isPunctuator("(")) {
            PropertyNode.Kind kind = accessor != null ? accessor : PropertyNode.Kind.METHOD;
            int parameterCount = switch (kind) {
                case GETTER -> GETTER_PARAMETER_COUNT;
                case SETTER -> SETTER_PARAMETER_COUNT;
                default -> ANY_PARAMETER_COUNT;
            };
            FunctionNode value = this.parseMethod(async, generator, false, parameterCount);

            return this.finish(new PropertyNode(kind, key.node, key.computed, false, value), start);
        }

        if (this.eatPunctuator(":")) {
            SyntaxNode value = this.parseMaybeAssign(false, errors);

            return this.finish(new PropertyNode(PropertyNode.Kind.VALUE, key.node, key.computed, false, value), start);
        }

        if (key.computed || !(key.node instanceof IdentifierNode identifier)) {
            throw this.createUnexpected();
        }

        this.checkIdentifierName(identifier.getName(), identifier.isEscaped(), identifier.getStart(), IdentifierNode.Role.REFERENCE);
        identifier.setRole(IdentifierNode.Role.REFERENCE);

        SyntaxNode value = identifier;

        if (this.token.isPunctuator("=")) {
            if (errors == null) {
                throw this.createUnexpected();
            }

            if (errors.shorthandAssign == NO_POSITION) {
                errors.shorthandAssign = this.token.getStart();
            }

            this.next();
            value = this.finish(new DefaultValueNode(identifier, this.parseMaybeAssign(false, errors)), identifier);
        }

        return this.finish(new PropertyNode(PropertyNode.Kind.VALUE, identifier, false, true, value), start);
    }

    /**
     * @return {@code true} if the current token can start a property name, {@code false} otherwise
     */
    private boolean isPropertyNameStart() {
        return switch (this.token.getKind()) {
            case NAME, STRING, NUMBER, BIGINT -> true;
            case PUNCTUATOR -> this.token.isPunctuator("[");
            default -> false;
        };
    }

    /**
     * Parses a template literal from its first part, as the tagged template of a tag or untagged.
     */
    private @NotNull TemplateNode parseTemplate(@Nullable SyntaxNode tag) throws ScriptSyntaxException {
        ScriptToken start = this.token;
        List<TemplatePartNode> parts = new ArrayList<>();
        List<SyntaxNode> expressions = new ArrayList<>();
        ScriptToken part = start;

        while (true) {
            parts.add(this.createTemplatePart(part, tag != null));
            this.next();

            if (part.isTemplateEnd()) {
                break;
            }

            expressions.add(this.parseExpression(false, null));

            if (!this.token.isPunctuator("}")) {
                throw this.createUnexpected();
            }

            part             = this.tokenizer.rescanTemplate(this.token);
            this.peekedToken = null;
            this.token       = part;
        }

        TemplateNode template = new TemplateNode(tag, parts, expressions);

        return tag != null ? this.finish(template, tag) : this.finish(template, start);
    }

    private @NotNull TemplatePartNode createTemplatePart(@NotNull ScriptToken partToken, boolean tagged) throws ScriptSyntaxException {
        String text = partToken.getText();
        int end = partToken.isTemplateEnd() ? text.length() - 1 : text.length() - 2;
        String raw = text.substring(1, end).replace("\r\n", "\n").replace('\r', '\n');
        String cooked = partToken.getValue();

        if (cooked == null && !tagged) {
            throw this.createError(partToken.getStart(), "Invalid escape sequence in template");
        }

        TemplatePartNode part = new TemplatePartNode(raw, cooked);

        part.locate(partToken.getStart(), partToken.getEnd(), partToken.getLine(), partToken.getColumn());

        return part;
    }


    /**
     * Turns an expression into the target of an assignment or a binding: object and array literals become patterns, an assignment inside a
     * pattern a default value, a spread a rest element, and names declared names in a binding.
     *
     * @param binding {@code true} for a binding of a parameter, {@code false} for an assignment
     * @return the target
     */
    private @NotNull SyntaxNode toAssignable(@NotNull SyntaxNode node, boolean binding) throws ScriptSyntaxException {
        String message = binding ? "Invalid destructuring assignment target" : "Invalid left-hand side in assignment";

        switch (node) {
            case IdentifierNode identifier -> {
                if (this.context.strict && (identifier.getName().equals(EVAL_NAME) || identifier.getName().equals(ARGUMENTS_NAME))) {
                    throw this.createError(identifier.getStart(), "Unexpected eval or arguments in strict mode");
                }

                if (binding && STRICT_RESERVED_WORDS.contains(identifier.getName()) && this.context.strict) {
                    throw this.createError(identifier.getStart(), "Unexpected strict mode reserved word '{0}'", identifier.getName());
                }

                identifier.setRole(binding ? IdentifierNode.Role.DECLARATION : IdentifierNode.Role.REFERENCE);
            }
            case MemberNode member -> {
                if (binding || isOptionalChain(member)) {
                    throw this.createError(member.getStart(), message);
                }
            }
            case ParenthesizedNode parenthesized -> {
                if (binding) {
                    throw this.createError(parenthesized.getStart(), message);
                }

                this.checkSimpleTarget(parenthesized, message);
            }
            case ObjectNode object -> this.toObjectPattern(object, binding, message);
            case ArrayNode array -> this.toArrayPattern(array, binding, message);
            case AssignmentNode assignment -> {
                if (!assignment.getOperator().equals("=")) {
                    throw this.createError(assignment.getStart(), message);
                }

                DefaultValueNode value = new DefaultValueNode(this.toAssignable(assignment.getTarget(), binding), assignment.getValue());

                value.locate(assignment);

                return value;
            }
            case DefaultValueNode value -> value.setTarget(this.toAssignable(value.getTarget(), binding));
            case RestNode rest -> rest.setArgument(this.toAssignable(rest.getArgument(), binding));
            default -> throw this.createError(node.getStart(), message);
        }

        return node;
    }

    private void toObjectPattern(@NotNull ObjectNode object, boolean binding, @NotNull String message) throws ScriptSyntaxException {
        List<SyntaxNode> properties = object.getProperties();

        object.setPattern(true);

        for (int index = 0; index < properties.size(); index++) {
            switch (properties.get(index)) {
                case PropertyNode property -> {
                    if (property.getKind() != PropertyNode.Kind.VALUE) {
                        throw this.createError(property.getStart(), message);
                    }

                    property.setValue(this.toAssignable(property.getValue(), binding));
                }
                case SpreadNode spread -> {
                    if (index != properties.size() - 1 || object.hasTrailingComma()) {
                        throw this.createError(spread.getStart(), "Rest element must be last element");
                    }

                    SyntaxNode argument = spread.getArgument();

                    if (binding ? !(argument instanceof IdentifierNode) : argument instanceof ObjectNode || argument instanceof ArrayNode) {
                        throw this.createError(argument.getStart(), message);
                    }

                    RestNode rest = new RestNode(this.toRestTarget(argument, binding));

                    rest.locate(spread);
                    object.setProperty(index, rest);
                }
                case RestNode rest -> rest.setArgument(this.toAssignable(rest.getArgument(), binding));
                default -> throw this.createError(object.getStart(), message);
            }
        }
    }

    private void toArrayPattern(@NotNull ArrayNode array, boolean binding, @NotNull String message) throws ScriptSyntaxException {
        List<SyntaxNode> elements = array.getElements();

        array.setPattern(true);

        for (int index = 0; index < elements.size(); index++) {
            SyntaxNode element = elements.get(index);

            if (element instanceof SpreadNode spread) {
                if (index != elements.size() - 1 || array.hasTrailingComma()) {
                    throw this.createError(spread.getStart(), "Rest element must be last element");
                }

                RestNode rest = new RestNode(this.toRestTarget(spread.getArgument(), binding));

                rest.locate(spread);
                array.setElement(index, rest);
            } else if (element != null) {
                array.setElement(index, this.toAssignable(element, binding));
            }
        }
    }

    /**
     * Checks the target of a compound assignment, an increment or a decrement: a name or a member, also in parentheses, outside an optional
     * chain.
     *
     * @return the target
     */
    private @NotNull SyntaxNode checkSimpleTarget(@NotNull SyntaxNode node, @NotNull String message) throws ScriptSyntaxException {
        SyntaxNode target = node;

        while (target instanceof ParenthesizedNode parenthesized) {
            target = parenthesized.getExpression();
        }

        if (target instanceof IdentifierNode identifier) {
            if (this.context.strict && (identifier.getName().equals(EVAL_NAME) || identifier.getName().equals(ARGUMENTS_NAME))) {
                throw this.createError(identifier.getStart(), "Unexpected eval or arguments in strict mode");
            }

            return node;
        }

        if (target instanceof MemberNode member && !isOptionalChain(member)) {
            return node;
        }

        throw this.createError(node.getStart(), message);
    }
}
