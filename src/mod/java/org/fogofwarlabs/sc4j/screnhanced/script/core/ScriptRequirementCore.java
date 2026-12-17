package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementSystem;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Defines {@code core.requirements}: the requirement scripts of the game and the native requirement tests that read them, which the command
 * card's requirement conditions and the production, research, upgrade and order commands run.
 * <p>
 * The scripts by kind: {@code 0} orders, {@code 1} technology use, {@code 2} research, {@code 3} upgrades and {@code 4} unit production.
 * {@code getScriptLength(kind)} and {@code getScriptWord(kind, position)} read a script's WORDs, the same array an EUD write changes;
 * {@code setScriptWord(kind, position, word)} writes one in shared code. A script keeps its length. The DAT requirement index columns
 * ({@code core.dat}) keep the start positions their first test built, so a word written in place of an entry's ID changes no start; a
 * column entry set to {@code 0xFFFF} makes the next test of the kind build the column again from the script.
 * <p>
 * {@code checkOrder(unit, order, player)}, {@code checkTechnologyUse(unit, tech, player)}, {@code checkResearch(unit, tech, player)},
 * {@code checkUpgrade(unit, upgrade, player)} and {@code checkBuild(unit, unitType, player)} run the native test for a live unit and a player
 * slot and return its result: {@code 0} when the requirements hold, else the failure code in the low byte, with {@code 0x10000} set when the
 * command card shows the button disabled rather than hidden. A test may build a DAT index column, as the command card's tests do.
 */
final class ScriptRequirementCore {
    /**
     * The number of requirement scripts.
     */
    private static final int SCRIPT_COUNT = ScrRequirementSystem.BUILD + 1;
    /**
     * The largest WORD value.
     */
    private static final int WORD_MAXIMUM = 0xFFFF;

    /**
     * Runs one native requirement test.
     */
    @FunctionalInterface
    private interface RequirementTest {
        int check(@NotNull ScrRequirementSystem requirements, @NotNull Unit unit, int id, int player);
    }

    private final @NotNull ScriptGame scriptGame;
    private final @NotNull ScriptUnitCore unitCore;

    /**
     * Creates a {@link ScriptRequirementCore} instance.
     *
     * @param scriptGame the game binding
     * @param unitCore   the unit functions, which read the unit arguments
     */
    ScriptRequirementCore(@NotNull ScriptGame scriptGame, @NotNull ScriptUnitCore unitCore) {
        this.scriptGame = scriptGame;
        this.unitCore   = unitCore;
    }

    /**
     * Defines the functions of {@code core.requirements}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getScriptLength", 1, call -> (double) this.readScript(call).length);
        namespace.define("getScriptWord", 2, call -> {
            int[] script = this.readScript(call);

            return (double) script[ScriptCoreUtils.requireId("script position", call.getInt(1), script.length)];
        });
        namespace.define("setScriptWord", 3, call -> {
            this.scriptGame.checkWritable();

            int[] script = this.readScript(call);
            int position = ScriptCoreUtils.requireId("script position", call.getInt(1), script.length);
            int word = ScriptCoreUtils.requireId("script word", call.getInt(2), WORD_MAXIMUM + 1);

            script[position] = word;

            return null;
        });

        this.defineTest(namespace, "checkOrder", ScrRequirementSystem::checkOrder);
        this.defineTest(namespace, "checkTechnologyUse", ScrRequirementSystem::checkTechnologyUse);
        this.defineTest(namespace, "checkResearch", ScrRequirementSystem::checkResearch);
        this.defineTest(namespace, "checkUpgrade", ScrRequirementSystem::checkUpgrade);
        this.defineTest(namespace, "checkBuild", ScrRequirementSystem::checkBuild);
    }

    /**
     * Defines a test {@code name(unit, id, player)}.
     */
    private void defineTest(@NotNull ScriptCoreNamespace namespace, @NotNull String name, @NotNull RequirementTest test) {
        namespace.define(name, 3, call -> {
            Unit unit = this.unitCore.readUnit(call, 0);
            int id = call.getInt(1);
            int player = ScriptCoreUtils.requireId("player", call.getInt(2), PlayerTable.PLAYER_SLOTS);

            return (double) test.check(this.scriptGame.getGame().getRequirements(), unit, id, player);
        });
    }

    private int @NotNull [] readScript(@NotNull ScriptCall call) throws ScriptException {
        int kind = ScriptCoreUtils.requireId("requirement script", call.getInt(0), SCRIPT_COUNT);

        return this.scriptGame.getGame().getRequirements().getScripts()[kind];
    }
}
