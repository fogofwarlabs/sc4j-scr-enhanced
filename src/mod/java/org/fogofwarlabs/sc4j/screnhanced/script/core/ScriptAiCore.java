package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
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
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getUnitStrength", 2, call -> {
            int index = this.readStrengthIndex(call);

            return (double) Integer.toUnsignedLong(this.requireStrengths().getLiveStrengths()[index]);
        });
        namespace.define("setUnitStrength", 3, call -> {
            this.scriptGame.checkWritable();

            int index = this.readStrengthIndex(call);
            long value = ScriptCoreUtils.readLong(call, 2);

            if (value < 0) {
                throw ScriptCoreException.newRangeError("The strength {0} is negative.", value);
            }

            this.requireStrengths().getLiveStrengths()[index] = (int) value;

            return null;
        });
    }

    /**
     * Reads the unit type and direction arguments as the index of their entry in the strength table: the air strengths, then the ground ones.
     *
     * @throws ScriptException     if an argument is not of its type
     * @throws ScriptCoreException if the unit type is outside its range
     */
    private int readStrengthIndex(@NotNull ScriptCall call) throws ScriptException {
        int unitType = ScriptCoreUtils.requireId("unit type", call.getInt(0), ScrUnitIds.NONE);
        boolean air = call.getBoolean(1);

        return (air ? UnitStrengthTable.AIR : UnitStrengthTable.GROUND) * UnitsDat.UNIT_COUNT + unitType;
    }

    /**
     * @return the strength table of the game
     * @throws ScriptCoreException if the game has none
     */
    private @NotNull UnitStrengthTable requireStrengths() {
        UnitStrengthTable strengths = this.scriptGame.getGame().getUnitStrengthTable();

        if (strengths == null) {
            throw ScriptCoreException.newTypeError("The game has no unit strength table.");
        }

        return strengths;
    }
}
