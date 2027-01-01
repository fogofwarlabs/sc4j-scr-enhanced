package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.scr.content.ScrDamageKinds;
import org.fogofwarlabs.sc4j.scr.game.combat.UnitDamage;
import org.jetbrains.annotations.NotNull;

/**
 * Defines {@code core.combat}: the combat tables of the game that EUD writes change ({@link UnitDamage}).
 * <p>
 * {@code getDamageMultiplier(damageType, size)} and {@code setDamageMultiplier(damageType, size, value)}: the factor in {@code 1/256} that
 * scales the damage of a weapons.dat damage type ({@code 0} independent, {@code 1} explosive, {@code 2} concussive, {@code 3} normal,
 * {@code 4} ignore armor) against a units.dat size ({@code 0} independent, {@code 1} small, {@code 2} medium, {@code 3} large), an unsigned
 * DWORD of the multiplier table, whose rows start with the damage type. {@code getFleeDistanceCount()}, {@code getFleeDistance(index)} and
 * {@code setFleeDistance(index, pixels)}: the distances a fleeing unit tries in order, unsigned DWORDs.
 */
final class ScriptCombatCore {
    /**
     * The number of unit sizes.
     */
    private static final int SIZE_COUNT = 4;
    /**
     * The entries of one row of the multiplier table: the damage type, then one per size.
     */
    private static final int MULTIPLIER_ROW_LENGTH = SIZE_COUNT + 1;
    /**
     * The index of the entry of damage type {@code 0} and size {@code 0}, after the header row and the first row's type.
     */
    private static final int FIRST_MULTIPLIER = MULTIPLIER_ROW_LENGTH + 1;

    /**
     * Reads the damage type and size arguments as the index of their entry in the multiplier table.
     *
     * @throws ScriptException        if an argument is not an integer
     * @throws ScriptRefusalException if an argument is outside its range
     */
    private static int readMultiplierIndex(@NotNull ScriptCall call) throws ScriptException {
        int damageType = ScriptCoreUtils.requireId("damage type", call.getInt(0), ScrDamageKinds.getTypes().size());
        int size = ScriptCoreUtils.requireId("unit size", call.getInt(1), SIZE_COUNT);

        return FIRST_MULTIPLIER + damageType * MULTIPLIER_ROW_LENGTH + size;
    }


    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptCombatCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptCombatCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.combat}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getDamageMultiplier", 2, call -> {
            int index = readMultiplierIndex(call);

            return (double) Integer.toUnsignedLong(this.getDamage().getDamageMultipliers()[index]);
        });
        namespace.defineFunction("setDamageMultiplier", 3, call -> {
            this.scriptGame.checkWritable();

            int index = readMultiplierIndex(call);
            int value = ScriptCoreUtils.readUnsigned(call, 2, "value");

            this.getDamage().getDamageMultipliers()[index] = value;

            return null;
        });

        namespace.defineFunction("getFleeDistanceCount", 0, call -> (double) this.getDamage().getFleeDistances().length);
        namespace.defineFunction("getFleeDistance", 1, call -> {
            int[] distances = this.getDamage().getFleeDistances();
            int index = ScriptCoreUtils.requireId("flee distance", call.getInt(0), distances.length);

            return (double) Integer.toUnsignedLong(distances[index]);
        });
        namespace.defineFunction("setFleeDistance", 2, call -> {
            this.scriptGame.checkWritable();

            int[] distances = this.getDamage().getFleeDistances();
            int index = ScriptCoreUtils.requireId("flee distance", call.getInt(0), distances.length);
            int value = ScriptCoreUtils.readUnsigned(call, 1, "value");

            distances[index] = value;

            return null;
        });
    }

    private @NotNull UnitDamage getDamage() {
        return this.scriptGame.getGame().getUnitDamage();
    }
}
