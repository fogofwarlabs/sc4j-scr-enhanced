package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNull;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.type.constant.TriggerUnitGroups;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Reads the arguments of the {@code core} functions beyond the readers of {@link ScriptCall} and makes their records read-only.
 * <p>
 * An integer argument is a JavaScript number that is integral and inside the signed 32-bit range; any other value throws a {@code TypeError}.
 * An id outside its range throws a {@code RangeError}.
 */
final class ScriptCoreUtils {
    /**
     * The id a {@code core} function returns for no unit, location or type.
     */
    static final int NO_ID = -1;

    /**
     * The number of resource types of the trigger routines: ore, gas, and ore and gas.
     */
    private static final int RESOURCE_TYPE_COUNT = 3;
    /**
     * The number of score types of the trigger routines: total, units, buildings, units and buildings, kills, razings, kills and razings, and
     * custom.
     */
    private static final int SCORE_TYPE_COUNT = 8;
    /**
     * The largest unsigned 32-bit value.
     */
    private static final long MAXIMUM_UNSIGNED_INTEGER = (1L << Integer.SIZE) - 1;

    /**
     * Makes a record read-only: the runtime gives it to scripts frozen.
     *
     * @param record the record
     * @return the read-only view of the record
     */
    static @NotNull Map<String, Object> freeze(@NotNull Map<String, Object> record) {
        return Collections.unmodifiableMap(record);
    }

    /**
     * Converts a result that may be missing to the result of a {@code core} function.
     *
     * @param value the result, or {@code null} if it is missing
     * @return the result, or {@link ScriptNull#INSTANCE} if it is missing
     */
    static @NotNull Object toNullable(@Nullable Object value) {
        return value == null ? ScriptNull.INSTANCE : value;
    }

    /**
     * Reads an array argument of integers.
     *
     * @param call  the call
     * @param index the argument index
     * @return the integers in array order
     * @throws ScriptException     if the argument is no plain value
     * @throws ScriptCoreException if the argument is missing or not an array, or an element is not an integral number inside the 32-bit range
     */
    static int @NotNull [] readIntegers(@NotNull ScriptCall call, int index) throws ScriptException {
        Object argument = call.isUndefined(index) ? null : call.getPlainValue(index);

        if (!(argument instanceof List<?> elements)) {
            throw ScriptCoreException.newTypeError("Argument {0} is not an array.", index + 1);
        }

        int[] values = new int[elements.size()];

        for (int element = 0; element < values.length; element++) {
            double value = elements.get(element) instanceof Number number ? number.doubleValue() : Double.NaN;

            if (!isInteger(value)) {
                throw ScriptCoreException.newTypeError("Element {0} of argument {1} is not an integer.", element, index + 1);
            }

            values[element] = (int) value;
        }

        return values;
    }

    /**
     * Reads a number argument.
     *
     * @param call  the call
     * @param index the argument index
     * @return the number as a float
     * @throws ScriptException     if the argument is missing or not a number
     * @throws ScriptCoreException if the argument is not finite
     */
    static float readNumber(@NotNull ScriptCall call, int index) throws ScriptException {
        return (float) readDouble(call, index);
    }

    /**
     * Reads a number argument at its full precision.
     *
     * @param call  the call
     * @param index the argument index
     * @return the number as a double
     * @throws ScriptException     if the argument is missing or not a number
     * @throws ScriptCoreException if the argument is not finite
     */
    static double readDouble(@NotNull ScriptCall call, int index) throws ScriptException {
        double value = call.getDouble(index);

        if (!Double.isFinite(value)) {
            throw ScriptCoreException.newTypeError("Argument {0} is not a finite number.", index + 1);
        }

        return value;
    }

    private static boolean isInteger(double value) {
        return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE && value == StrictMath.floor(value);
    }

    /**
     * Reads an integer argument of a signed or unsigned 32-bit value.
     *
     * @param call  the call
     * @param index the argument index
     * @return the integer, from {@code -2^31} to {@code 2^32 - 1}
     * @throws ScriptException     if the argument is missing or not a number
     * @throws ScriptCoreException if the argument is not an integral number inside that range
     */
    static long readLong(@NotNull ScriptCall call, int index) throws ScriptException {
        double value = call.getDouble(index);

        if (!(value >= Integer.MIN_VALUE && value <= MAXIMUM_UNSIGNED_INTEGER) || value != StrictMath.floor(value)) {
            throw ScriptCoreException.newTypeError("Argument {0} is not an integer.", index + 1);
        }

        return (long) value;
    }

    /**
     * Checks that an id lies in {@code 0} to {@code count - 1}.
     *
     * @param kind  the kind of the id for the error message
     * @param id    the id
     * @param count the number of ids
     * @return the id
     * @throws ScriptCoreException if the id is outside the range
     */
    static int requireId(@NotNull String kind, int id, int count) {
        if (id < 0 || id >= count) {
            throw ScriptCoreException.newRangeError("The {0} {1} is not from 0 to {2}.", kind, id, count - 1);
        }

        return id;
    }

    /**
     * Reads a unit operand of the trigger routines: a unit type from {@code 0} to {@value ScrUnitIds#NONE} minus one or a unit group from
     * {@value TriggerUnitGroups#ANY_UNIT} to {@value TriggerUnitGroups#FACTORIES}.
     *
     * @param call  the call
     * @param index the argument index
     * @return the unit operand
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is neither a unit type nor a unit group
     */
    static int readUnitOperand(@NotNull ScriptCall call, int index) throws ScriptException {
        int operand = requireId("unit type", call.getInt(index), TriggerUnitGroups.FACTORIES + 1);

        if (operand == ScrUnitIds.NONE) {
            throw ScriptCoreException.newRangeError("The unit type {0} is neither a unit type nor a unit group.", operand);
        }

        return operand;
    }

    /**
     * Reads a resource type of the trigger routines: {@code 0} ore, {@code 1} gas or {@code 2} ore and gas.
     *
     * @param call  the call
     * @param index the argument index
     * @return the resource type
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is not a resource type
     */
    static int readResourceType(@NotNull ScriptCall call, int index) throws ScriptException {
        return requireId("resource type", call.getInt(index), RESOURCE_TYPE_COUNT);
    }

    /**
     * Reads a score type of the trigger routines: {@code 0} total, {@code 1} units, {@code 2} buildings, {@code 3} units and buildings,
     * {@code 4} kills, {@code 5} razings, {@code 6} kills and razings or {@code 7} custom.
     *
     * @param call  the call
     * @param index the argument index
     * @return the score type
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is not a score type
     */
    static int readScoreType(@NotNull ScriptCall call, int index) throws ScriptException {
        return requireId("score type", call.getInt(index), SCORE_TYPE_COUNT);
    }

    /**
     * Reads a location argument.
     *
     * @param call  the call
     * @param index the argument index
     * @return the location index from {@code 0} to {@value ScrTriggerContext#LOCATION_COUNT} minus one
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is not a location index
     */
    static int readLocationId(@NotNull ScriptCall call, int index) throws ScriptException {
        return requireId("location", call.getInt(index), ScrTriggerContext.LOCATION_COUNT);
    }

    /**
     * Reads an optional location argument: a location index or {@value #NO_ID} for none.
     *
     * @param call  the call
     * @param index the argument index
     * @return the location index, or {@value #NO_ID} for none
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is neither a location index nor {@value #NO_ID}
     */
    static int readOptionalLocationId(@NotNull ScriptCall call, int index) throws ScriptException {
        return call.getInt(index) == NO_ID ? NO_ID : readLocationId(call, index);
    }


    private ScriptCoreUtils() {
    }
}
