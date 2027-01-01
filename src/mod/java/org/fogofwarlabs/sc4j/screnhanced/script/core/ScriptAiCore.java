package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UnitsDat;
import org.fogofwarlabs.sc4j.scr.game.ai.UnitStrengthTable;
import org.jetbrains.annotations.NotNull;

/**
 * Defines {@code core.ai}: the state of the computer players.
 * <p>
 * {@code getUnitStrength(unitType, air)} and {@code setUnitStrength(unitType, air, value)}: the strength of a unit type against air or ground
 * targets, an unsigned DWORD of the strength table that EUD writes change ({@link UnitStrengthTable#getLiveStrengths}), from which a unit takes
 * its own strengths ({@code core.unit.getAirStrength}, {@code core.unit.getGroundStrength}) when it is created or changes.
 */
final class ScriptAiCore {
    /**
     * Reads the unit type and direction arguments as the index of their entry in the strength table: the air strengths, then the ground ones.
     *
     * @throws ScriptException        if an argument is not of its type
     * @throws ScriptRefusalException if the unit type is outside its range
     */
    private static int readStrengthIndex(@NotNull ScriptCall call) throws ScriptException {
        int unitType = ScriptCoreUtils.readUnitType(call, 0);
        boolean air = call.getBoolean(1);

        return (air ? UnitStrengthTable.AIR : UnitStrengthTable.GROUND) * UnitsDat.UNIT_COUNT + unitType;
    }


    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptAiCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptAiCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.ai}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getUnitStrength", 2, call -> {
            int index = readStrengthIndex(call);

            return (double) Integer.toUnsignedLong(this.requireStrengths().getLiveStrengths()[index]);
        });
        namespace.defineFunction("setUnitStrength", 3, call -> {
            this.scriptGame.checkWritable();

            int index = readStrengthIndex(call);
            int value = ScriptCoreUtils.readUnsigned(call, 2, "strength");

            this.requireStrengths().getLiveStrengths()[index] = value;

            return null;
        });
    }

    /**
     * @return the strength table of the game
     * @throws ScriptRefusalException if the game has none
     */
    private @NotNull UnitStrengthTable requireStrengths() {
        UnitStrengthTable strengths = this.scriptGame.getGame().getUnitStrengthTable();

        if (strengths == null) {
            throw ScriptRefusalException.newTypeError("The game has no unit strength table.");
        }

        return strengths;
    }
}
