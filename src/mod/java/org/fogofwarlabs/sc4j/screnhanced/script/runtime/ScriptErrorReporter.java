package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptApiDefinition;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptStackFrame;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptSourceMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Writes the script errors that a call of a map script did not catch to the log output, each with its location in the scripts.
 * <p>
 * The location is the innermost location of a module on the stack of the error, the original one when the script holds a source map, such as the
 * TypeScript source line ({@link ScriptSourceMap#readCompiled}). The files of the script API are no modules.
 */
final class ScriptErrorReporter {
    private final @NotNull ScriptLogOutput logOutput;
    private final @NotNull ScriptSourceMap sourceMap;
    private final @NotNull ScriptApiDefinition definition;
    private final @NotNull String mainName;

    /**
     * Creates a {@link ScriptErrorReporter} instance.
     *
     * @param logOutput  the output of the errors
     * @param sourceMap  the source map of the scripts
     * @param definition the script API, whose files are left out of the locations
     * @param mainName   the name of the main script, which an error of no known module belongs to
     */
    ScriptErrorReporter(@NotNull ScriptLogOutput logOutput, @NotNull ScriptSourceMap sourceMap,
                        @NotNull ScriptApiDefinition definition, @NotNull String mainName) {
        this.logOutput  = logOutput;
        this.sourceMap  = sourceMap;
        this.definition = definition;
        this.mainName   = mainName;
    }


    /**
     * Writes the error of a script exception that ended a call ({@link #report(String, String, String, String)}).
     *
     * @param callName   the name of the call for the log
     * @param moduleName the module the call belongs to, or {@code null} if it is not known
     * @param exception  the script exception
     */
    void report(@NotNull String callName, @Nullable String moduleName, @NotNull ScriptException exception) {
        this.report(callName, moduleName, exception.getMessage(), exception.findScriptStack());
    }

    /**
     * Writes a script error that ended a call: the module is the given one, else the outermost module on the stack, else the main script.
     *
     * @param callName   the name of the call for the log
     * @param moduleName the module the call belongs to, or {@code null} if it is not known
     * @param text       the error as text
     * @param stack      the script stack of the error, or {@code null} if it has none
     */
    void report(@NotNull String callName, @Nullable String moduleName, @NotNull String text, @Nullable String stack) {
        String location = "";
        String outerFileName = null;

        if (stack != null) {
            for (ScriptStackFrame frame : ScriptStackFrame.parse(stack)) {
                String fileName = frame.getFileName();

                if (this.definition.isHostFile(fileName)) {
                    continue;
                }

                if (outerFileName == null) {
                    String originalLocation = this.sourceMap.findOriginalLocation(fileName, frame.getLine());

                    location = originalLocation == null ? Exceptions.format(" ({0}:{1})", fileName, frame.getLine())
                                                        : Exceptions.format(" ({0})", originalLocation);
                }

                outerFileName = fileName;
            }
        }

        String logModuleName = moduleName != null ? moduleName : outerFileName != null ? outerFileName : this.mainName;

        this.logOutput.writeScriptError(logModuleName, Exceptions.format("{0} failed: {1}{2}", callName, text, location), text, stack);
    }
}
