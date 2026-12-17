package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.data.type.constant.TriggerUnitGroups;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.*;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.visibility.SightCoverage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Defines {@code core.player}: the players by slot id from {@code 0} to {@value PlayerTable#PLAYER_SLOTS} minus one.
 * <p>
 * {@code getCount()}, {@code getName(player)}, {@code getRace(player)}, {@code getType(player)}, {@code isHuman(player)},
 * {@code getMinerals(player)}, {@code setMinerals(player, amount)}, {@code addMinerals(player, amount)},
 * {@code subtractMinerals(player, amount)}, the same four for gas, {@code getSupplyUsed(player, race)}, {@code getSupplyProvided(player, race)}
 * and {@code getSupplyMax(player, race)} (half supply units of a race from {@code 0} Zerg to {@code 2} Protoss), {@code getAlliance(player,
 * other)} and {@code setAlliance(player, other, alliance)} ({@code 0} enemy, {@code 1} allied, {@code 2} allied victory), and
 * {@code endGame(player, result)}. The resource writes run the Set Resources routine: setting sets the gathered amount too, adding adds to it,
 * subtracting leaves {@code 0} when the amount is not below the current one as unsigned numbers, and players from
 * {@value PlayerTable#PLAYABLE_PLAYER_SLOTS} keep their resources. {@code getResources(player, resourceType)} reads ore, gas, or ore and gas
 * ({@code 0} to {@code 2}) as the Accumulate condition does.
 * <p>
 * The counters of the trigger conditions and actions take a unit operand, a unit type or a unit group from {@value TriggerUnitGroups#ANY_UNIT}
 * (any unit, men, buildings, factories): {@code getDeaths(player, unitType)}, {@code setDeaths}, {@code addDeaths} and
 * {@code subtractDeaths(player, unitType, amount)} (Deaths and Set Deaths), {@code getKills(player, unitType)} (Kill),
 * {@code getScore(player, scoreType)}, {@code setScore}, {@code addScore} and {@code subtractScore(player, scoreType, amount)} (Score and Set
 * Score, score types {@code 0} to {@code 7}, set for players below {@value PlayerTable#PLAYABLE_PLAYER_SLOTS}),
 * {@code countUnits(player, unitType, completed)} (Command), {@code countUnitsAt(player, unitType, location, completed)} (Bring) and
 * {@code countOpponents(player)} (Opponents). {@code killUnits} and {@code removeUnits(player, unitType, location, count)} kill or remove units
 * of the player as Kill Unit and Remove Unit do, at a location or everywhere for location {@code -1}, at most {@code count} units or all for
 * {@code 0}. {@code runAiScript(player, script)} and {@code runAiScriptAt(player, script, location)} start an AI script by its four-character
 * id, its first character in the low byte, and return {@code false} when the player may not run it.
 * <p>
 * {@code setMissionObjectives(player, text)} sets the mission objectives as Set Mission Objectives does, with the text as a registered map
 * string ({@link ScriptGame#findStringIndex}).
 * <p>
 * The local display functions act when the player is the local player, change no game state and work in shared code only, also in a read-only game:
 * {@code print(player, text, forced)} (Display Text Message: a forced text always shows, another one when the subtitle option is on),
 * {@code pingMinimap(player, x, y)} (Minimap Ping at a map position), {@code playSound(player, path)} (Play WAV with a sound file path of the
 * map file), {@code showTalkingPortrait(player, unitType, milliseconds)} (Talking Portrait), {@code setUnitSpeechMuted(player, muted)}
 * (Mute and Unmute Unit Speech) and {@code centerView(player, x, y)}, which centers the local screen on a map position at once, as the
 * multiplayer Center View action moves it ({@link LocalView#centerScreen}); it returns nothing and does nothing while the local view or its
 * display geometry is unknown.
 * <p>
 * The upgrade, technology and unit availability state of a player, which EUD writes change too: {@code getUpgradeLevel(player, upgrade)},
 * {@code setUpgradeLevel(player, upgrade, level)} (then refreshes the upgrade flags of the player's units, as a finished upgrade does),
 * {@code getMaxUpgradeLevel} and {@code setMaxUpgradeLevel}, {@code isUpgradeInProgress(player, upgrade)}, {@code isTechResearched(player,
 * tech)} and {@code setTechResearched(player, tech, researched)}, {@code isTechAvailable} and {@code setTechAvailable(player, tech,
 * available)}, {@code isTechInProgress(player, tech)}, {@code isUnitAvailable(player, unitType)} and {@code setUnitAvailable(player,
 * unitType, available)} (the map settings' production availability; a game without map settings allows every unit type, and making a type
 * unavailable there throws a {@code TypeError}).
 * <p>
 * The selections of the players from {@code 0} to {@value PlayerTable#PLAYABLE_PLAYER_SLOTS} minus one, which the selection commands change
 * and every machine holds: {@code getSelection(player)} (the ids of the live units up to the first empty position, empty for the other players)
 * and {@code setSelection(player, ids)}, which replaces the selection as a replacing selection command of the player does
 * ({@link UnitSelection#select}): at most {@value UnitSelection#MAXIMUM_SELECTED} live units, of which the command's rules take some; it
 * returns the number of selected units and shows the selection to the local player as the local selection.
 * <p>
 * {@code endGame} ends the game for a player from {@code 0} to {@value PlayerTable#PLAYABLE_PLAYER_SLOTS} minus one as the Victory
 * ({@value TriggerPlayerResults#VICTORY}), Defeat ({@value TriggerPlayerResults#DEFEAT}) and Draw ({@value TriggerPlayerResults#DRAW})
 * actions do and returns {@code false} when a defeat or a draw meets a victory.
 * <p>
 * The player state that EUD writes change, stored as such a write stores it: {@code getGatheredMinerals}, {@code setGatheredMinerals},
 * {@code getGatheredGas} and {@code setGatheredGas} (the gathered totals of the score); {@code getSharedVision(player)} and
 * {@code setSharedVision(player, mask)} (the players that see what the player's units see, one bit per player and the player's own bit
 * included; the write sets the player table's shared vision and the sight coverage, as the vision command and the AI script do, without the command's
 * permission test); {@code getPausesLeft(player)} and {@code setPausesLeft(player, pauses)} (the pauses a player from {@code 0} to
 * {@value PlayerTable#PLAYABLE_PLAYER_SLOTS} minus one has left, which the network pause takes); {@code getStartLocationX(player)} and
 * {@code getStartLocationY(player)} ({@code -1} for a player without one) and {@code setStartLocation(player, x, y)} ({@code false} for a
 * player without one), the start location the computer players and the start screen read.
 * <p>
 * The colour rows of the players, presentation that runs in shared and local code and changes no game state, stored as EUD writes store them:
 * {@code getUnitColor(player, index)} and {@code setUnitColor(player, index, paletteIndex)} (the palette index of the remapped unit colour
 * {@code 0} to {@code 7}; the first one is also the player's HD team colour), {@code getMinimapColor(player)} and
 * {@code setMinimapColor(player, paletteIndex)}. Every client frame reads them; a player shown in a custom colour of the game keeps it in the HD
 * team colour and on the minimap.
 */
final class ScriptPlayerCore {
    /**
     * The number of alliance states: enemy, allied and allied victory.
     */
    private static final int ALLIANCE_COUNT = PlayerRelations.ALLIED_VICTORY + 1;
    /**
     * The limit of Kill Unit and Remove Unit that takes every unit.
     */
    private static final int ALL_UNITS = 999999;
    /**
     * The count of {@code killUnits} and {@code removeUnits} that takes every unit.
     */
    private static final int EVERY_UNIT_COUNT = 0;
    /**
     * The largest upgrade level, a byte.
     */
    private static final int MAXIMUM_LEVEL = 0xFF;
    /**
     * The unit availability byte of a unit type a player may produce.
     */
    private static final int UNIT_AVAILABLE = 1;
    /**
     * The mask of a BYTE, the most pauses a player has left.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The largest value of a WORD coordinate.
     */
    private static final int WORD_MAXIMUM = 0xFFFF;
    /**
     * The number of palette indices of a colour row.
     */
    private static final int PALETTE_SIZE = 256;

    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptPlayerCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptPlayerCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.player}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getCount", 0, call -> (double) PlayerTable.PLAYER_SLOTS);
        namespace.define("getName", 1, call -> this.getName(this.readPlayerId(call, 0)));
        namespace.define("getRace", 1, call -> (double) this.readPlayer(call, 0).getRace());
        namespace.define("getType", 1, call -> (double) this.readPlayer(call, 0).getType());
        namespace.define("isHuman", 1, call -> this.readPlayer(call, 0).getType() == PlayerTypes.HUMAN);

        this.defineResourceFunctions(namespace);
        this.defineSupplyFunctions(namespace);
        this.defineCounterFunctions(namespace);
        this.defineUnitFunctions(namespace);
        this.defineAllianceFunctions(namespace);
        this.defineDisplayFunctions(namespace);
        this.defineProgressFunctions(namespace);
        this.defineSelectionFunctions(namespace);
        this.defineVisionFunctions(namespace);
        this.defineStartFunctions(namespace);
        this.defineColorFunctions(namespace);

        namespace.define("setMissionObjectives", 2, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            String text = call.getString(1);
            ScrTriggerContext triggers = this.scriptGame.requireTriggerContext();

            triggers.setMissionObjectives(player, this.scriptGame.findStringIndex(text));

            return null;
        });
        namespace.define("endGame", 2, call -> {
            this.scriptGame.checkWritable();

            int player = this.readTriggerPlayerId(call, 0);
            int result = call.getInt(1);

            if (result != TriggerPlayerResults.VICTORY && result != TriggerPlayerResults.DEFEAT && result != TriggerPlayerResults.DRAW) {
                throw ScriptCoreException.newRangeError("The result {0} is not a victory, a defeat or a draw.", result);
            }

            return this.scriptGame.requireTriggerContext().endGame(player, result);
        });
    }

    private void defineResourceFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getMinerals", 1, call -> (double) this.readPlayer(call, 0).getMinerals());
        this.defineResourceWrite(namespace, "setMinerals", TriggerModifiers.SET_TO, TriggerScoreActionsUtils.RESOURCE_MINERALS);
        this.defineResourceWrite(namespace, "addMinerals", TriggerModifiers.ADD, TriggerScoreActionsUtils.RESOURCE_MINERALS);
        this.defineResourceWrite(namespace, "subtractMinerals", TriggerModifiers.SUBTRACT, TriggerScoreActionsUtils.RESOURCE_MINERALS);
        namespace.define("getGas", 1, call -> (double) this.readPlayer(call, 0).getGas());
        this.defineResourceWrite(namespace, "setGas", TriggerModifiers.SET_TO, TriggerScoreActionsUtils.RESOURCE_GAS);
        this.defineResourceWrite(namespace, "addGas", TriggerModifiers.ADD, TriggerScoreActionsUtils.RESOURCE_GAS);
        this.defineResourceWrite(namespace, "subtractGas", TriggerModifiers.SUBTRACT, TriggerScoreActionsUtils.RESOURCE_GAS);
        namespace.define("getResources", 2, call -> {
            Player player = this.readPlayer(call, 0);
            int resourceType = ScriptCoreUtils.readResourceType(call, 1);

            return (double) TriggerConditions.readResources(player, resourceType);
        });

        namespace.define("getGatheredMinerals", 1, call -> (double) this.readPlayer(call, 0).getGatheredMinerals());
        namespace.define("setGatheredMinerals", 2, call -> {
            this.scriptGame.checkWritable();

            Player player = this.readPlayer(call, 0);
            int amount = call.getInt(1);

            player.setGatheredMinerals(amount);

            return null;
        });
        namespace.define("getGatheredGas", 1, call -> (double) this.readPlayer(call, 0).getGatheredGas());
        namespace.define("setGatheredGas", 2, call -> {
            this.scriptGame.checkWritable();

            Player player = this.readPlayer(call, 0);
            int amount = call.getInt(1);

            player.setGatheredGas(amount);

            return null;
        });
    }

    /**
     * Defines a write of a player's minerals or gas that runs the Set Resources routine with a modifier; players from
     * {@value PlayerTable#PLAYABLE_PLAYER_SLOTS} keep their resources, as Set Resources leaves them.
     */
    private void defineResourceWrite(@NotNull ScriptCoreNamespace namespace, @NotNull String name, int modifier, int resourceType) {
        namespace.define(name, 2, call -> {
            this.scriptGame.checkWritable();

            int id = this.readPlayerId(call, 0);
            int amount = call.getInt(1);
            Player player = this.requirePlayer(id);

            if (id < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                TriggerScoreActionsUtils.setResources(player, modifier, resourceType, amount);
            }

            return null;
        });
    }

    private void defineSupplyFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getSupplyUsed", 2, call -> {
            int counter = this.readSupplyCounter(call);

            return (double) this.requireAccounting().getSupplyUsed(counter);
        });
        namespace.define("getSupplyProvided", 2, call -> {
            int counter = this.readSupplyCounter(call);

            return (double) this.requireAccounting().getSupplyProvided(counter);
        });
        namespace.define("getSupplyMax", 2, call -> {
            int counter = this.readSupplyCounter(call);

            return (double) this.requireAccounting().getSupplyCap(counter);
        });
    }

    /**
     * Defines the functions of the deaths, kills and score counters and of the unit and opponent counts of the trigger conditions.
     */
    private void defineCounterFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getDeaths", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.readUnitOperand(call, 1);

            return (double) this.scriptGame.requireTriggerContext().getDeaths(player, unitType);
        });
        this.defineDeathsWrite(namespace, "setDeaths", TriggerModifiers.SET_TO);
        this.defineDeathsWrite(namespace, "addDeaths", TriggerModifiers.ADD);
        this.defineDeathsWrite(namespace, "subtractDeaths", TriggerModifiers.SUBTRACT);
        namespace.define("getKills", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.readUnitOperand(call, 1);

            return (double) this.scriptGame.requireTriggerContext().getKills(player, unitType);
        });

        namespace.define("getScore", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int scoreType = ScriptCoreUtils.readScoreType(call, 1);

            return (double) this.scriptGame.requireTriggerContext().getScore(player, scoreType);
        });
        this.defineScoreWrite(namespace, "setScore", TriggerModifiers.SET_TO);
        this.defineScoreWrite(namespace, "addScore", TriggerModifiers.ADD);
        this.defineScoreWrite(namespace, "subtractScore", TriggerModifiers.SUBTRACT);

        namespace.define("countUnits", 3, call -> {
            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.readUnitOperand(call, 1);
            boolean completed = call.getBoolean(2);

            return (double) this.scriptGame.requireTriggerContext().countCommandedUnits(player, unitType, completed);
        });
        namespace.define("countUnitsAt", 4, call -> {
            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.readUnitOperand(call, 1);
            int location = ScriptCoreUtils.readLocationId(call, 2);
            boolean completed = call.getBoolean(3);

            return (double) this.scriptGame.requireTriggerContext().countUnitsAt(player, unitType, location, completed);
        });
        namespace.define("countOpponents", 1, call -> {
            int player = this.readPlayerId(call, 0);

            return (double) this.scriptGame.requireTriggerContext().countOpponents(player);
        });
    }

    /**
     * Defines a write of a player's deaths of a unit operand that runs the Set Deaths routine with a modifier.
     */
    private void defineDeathsWrite(@NotNull ScriptCoreNamespace namespace, @NotNull String name, int modifier) {
        namespace.define(name, 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.readUnitOperand(call, 1);
            int amount = call.getInt(2);

            this.scriptGame.requireTriggerContext().setDeaths(player, unitType, modifier, amount);

            return null;
        });
    }

    /**
     * Defines a write of a player's score of a score type that runs the Set Score routine with a modifier.
     */
    private void defineScoreWrite(@NotNull ScriptCoreNamespace namespace, @NotNull String name, int modifier) {
        namespace.define(name, 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readTriggerPlayerId(call, 0);
            int scoreType = ScriptCoreUtils.readScoreType(call, 1);
            int amount = call.getInt(2);

            this.scriptGame.requireTriggerContext().setScore(player, scoreType, modifier, amount);

            return null;
        });
    }

    /**
     * Defines the functions that kill or remove a player's units and start AI scripts for a player.
     */
    private void defineUnitFunctions(@NotNull ScriptCoreNamespace namespace) {
        this.defineUnitRemoval(namespace, "killUnits", false);
        this.defineUnitRemoval(namespace, "removeUnits", true);

        namespace.define("runAiScript", 2, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int script = call.getInt(1);

            return this.scriptGame.requireTriggerContext().runAiScript(player, script);
        });
        namespace.define("runAiScriptAt", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int script = call.getInt(1);
            int location = ScriptCoreUtils.readLocationId(call, 2);

            return this.scriptGame.requireTriggerContext().runAiScriptAt(player, script, location);
        });
    }

    /**
     * Defines a function that kills or removes a player's units of a unit operand as Kill Unit and Remove Unit do, at a location or everywhere.
     */
    private void defineUnitRemoval(@NotNull ScriptCoreNamespace namespace, @NotNull String name, boolean remove) {
        namespace.define(name, 4, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.readUnitOperand(call, 1);
            int location = ScriptCoreUtils.readOptionalLocationId(call, 2);
            int count = call.getInt(3);

            if (count < 0) {
                throw ScriptCoreException.newRangeError("The unit count {0} is negative.", count);
            }

            ScrTriggerContext triggers = this.scriptGame.requireTriggerContext();
            int locationIndex = location == ScriptCoreUtils.NO_ID ? TriggerUnitActions.NO_LOCATION : location;
            int limit = count == EVERY_UNIT_COUNT ? ALL_UNITS : count;

            this.scriptGame.getGame().getTriggerUnitActions().removeUnits(triggers, player, unitType, locationIndex, limit, remove);

            return null;
        });
    }

    private void defineAllianceFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getAlliance", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int other = this.readPlayerId(call, 1);

            return (double) this.scriptGame.getGame().getPlayerTable().requirePlayerRelations().getAlliance(player, other);
        });
        namespace.define("setAlliance", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readTriggerPlayerId(call, 0);
            int other = this.readPlayerId(call, 1);
            int alliance = ScriptCoreUtils.requireId("alliance", call.getInt(2), ALLIANCE_COUNT);

            this.scriptGame.requireTriggerContext().setAllianceStatus(player, other, alliance);

            return null;
        });
    }

    /**
     * Defines the local display functions, which change no game state; they work in shared code only, also while the game is read-only.
     */
    private void defineDisplayFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("print", 3, call -> {
            this.scriptGame.checkShared();

            int player = this.readPlayerId(call, 0);
            String text = call.getString(1);
            boolean forced = call.getBoolean(2);

            this.scriptGame.requireTriggerContext().displayText(player, text, forced);

            return null;
        });
        namespace.define("pingMinimap", 3, call -> {
            this.scriptGame.checkShared();

            int player = this.readPlayerId(call, 0);
            int x = call.getInt(1);
            int y = call.getInt(2);

            this.scriptGame.requireTriggerContext().pingMinimap(player, x, y);

            return null;
        });
        namespace.define("playSound", 2, call -> {
            this.scriptGame.checkShared();

            int player = this.readPlayerId(call, 0);
            byte[] path = call.getString(1).getBytes(StandardCharsets.UTF_8);

            this.scriptGame.requireTriggerContext().playSound(player, path);

            return null;
        });
        namespace.define("showTalkingPortrait", 3, call -> {
            this.scriptGame.checkShared();

            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.requireId("unit type", call.getInt(1), ScrUnitIds.NONE);
            int milliseconds = call.getInt(2);

            if (milliseconds < 0) {
                throw ScriptCoreException.newRangeError("The duration {0} is negative.", milliseconds);
            }

            this.scriptGame.requireTriggerContext().showTalkingPortrait(player, unitType, milliseconds);

            return null;
        });
        namespace.define("setUnitSpeechMuted", 2, call -> {
            this.scriptGame.checkShared();

            int player = this.readPlayerId(call, 0);
            boolean muted = call.getBoolean(1);

            this.scriptGame.requireTriggerContext().setUnitSpeechMuted(player, muted);

            return null;
        });
        namespace.define("centerView", 3, call -> {
            this.scriptGame.checkShared();

            int player = this.readPlayerId(call, 0);
            int x = call.getInt(1);
            int y = call.getInt(2);

            if (player == this.scriptGame.requireTriggerContext().getLocalPlayer()) {
                this.scriptGame.getGame().getInterfaceLink().getLocalView().centerScreen(x, y);
            }

            return null;
        });
    }

    /**
     * Defines the upgrade levels, the technologies and the unit availability of the players.
     */
    private void defineProgressFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getUpgradeLevel", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int upgrade = this.readUpgrade(call, 1);

            return (double) this.requireUpgrades().getLevel(player, upgrade);
        });
        namespace.define("setUpgradeLevel", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int upgrade = this.readUpgrade(call, 1);
            int level = this.readLevel(call, 2);

            this.requireUpgrades().setLevel(player, upgrade, level);
            this.scriptGame.getGame().getUnitResearch().applyToPlayerUnits(player, this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.define("getMaxUpgradeLevel", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int upgrade = this.readUpgrade(call, 1);

            return (double) this.requireUpgrades().getMaximumLevel(player, upgrade);
        });
        namespace.define("setMaxUpgradeLevel", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int upgrade = this.readUpgrade(call, 1);
            int level = this.readLevel(call, 2);

            this.requireUpgrades().setMaximumLevel(player, upgrade, level);

            return null;
        });
        namespace.define("isUpgradeInProgress", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int upgrade = this.readUpgrade(call, 1);

            return this.requireUpgrades().isUpgrading(player, upgrade);
        });

        namespace.define("isTechResearched", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int technology = this.readTechnology(call, 1);

            return this.requireTechnologies().isResearched(player, technology);
        });
        namespace.define("setTechResearched", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int technology = this.readTechnology(call, 1);
            boolean researched = call.getBoolean(2);

            this.requireTechnologies().setResearched(player, technology, researched);

            return null;
        });
        namespace.define("isTechAvailable", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int technology = this.readTechnology(call, 1);

            return this.requireTechnologies().isAvailable(player, technology);
        });
        namespace.define("setTechAvailable", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int technology = this.readTechnology(call, 1);
            boolean available = call.getBoolean(2);

            this.requireTechnologies().setAvailable(player, technology, available);

            return null;
        });
        namespace.define("isTechInProgress", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int technology = this.readTechnology(call, 1);

            return this.requireTechnologies().isResearching(player, technology);
        });

        namespace.define("isUnitAvailable", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.requireId("unit type", call.getInt(1), ScrUnitIds.NONE);
            PlayerUnitAvailability availability = this.scriptGame.getGame().getPlayerTable().getPlayerUnitAvailability();

            return availability == null || availability.isAllowed(player, unitType);
        });
        namespace.define("setUnitAvailable", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int unitType = ScriptCoreUtils.requireId("unit type", call.getInt(1), ScrUnitIds.NONE);
            boolean available = call.getBoolean(2);
            PlayerUnitAvailability availability = this.scriptGame.getGame().getPlayerTable().getPlayerUnitAvailability();

            if (availability != null) {
                availability.writeByte(player, unitType, available ? UNIT_AVAILABLE : 0);
            } else if (!available) {
                throw ScriptCoreException.newTypeError("The game has no unit availability: only a game with map settings has one.");
            }

            return null;
        });
    }

    /**
     * Defines the selections of the players, the synchronized selections that the selection commands change.
     */
    private void defineSelectionFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getSelection", 1, call -> {
            int player = this.readPlayerId(call, 0);
            Game game = this.scriptGame.getGame();
            UnitSelection selection = game.getSelection();

            if (selection == null || player >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                return List.of();
            }

            return ScriptUnitCore.createSelectionIds(game.getUnitSystem().requireUnitPool(),
                                                     position -> selection.getSelectedPoolIndexRaw(player, position));
        });
        namespace.define("setSelection", 2, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int[] ids = ScriptCoreUtils.readIntegers(call, 1);
            Game game = this.scriptGame.getGame();
            UnitSelection selection = game.getSelection();
            UnitPool pool = game.getUnitSystem().requireUnitPool();

            if (selection == null) {
                throw ScriptCoreException.newTypeError("The game has no player selections.");
            }

            if (player >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                throw ScriptCoreException.newRangeError("The player {0} has no selection.", player);
            }

            if (ids.length > UnitSelection.MAXIMUM_SELECTED) {
                throw ScriptCoreException.newRangeError("A selection holds at most {0} units, not {1}.",
                                                        UnitSelection.MAXIMUM_SELECTED, ids.length);
            }

            Unit[] units = new Unit[ids.length];

            for (int index = 0; index < ids.length; index++) {
                if (!ScriptUnitCore.isLive(pool, ids[index])) {
                    throw ScriptCoreException.newRangeError("The unit {0} does not exist.", ids[index]);
                }

                units[index] = pool.getUnit(ids[index]);
            }

            selection.select(game, player, units);

            int count = 0;

            while (count < UnitSelection.MAXIMUM_SELECTED && selection.getSelectedPoolIndexRaw(player, count) != LocalSelection.EMPTY_SLOT) {
                count++;
            }

            if (player == this.scriptGame.findLocalPlayer()) {
                Unit[] selected = new Unit[count];

                for (int position = 0; position < count; position++) {
                    selected[position] = pool.getUnit(selection.getSelectedPoolIndexRaw(player, position));
                }

                game.getInterfaceLink().getLocalSelection().showSelection(selected);
            }

            return (double) count;
        });
    }

    /**
     * Defines the shared vision of the players and the pauses they have left.
     */
    private void defineVisionFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getSharedVision", 1, call -> {
            int player = this.readPlayerId(call, 0);
            int mask = this.scriptGame.getGame().getPlayerTable().requirePlayerRelations().getSharedVision(player);

            return (double) Integer.toUnsignedLong(mask);
        });
        namespace.define("setSharedVision", 2, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int mask = (int) ScriptCoreUtils.readLong(call, 1);
            Game game = this.scriptGame.getGame();
            SightCoverage sight = game.getSightCoverage();

            if (sight == null) {
                throw ScriptCoreException.newTypeError("The game has no sight coverage.");
            }

            game.getPlayerTable().requirePlayerRelations().setSharedVision(player, mask);
            sight.setSharedVisionMask(player, mask);

            return null;
        });

        namespace.define("getPausesLeft", 1, call -> {
            int player = this.readTriggerPlayerId(call, 0);

            return (double) (this.scriptGame.getGame().getGameContext().getContextPauses()[player] & BYTE_MASK);
        });
        namespace.define("setPausesLeft", 2, call -> {
            this.scriptGame.checkWritable();

            int player = this.readTriggerPlayerId(call, 0);
            int pauses = call.getInt(1);

            if (pauses < 0 || pauses > BYTE_MASK) {
                throw ScriptCoreException.newRangeError("The pauses {0} are not from 0 to {1}.", pauses, BYTE_MASK);
            }

            this.scriptGame.getGame().getGameContext().getContextPauses()[player] = (byte) pauses;

            return null;
        });
    }

    /**
     * Defines the start locations of the players, which the computer players and the start screen read.
     */
    private void defineStartFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getStartLocationX", 1, call -> {
            StartLocation start = this.findStartLocation(this.readPlayerId(call, 0));

            return (double) (start == null ? ScriptCoreUtils.NO_ID : start.getX());
        });
        namespace.define("getStartLocationY", 1, call -> {
            StartLocation start = this.findStartLocation(this.readPlayerId(call, 0));

            return (double) (start == null ? ScriptCoreUtils.NO_ID : start.getY());
        });
        namespace.define("setStartLocation", 3, call -> {
            this.scriptGame.checkWritable();

            int player = this.readPlayerId(call, 0);
            int positionX = this.readWord(call, 1);
            int positionY = this.readWord(call, 2);
            List<StartLocation> starts = this.scriptGame.getGame().getPlayerTable().getStartLocations();

            for (int index = 0; index < starts.size(); index++) {
                if (starts.get(index).getOwner() == player) {
                    starts.set(index, new StartLocation(player, positionX, positionY));

                    return true;
                }
            }

            return false;
        });
    }

    /**
     * Finds the first start location a player owns.
     *
     * @return the start location, or {@code null} if the player owns none
     */
    private @Nullable StartLocation findStartLocation(int player) {
        for (StartLocation start : this.scriptGame.getGame().getPlayerTable().getStartLocations()) {
            if (start.getOwner() == player) {
                return start;
            }
        }

        return null;
    }

    /**
     * Defines the colour rows of the players, presentation that every client frame reads.
     */
    private void defineColorFunctions(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getUnitColor", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int index = ScriptCoreUtils.requireId("unit color index", call.getInt(1), PlayerColorRows.UNIT_ROW);

            return (double) this.requireColorRows().getUnitColor(player, index);
        });
        namespace.define("setUnitColor", 3, call -> {
            int player = this.readPlayerId(call, 0);
            int index = ScriptCoreUtils.requireId("unit color index", call.getInt(1), PlayerColorRows.UNIT_ROW);
            int palette = readPaletteIndex(call, 2);

            this.requireColorRows().setUnitColor(player, index, palette);

            return null;
        });
        namespace.define("getMinimapColor", 1, call -> {
            int player = this.readPlayerId(call, 0);

            return (double) this.requireColorRows().getMinimapColor(player);
        });
        namespace.define("setMinimapColor", 2, call -> {
            int player = this.readPlayerId(call, 0);
            int palette = readPaletteIndex(call, 1);

            this.requireColorRows().setMinimapColor(player, palette);

            return null;
        });
    }

    /**
     * @return the player colour rows of the game
     * @throws ScriptCoreException if the game has no player colour rows
     */
    private @NotNull PlayerColorRows requireColorRows() {
        PlayerColorRows rows = this.scriptGame.getGame().getPlayerTable().getPlayerColorRows();

        if (rows == null) {
            throw ScriptCoreException.newTypeError("The game has no player colors.");
        }

        return rows;
    }

    /**
     * Reads a palette index.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is outside {@code 0} to {@value #PALETTE_SIZE} minus one
     */
    private static int readPaletteIndex(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("palette index", call.getInt(index), PALETTE_SIZE);
    }

    /**
     * Reads a WORD coordinate.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is outside {@code 0} to {@value #WORD_MAXIMUM}
     */
    private int readWord(@NotNull ScriptCall call, int index) throws ScriptException {
        int value = call.getInt(index);

        if (value < 0 || value > WORD_MAXIMUM) {
            throw ScriptCoreException.newRangeError("The coordinate {0} is not from 0 to {1}.", value, WORD_MAXIMUM);
        }

        return value;
    }

    private int readUpgrade(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("upgrade type", call.getInt(index), ScrUpgradeIds.NONE);
    }

    private int readTechnology(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("tech type", call.getInt(index), ScrTechIds.NONE);
    }

    /**
     * Reads an upgrade level, a byte.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is outside {@code 0} to {@value #MAXIMUM_LEVEL}
     */
    private int readLevel(@NotNull ScriptCall call, int index) throws ScriptException {
        int level = call.getInt(index);

        if (level < 0 || level > MAXIMUM_LEVEL) {
            throw ScriptCoreException.newRangeError("The level {0} is not from 0 to {1}.", level, MAXIMUM_LEVEL);
        }

        return level;
    }

    private @NotNull PlayerUpgrades requireUpgrades() {
        return this.scriptGame.getGame().getPlayerTable().requirePlayerUpgrades();
    }

    private @NotNull PlayerTechnology requireTechnologies() {
        return this.scriptGame.getGame().getPlayerTable().requirePlayerTechnology();
    }

    private int readPlayerId(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("player", call.getInt(index), PlayerTable.PLAYER_SLOTS);
    }

    /**
     * Reads a player that owns triggers, from {@code 0} to {@value PlayerTable#PLAYABLE_PLAYER_SLOTS} minus one.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is not such a player
     */
    private int readTriggerPlayerId(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("player", call.getInt(index), PlayerTable.PLAYABLE_PLAYER_SLOTS);
    }

    private @NotNull Player readPlayer(@NotNull ScriptCall call, int index) throws ScriptException {
        return this.requirePlayer(this.readPlayerId(call, index));
    }

    /**
     * Returns the player of a slot.
     *
     * @throws ScriptCoreException if the slot has no player
     */
    private @NotNull Player requirePlayer(int id) {
        Player player = this.scriptGame.getGame().getPlayerTable().getPlayer(id);

        if (player == null) {
            throw ScriptCoreException.newRangeError("The player slot {0} has no player.", id);
        }

        return player;
    }

    /**
     * Reads the player and race arguments of a supply function as the index of the supply counters: the race base plus the player.
     */
    private int readSupplyCounter(@NotNull ScriptCall call) throws ScriptException {
        int player = this.readPlayerId(call, 0);
        int race = ScriptCoreUtils.requireId("race", call.getInt(1), ScrRaceIds.PLAYABLE_COUNT);

        return race * PlayerTable.PLAYER_SLOTS + player;
    }

    private @NotNull UnitAccounting requireAccounting() {
        return this.scriptGame.getGame().getPlayerTable().requireUnitAccounting();
    }

    /**
     * Reads the name of a player from the game header: the null-terminated UTF-8 name of the player's record.
     *
     * @param id the slot id of the player
     * @return the name, empty if the game has no header
     */
    private @NotNull String getName(int id) {
        byte[] header = this.scriptGame.getGame().getGameContext().getGameHeaderSection();
        int start = ReplayHeaderBuilder.PLAYERS_OFFSET + id * ReplayHeaderBuilder.PLAYER_RECORD_SIZE + ReplayHeaderBuilder.PLAYER_NAME_OFFSET;
        int limit = ReplayHeaderBuilder.PLAYERS_OFFSET + (id + 1) * ReplayHeaderBuilder.PLAYER_RECORD_SIZE;

        if (header == null || limit > header.length) {
            return "";
        }

        int end = start;

        while (end < limit && header[end] != 0) {
            end++;
        }

        return new String(header, start, end - start, StandardCharsets.UTF_8);
    }
}
