package org.fogofwarlabs.sc4j.screnhanced.script.runtime;

import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.script.ScriptErrorType;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;

/**
 * Generates the random numbers of a script runtime from the engine's standard generator ({@link PcgRandom}) seeded with the runtime's seed: a
 * number takes the high bits of as many draws as make its bits. The same seed gives the same numbers on every platform.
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
     * Draws {@value #NUMBER_BITS} random bits from the high bits of as many draws of the generator as make them.
     *
     * @throws ScriptException if the generator is locked
     */
    private long nextBits() throws ScriptException {
        if (!this.generator.isActive()) {
            throw new ScriptException(ScriptErrorType.TYPE_ERROR, "Local code cannot draw random numbers.");
        }

        int outputBits = this.generator.getOutputBits();
        long bits = 0L;

        for (int collected = 0; collected < NUMBER_BITS; collected += outputBits) {
            int taken = Math.min(outputBits, NUMBER_BITS - collected);

            bits = bits << taken | Integer.toUnsignedLong(this.generator.next()) >>> outputBits - taken;
        }

        return bits;
    }
}
