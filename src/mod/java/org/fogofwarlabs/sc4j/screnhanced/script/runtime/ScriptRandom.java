package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.script.ScriptApiDefinition;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Generates the random numbers of a map script from the engine's standard generator ({@link PcgRandom}). The same seed gives the same numbers on
 * every platform.
 * <p>
 * A locked generator ({@link #setLocked}), as while local code runs, refuses every draw.
 */
final class ScriptRandom {
    /**
     * The random bits of a number below {@code 1} and of an integer below a bound: the bits of a {@code double}'s significand.
     */
    private static final int NUMBER_BITS = 53;
    private static final double NUMBER_UNIT = 0x1.0p-53;
    private static final long NUMBER_RANGE = 1L << NUMBER_BITS;
    /**
     * The largest bound of {@code random.nextInt}: every integer below it is exact as a JavaScript number.
     */
    private static final double LARGEST_BOUND = 0x1.0p53;

    private static final @NotNull String RANDOM_NAMESPACE_NAME = "random";
    private static final @NotNull String MATH_NAMESPACE_NAME = "math";

    /**
     * Defines the script RNG in two host namespaces: {@code random} with {@code next()} (a number at least {@code 0} and below {@code 1}),
     * {@code nextInt(bound)} (an integer at least {@code 0} and below a positive integer bound up to {@code 2^53}) and
     * {@code chance(probability)} ({@code true} with the probability), and {@code math} with {@code random()}, which draws as {@code next()}. A
     * locked generator refuses each with a {@code TypeError}.
     *
     * @param definition the script API
     * @param current    supplies the generator that a call draws from
     */
    static void defineFunctions(@NotNull ScriptApiDefinition definition, @NotNull Supplier<@NotNull ScriptRandom> current) {
        ScriptNamespace random = definition.createHostNamespace(RANDOM_NAMESPACE_NAME);

        random.defineFunction("next", 0, call -> current.get().nextDouble());
        random.defineFunction("nextInt", 1, call -> {
            double bound = readNumber(call, 0);

            if (!(bound >= 1 && bound <= LARGEST_BOUND) || bound != StrictMath.floor(bound)) {
                throw ScriptException.newRangeError("random.nextInt needs an integer bound from 1 to 2^53.");
            }

            return (double) current.get().nextLong((long) bound);
        });
        random.defineFunction("chance", 1, call -> {
            double probability = readNumber(call, 0);

            return current.get().nextDouble() < probability;
        });

        definition.createHostNamespace(MATH_NAMESPACE_NAME).defineFunction("random", 0, call -> current.get().nextDouble());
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


    private final @NotNull DeterministicRandom generator;

    /**
     * Creates a {@link ScriptRandom} instance that is not locked.
     *
     * @param seed the seed of the generator
     */
    ScriptRandom(long seed) {
        this.generator = PcgRandom.factory().create(seed);

        this.generator.setActive(true);
    }

    /**
     * @return the generator the numbers are drawn from, active unless the generator is locked
     */
    @NotNull DeterministicRandom getGenerator() {
        return this.generator;
    }

    /**
     * Sets whether a draw throws a {@code TypeError}.
     *
     * @param locked {@code true} to refuse the draws
     */
    void setLocked(boolean locked) {
        this.generator.setActive(!locked);
    }


    /**
     * Generates a random number from {@value #NUMBER_BITS} random bits.
     *
     * @return a random number at least {@code 0} and less than {@code 1}
     * @throws ScriptException if the generator is locked
     */
    double nextDouble() throws ScriptException {
        return this.nextBits() * NUMBER_UNIT;
    }

    /**
     * Generates a uniform random integer below a bound: {@value #NUMBER_BITS} random bits modulo the bound, drawn again while the draw falls
     * into the last incomplete multiple of the bound.
     *
     * @param bound the bound, from {@code 1} to {@code 2^53}
     * @return a random integer at least {@code 0} and less than {@code bound}
     * @throws ScriptException if the generator is locked
     */
    long nextLong(long bound) throws ScriptException {
        long bits = this.nextBits();
        long value = bits % bound;

        while (bits - value > NUMBER_RANGE - bound) {
            bits  = this.nextBits();
            value = bits % bound;
        }

        return value;
    }

    /**
     * Draws {@value #NUMBER_BITS} random bits ({@link DeterministicRandom#nextBits}).
     *
     * @throws ScriptException if the generator is locked
     */
    private long nextBits() throws ScriptException {
        if (!this.generator.isActive()) {
            throw ScriptException.newTypeError("Local code cannot draw random numbers.");
        }

        return this.generator.nextBits(NUMBER_BITS);
    }
}
