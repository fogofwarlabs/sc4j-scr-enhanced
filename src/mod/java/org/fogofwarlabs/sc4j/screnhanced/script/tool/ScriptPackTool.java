package org.fogofwarlabs.sc4j.screnhanced.script.tool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.FileBrowserScreen;
import org.fogofwarlabs.sc4j.screnhanced.script.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.PrintStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Writes a map with the package of a script folder to the output file: the bytes of the map followed by the script trailer
 * ({@link ScriptStorageUtils}), which replaces an old one.
 * <p>
 * A script keeps the source map file that tsc wrote for it inside ({@link ScriptPackage#readFolder}), shrunk to its lines
 * ({@link ScriptCompiledMapUtils#shrinkMap}). With {@value #PROTECT_OPTION} the scripts are packed in protected form without their source maps
 * ({@link ScriptProtector}), and {@value #SOURCE_MAP_OPTION} writes the source map of the protected scripts and their sources to a file, which
 * {@link ScriptTraceTool} reads; the map does not hold it.
 * <p>
 * The compatibility mark of the map ({@link ScriptCompatibility}) is the one of {@value #COMPATIBILITY_OPTION}, else that of the manifest; with
 * {@code auto} the scan of the scripts picks it ({@link ScriptCompatibilityScan}). The name of the output file has to fit the mark: it ends
 * with {@value ScriptCompatibility#ENHANCED_MAP_EXTENSION} for an {@code enhanced-only} map, with {@code .scm} or {@code .scx} for a
 * {@code compatible} one. The tool prints the file it wrote, the mark and its reasons.
 */
public final class ScriptPackTool extends ScriptTool {
    /**
     * The id of the tool in the mod's manifest.
     */
    public static final @NotNull String ID = "pack";
    /**
     * The option that packs a protected map.
     */
    public static final @NotNull String PROTECT_OPTION = "--protect";
    /**
     * The option that names the file of a protected map's source map.
     */
    public static final @NotNull String SOURCE_MAP_OPTION = "--source-map";
    /**
     * The option that names the compatibility mark of the map: {@code enhanced-only}, {@code compatible} or {@code auto}, over that of the
     * manifest.
     */
    public static final @NotNull String COMPATIBILITY_OPTION = "--compatibility";

    /**
     * The most reasons of each kind that the tool prints for the compatibility mark.
     */
    private static final int MAXIMUM_PRINTED_REASONS = 5;

    private static @NotNull ScriptCompatibility readCompatibility(@NotNull String name) {
        ScriptCompatibility compatibility = ScriptCompatibility.findByName(name);

        if (compatibility == null) {
            throw Exceptions.newIllegalArgumentException("The mark {0} of {1} is not {2}, {3} or {4}.", name, COMPATIBILITY_OPTION,
                                                         ScriptCompatibility.ENHANCED_ONLY.getName(), ScriptCompatibility.COMPATIBLE.getName(),
                                                         ScriptCompatibility.AUTO.getName());
        }

        return compatibility;
    }

    /**
     * Checks that the name of the output file fits the compatibility mark of the map.
     */
    private static void requireExtension(@NotNull LocalFile outputFile, @NotNull ScriptCompatibility compatibility) {
        String name = outputFile.getName().toLowerCase(Locale.ROOT);
        List<String> extensions = compatibility == ScriptCompatibility.ENHANCED_ONLY
                                  ? List.of(ScriptCompatibility.ENHANCED_MAP_EXTENSION)
                                  : List.of(FileBrowserScreen.ORIGINAL_MAP_EXTENSION, FileBrowserScreen.EXPANSION_MAP_EXTENSION);

        if (extensions.stream().noneMatch(name::endsWith)) {
            throw Exceptions.newIllegalArgumentException("The map is {0}; the name of the {1} file has to end with {2}.",
                                                         compatibility.getName(), OUTPUT_OPTION, String.join(" or ", extensions));
        }
    }

    /**
     * Prints the compatibility mark of the packed map with its source and reasons: the first uses of gameplay members and what the scan
     * cannot judge, or for a map marked {@code compatible} by hand whose scripts change the game, the first reason as a warning.
     */
    private static void printCompatibility(@NotNull PrintStream output, boolean fromOption, @NotNull ScriptCompatibility mark,
                                           @NotNull ScriptCompatibility compatibility, @Nullable ScriptCompatibilityScan scan) {
        if (mark != ScriptCompatibility.AUTO) {
            output.println(Exceptions.format("The map is {0}, as {1} says.", compatibility.getName(),
                                             fromOption ? COMPATIBILITY_OPTION : "the manifest"));

            if (scan != null && scan.getCompatibility() == ScriptCompatibility.ENHANCED_ONLY) {
                ScriptCompatibilityScan.Reason reason = scan.getUses().isEmpty() ? scan.getWarnings().getFirst() : scan.getUses().getFirst();

                output.println(Exceptions.format("Warning: the scripts may change the game ({0}).", reason));
            }

            return;
        }

        if (scan == null || compatibility == ScriptCompatibility.COMPATIBLE) {
            output.println("The map is compatible: the scripts do not change the game.");

            return;
        }

        output.println(scan.getUses().isEmpty() ? "The map is enhanced-only: the scan cannot check every script."
                                                : "The map is enhanced-only: the scripts change the game.");
        printReasons(output, "  ", scan.getUses());
        printReasons(output, "Warning: ", scan.getWarnings());
    }

    private static void printReasons(@NotNull PrintStream output, @NotNull String prefix, @NotNull List<ScriptCompatibilityScan.Reason> reasons) {
        for (int index = 0; index < reasons.size() && index < MAXIMUM_PRINTED_REASONS; index++) {
            output.println(prefix + reasons.get(index));
        }

        if (reasons.size() > MAXIMUM_PRINTED_REASONS) {
            output.println(Exceptions.format("{0}and {1} more.", prefix, reasons.size() - MAXIMUM_PRINTED_REASONS));
        }
    }


    /**
     * Creates a {@link ScriptPackTool} instance.
     */
    public ScriptPackTool() {
        super(ID, "<map> --script <folder> -o <output> [--protect [--source-map <file>]] [--compatibility enhanced-only|compatible|auto]",
              ScriptToolOption.ofRequiredValue(SCRIPT_OPTION), ScriptToolOption.ofRequiredValue(OUTPUT_OPTION),
              ScriptToolOption.ofFlag(PROTECT_OPTION), ScriptToolOption.ofValue(SOURCE_MAP_OPTION),
              ScriptToolOption.ofValue(COMPATIBILITY_OPTION));
    }


    /**
     * Does the work of the tool.
     *
     * @param context the context of the tool's run, which holds the tool's arguments
     * @param path    the first argument, the map
     * @param output  the stream of the result lines
     * @param errors  the stream of the failure messages that do not end the tool
     * @return {@code true} if the tool succeeded, {@code false} otherwise
     * @throws IllegalArgumentException if an argument is wrong or the name of the output file does not fit the compatibility mark
     * @throws IOException              if the script folder is no script package or a file cannot be read or written
     */
    @Override
    boolean execute(@NotNull ModContext context, @NotNull String path, @NotNull PrintStream output, @NotNull PrintStream errors) throws IOException {
        ProgramArguments arguments = context.getArguments();
        LocalFile map = requireMap(arguments, path);
        Map<String, String> values = this.readOptions(arguments);

        if (values.containsKey(SOURCE_MAP_OPTION) && !values.containsKey(PROTECT_OPTION)) {
            throw Exceptions.newIllegalArgumentException("The option {0} needs {1}.", SOURCE_MAP_OPTION, PROTECT_OPTION);
        }

        ScriptPackage scriptPackage = ScriptCompiledMapUtils.shrinkMaps(ScriptPackage.readFolder(arguments.getFolder(values.get(SCRIPT_OPTION))));
        byte[] mapFile = map.readAllBytes();
        ScriptCompatibility mark = values.containsKey(COMPATIBILITY_OPTION) ? readCompatibility(values.get(COMPATIBILITY_OPTION))
                                                                            : scriptPackage.getManifest().getCompatibility();
        ScriptCompatibilityScan scan = mark == ScriptCompatibility.ENHANCED_ONLY ? null : ScriptCompatibilityScan.scan(scriptPackage);
        ScriptCompatibility compatibility = mark == ScriptCompatibility.AUTO && scan != null ? scan.getCompatibility() : mark;
        LocalFile outputFile = arguments.getSaveFile(values.get(OUTPUT_OPTION));

        requireExtension(outputFile, compatibility);

        if (!values.containsKey(PROTECT_OPTION)) {
            outputFile.write(ScriptStorageUtils.writePackage(mapFile, map.getLocation(), scriptPackage));
            printPacked(output, scriptPackage, outputFile);
            printCompatibility(output, values.containsKey(COMPATIBILITY_OPTION), mark, compatibility, scan);

            return true;
        }

        ScriptSourceMap sourceMap = ScriptSourceMap.readCompiled(scriptPackage.getScripts());
        ScriptPackage protectedPackage = ScriptProtector.protectPackage(scriptPackage, sourceMap);
        LocalFile sourceMapFile = values.containsKey(SOURCE_MAP_OPTION) ? arguments.getSaveFile(values.get(SOURCE_MAP_OPTION)) : null;

        outputFile.write(ScriptStorageUtils.writePackage(mapFile, map.getLocation(), protectedPackage, true));

        if (sourceMapFile != null) {
            sourceMap.write(sourceMapFile);
        }

        printPacked(output, protectedPackage, outputFile);
        printCompatibility(output, values.containsKey(COMPATIBILITY_OPTION), mark, compatibility, scan);
        output.println(sourceMapFile == null
                       ? Exceptions.format("The map is protected. Wrote no source map; {0} <file> writes the one that {1} needs.", SOURCE_MAP_OPTION,
                                           ScriptTraceTool.ID)
                       : Exceptions.format("The map is protected. Wrote the source map {0}; the map does not hold it.", sourceMapFile));

        return true;
    }
}
