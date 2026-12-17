package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptErrorType;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptCoreDefinition;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptCoreException;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptCoreNamespace;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines the host functions of the script globals on a script machine, as globals with dotted names that the bootstrap of the prelude moves
 * into their objects ({@link ScriptPrelude}): every function of the {@code core} namespace ({@link ScriptCoreNamespace}) under its path, such
 * as {@code core.unit.getOrderQueue}, and the script RNG as {@code random.next}, {@code random.nextInt}, {@code random.chance} and
 * {@code Math.random}.
 * <p>
 * The arguments reach a {@code core} function as a {@link ScriptCall}, a thrown {@link ScriptCoreException} becomes an error of its type
 * that the script can catch, and the result becomes a script value as {@link ScriptFunction#call} describes. Any other
 * {@link RuntimeException} of a {@code core} function becomes an {@code Error} with the exception's text.
 */
final class ScriptGlobalUtils {
    /**
     * The separator of the names of the dotted globals.
     */
    static final char NAME_SEPARATOR = '.';

    private static final @NotNull String RANDOM_PREFIX = "random.";
    private static final @NotNull String MATH_RANDOM_NAME = "Math.random";
    /**
     * The largest bound of {@code random.nextInt}: every integer below it is exact as a JavaScript number.
     */
    private static final double LARGEST_RANDOM_BOUND = 0x1.0p53;

    private static final @NotNull String NAME_KEY = "name";
    private static final @NotNull String FUNCTIONS_KEY = "functions";
    private static final @NotNull String NAMESPACES_KEY = "namespaces";

    /**
     * Defines the functions of the {@code core} namespace as dotted globals.
     *
     * @param functions the host functions of the script machine
     * @param core      the {@code core} namespace
     * @return the layout of the namespace for the bootstrap: {@code {functions, namespaces}}, the names of its functions and the layouts of its inner namespaces, each with its {@code name}
     * @throws ScriptException if the machine refuses a global name
     */
    static @NotNull Map<String, Object> defineCore(@NotNull ScriptHostFunctions functions, @NotNull ScriptCoreNamespace core) throws ScriptException {
        return defineNamespace(functions, core.getName(), core);
    }

    private static @NotNull Map<String, Object> defineNamespace(@NotNull ScriptHostFunctions functions, @NotNull String path,
                                                                @NotNull ScriptCoreNamespace namespace) throws ScriptException {
        List<Object> functionNames = new ArrayList<>();
        List<Object> namespaces = new ArrayList<>();

        for (ScriptCoreDefinition definition : namespace.getFunctions()) {
            ScriptFunction function = definition.getFunction();

            functions.define(path + NAME_SEPARATOR + definition.getName(), definition.getArgumentCount(), call -> callCore(function, call));
            functionNames.add(definition.getName());
        }

        for (ScriptCoreNamespace inner : namespace.getNamespaces()) {
            Map<String, Object> layout = defineNamespace(functions, path + NAME_SEPARATOR + inner.getName(), inner);

            layout.put(NAME_KEY, inner.getName());
            namespaces.add(layout);
        }

        Map<String, Object> layout = new LinkedHashMap<>();

        layout.put(FUNCTIONS_KEY, functionNames);
        layout.put(NAMESPACES_KEY, namespaces);

        return layout;
    }

    private static @Nullable Object callCore(@NotNull ScriptFunction function, @NotNull ScriptCall call) throws ScriptException {
        try {
            return function.call(call);
        } catch (ScriptCoreException exception) {
            throw new ScriptException(exception.getErrorType(), exception.getMessage());
        } catch (RuntimeException exception) {
            throw new ScriptException(ScriptErrorType.ERROR, exception.toString());
        }
    }

    /**
     * Defines the script RNG as dotted globals: {@code random.next()} (a number at least {@code 0} and below {@code 1}),
     * {@code random.nextInt(bound)} (an integer at least {@code 0} and below a positive integer bound up to {@code 2^53}),
     * {@code random.chance(probability)} ({@code true} with the probability) and {@code Math.random()}, which draws as {@code random.next()}.
     * A locked generator refuses each with a {@code TypeError}.
     *
     * @param functions the host functions of the script machine
     * @param random    the script RNG
     * @throws ScriptException if the machine refuses a global name
     */
    static void defineRandom(@NotNull ScriptHostFunctions functions, @NotNull ScriptRandom random) throws ScriptException {
        functions.define(RANDOM_PREFIX + "next", 0, call -> random.nextDouble());
        functions.define(RANDOM_PREFIX + "nextInt", 1, call -> {
            double bound = readNumber(call, 0);

            if (!(bound >= 1 && bound <= LARGEST_RANDOM_BOUND) || bound != StrictMath.floor(bound)) {
                throw new ScriptException(ScriptErrorType.RANGE_ERROR, "random.nextInt needs an integer bound from 1 to 2^53.");
            }

            return (double) random.nextLong((long) bound);
        });
        functions.define(RANDOM_PREFIX + "chance", 1, call -> {
            double probability = readNumber(call, 0);

            return random.nextDouble() < probability;
        });
        functions.define(MATH_RANDOM_NAME, 0, call -> random.nextDouble());
    }

    /**
     * Reads an argument that is a number.
     *
     * @return the number, or {@link Double#NaN} if the argument is no number
     */
    private static double readNumber(@NotNull ScriptCall call, int index) {
        try {
            return call.getDouble(index);
        } catch (ScriptException exception) {
            return Double.NaN;
        }
    }


    private ScriptGlobalUtils() {
    }
}
