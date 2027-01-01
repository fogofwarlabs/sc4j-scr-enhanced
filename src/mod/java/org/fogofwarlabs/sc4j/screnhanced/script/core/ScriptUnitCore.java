package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitSpells;
import org.fogofwarlabs.sc4j.scr.game.combat.UnitDamage;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.order.ScrOrderSystem;
import org.fogofwarlabs.sc4j.scr.game.order.UnitOrderEligibility;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptExecutor;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerUnitActions;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitTypeTraitsUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitPositioning;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

/**
 * Defines {@code core.unit}: the units by the index of their unit pool slot, from {@code 1} to {@code getCapacity()}.
 * <p>
 * A slot holds a live unit while it is allocated, has a sprite and does not run the Die order; {@code getGeneration(id)} is the number
 * of units the slot has held, which distinguishes the units that one slot holds in turn. {@code getIds()} lists the live units in slot order. Every
 * other function needs a live unit and throws a {@code RangeError} for another id.
 * <p>
 * Reads: {@code getType}, {@code getOwner}, {@code getX}, {@code getY}, {@code getHp}, {@code getShields}, {@code getEnergy},
 * {@code getMaxEnergy} (raw {@code 1/256} units, the maximum after the energy upgrades), {@code getOrder}, {@code getTarget} ({@code -1}
 * without a target unit), {@code getTargetX}, {@code getTargetY}, {@code getStatus} (the status flags), {@code getImageType} (the image type
 * of the main image of the unit's sprite), {@code getSprite} (the slot of the unit's sprite in {@code core.sprite}, {@code -1} for none),
 * {@code getResources} (the resource amount of a resource container), {@code getHangarCount} (the Interceptors or Scarabs inside and outside
 * the hangar), {@code isCompleted}, {@code isCloaked}, {@code isBurrowed}, {@code isInvincible} and {@code isDisabled} (the disabled status or a
 * disabling status timer).
 * <p>
 * Writes of raw amounts: {@code setHp} (the hit point routine, at least {@code 1} and at most the maximum), {@code setShields} and {@code setEnergy}
 * (at most the maximum, {@code false} for a unit without shields or energy). Writes through the routines of the trigger actions and the order system:
 * {@code setHpPercent}, {@code setShieldsPercent} and {@code setEnergyPercent} (Modify Unit Hit Points, Shield Points and Energy with a percentage of
 * the maximum), {@code setInvincible} (Set Invincibility), {@code enableDoodad} and {@code disableDoodad} (Set Doodad State), {@code setResources}
 * (Modify Unit Resource Amount, from {@code 0} to {@value #MAXIMUM_RESOURCES}; {@code false} for a unit that is no resource container),
 * {@code addHangarCount(id, count)} (Modify Unit Hanger Count: up to {@code count} Interceptors or Scarabs while the hangar takes another one;
 * {@code false} for a unit without a hangar), {@code create(type, owner, x, y)} (Create Unit without its failure messages; the new id or {@code -1}),
 * {@code kill} and {@code remove} (Kill Unit and Remove Unit), {@code damage(id, amount, source, sourcePlayer)} (the damage routine after armor and
 * shields: the raw amount comes off the hit points and a unit whose hit points run out dies, its death and kill credited to the attacking unit
 * {@code source} and player {@code sourcePlayer}, each {@code -1} for none; a source unit is revealed to the damaged unit's owner as an attacker's
 * is; {@code false} for a subunit), {@code applyDamage(id, amount, source, sourcePlayer, weapon, damageType)} (the weapon damage routine of a
 * full-damage hit ({@link UnitDamage#dealWeaponDamage(int, int, int, int, Unit, int, Unit, int, int)}): the damage decision, hallucination, acid
 * spores, the defensive matrix, shields, armor and the size factor of the damage type, then the damage routine; the raw base amount, the attacking
 * unit {@code source} ({@code -1} for none), the attacking player {@code sourcePlayer}, the weapon ({@code -1} for none) and the {@code weapons.dat}
 * damage type ({@code -1} for the weapon's); the hit faces the source unit's heading, else the unit's own; {@code false} for a subunit),
 * {@code move(id, x, y)} (Move Unit), {@code give(id, player)} (Give Units to Player) and {@code issueOrder(id, order, target, x, y, queued)} (with
 * {@code target} {@code -1} and not queued the Order action to the position; queued or with a target unit the order system after the order
 * requirement test, which appends a queued order behind the queue of an order that takes one). A write that the routine refuses returns
 * {@code false}.
 * <p>
 * The unit fields that EUD maps read and write, as raw values with a {@code get} and a {@code set} each. The status timers count status steps
 * of eight frames: {@code StimTimer} (refreshes the speed when it starts or ends), {@code EnsnareTimer}, {@code LockdownTimer},
 * {@code StasisTimer}, {@code MaelstromTimer}, {@code PlagueTimer} and {@code IrradiateTimer} (a timer that starts runs the effect's apply
 * routine, which adds the overlay and disables or slows the unit, then takes the value; {@code 0} runs the effect's end routine),
 * {@code DefensiveMatrixTimer} (starting adds the overlays, {@code 0} ends the matrix as its expiry does), {@code AcidSporeCount} (shows the
 * overlay of the count, {@code 0} removes the spores). The other fields take the value as an EUD write stores it: {@code DefensiveMatrixHp}
 * (raw {@code 1/256} units), {@code StormTimer}, {@code RemoveTimer} (frames until a timed unit is removed), {@code ParasiteFlags} and
 * {@code BlindFlags} (one bit per player), {@code GroundCooldown}, {@code AirCooldown} and {@code SpellCooldown} (frames), {@code KillCount},
 * {@code RemainingBuildTime} and {@code RemainingResearchTime} (frames of the current production, research or upgrade). Positions:
 * {@code getRallyX}, {@code getRallyY}, {@code getRallyUnit} ({@code -1} for none), {@code setRallyPosition(id, x, y)} and
 * {@code setRallyUnit(id, unit)} ({@code false} for a unit type without a rally point), {@code getMoveTargetX}, {@code getMoveTargetY} and
 * {@code setMoveTarget(id, x, y)}; {@code getDirection} and {@code setDirection} (the direction byte, turning the unit at once);
 * {@code getCurrentSpeed} and {@code getTopSpeed} ({@code 1/256} pixels per frame). Reads: {@code getBuildQueue} (the queued unit types from
 * the current one), {@code getResearch} and {@code getUpgrade} (the technology or upgrade in progress, {@code -1} for none) and
 * {@code getAddon} ({@code -1} for none). {@code setType(id, type)} changes the unit's type through the morph routine and returns
 * {@code false} for a subunit, a subunit type, or a type whose turret does not match the unit's.
 * <p>
 * Orders: {@code useWeapon(id, weapon)} (the use-weapon routine of the unit scripts: the bullets of the weapon toward the unit's order target, two
 * for a weapon of damage factor {@code 2}, none for a weapon without a flingy), {@code playAnimation(id, animation)} (the animation request the
 * orders make: every image of the unit's sprite switches to the iscript animation, from {@code 2} (GndAttkInit) to {@code 27} (Enable), and runs it
 * at once; an image whose request gate ignores the animation and a sprite inside a section that must not be broken keep theirs),
 * {@code getOrderQueue(id)} (the orders waiting behind the current one, first to last, as records {@code order}, {@code target} and
 * {@code targetGeneration} ({@code -1} without a live target unit), {@code x}, {@code y} and {@code unitType} ({@code -1} for none)),
 * {@code getSecondaryOrder}, {@code getSecondaryOrderState} and {@code setSecondaryOrder(id, order)} (the native routine: a changed order clears the
 * state and the unit in production). {@code getButtonSet} and {@code setButtonSet} (the WORD of the unit's command card button set, which the native
 * routines of morphs, completion and burrowing write again). The construction fields as an EUD write stores them: {@code HpGain} and
 * {@code ShieldGain} (raw {@code 1/256} units added each construction frame) and {@code getPreviousHp} (the whole hit points a morphing unit had,
 * which a cancelled Zerg building gives back).
 * <p>
 * Stats of single units, which last while the unit lives ({@link ScriptUnitStats}): {@code getWeaponRange(id, weapon)} (the maximum range the
 * simulation uses), {@code getWeaponRangeBonus} and {@code setWeaponRangeBonus} (pixels added to the maximum range of the unit's weapons and of
 * its turret's), {@code getSpeedPercent} and {@code setSpeedPercent} (the percentage of its movement speeds and acceleration, {@code 100} for the
 * native ones; a change recalculates the speeds), {@code getMaxHp} (the maximum hit points the game uses, raw {@code 1/256} units) and
 * {@code setMaxHp} (the unit's own maximum, at least {@code 1}, or {@code -1} for that of its type; the hit points then stay at most the
 * maximum). {@code findPlacement(type, owner, x, y)} gives the position {@code create} would place the unit at, as {@code [x, y]}, or
 * {@code null}; shared code only, since the search uses the unit finder's working state.
 * <p>
 * Sight: {@code getVisibilityFlags} (the players whose sight covers the unit's sprite, one bit per player), {@code getDetectionFlags} (the
 * players that detect the unit), {@code isVisibleTo(id, player)} and {@code isDetectedBy(id, player)} (the visibility system's tests: seen
 * and, when cloaked or burrowed, detected). {@code getAirStrength} and {@code getGroundStrength} are the unit's values for the computer
 * players. The unit finder, in shared code only because its searches use the finder's working state: {@code findInRectangle(left, top,
 * right, bottom)} (the units whose bounds meet the rectangle) and {@code findAtPoint(x, y)} (the units whose bounds hold the point), the live
 * units in the finder's order.
 * <p>
 * Ground: {@code canReach(id, x, y)} (the ground reachability test of the routines: a unit that does not move on the ground reaches every
 * position, a ground unit the positions of its connected area of the ground; a position outside the map throws a {@code RangeError}, and a
 * game without pathing regions a {@code TypeError}).
 */
final class ScriptUnitCore {
    /**
     * The fixed-point shift of hit points, shields and energy.
     */
    private static final int FIXED_POINT_SHIFT = 8;

    /**
     * The largest resource amount of a resource container, a WORD.
     */
    private static final int MAXIMUM_RESOURCES = 0xFFFF;

    /**
     * The damage divisor of a full-damage hit.
     */
    private static final int FULL_DAMAGE_DIVISOR = 1;

    /**
     * The largest speed percentage of a unit.
     */
    private static final int MAXIMUM_SPEED_PERCENT = 10000;

    /**
     * Checks whether a slot holds a live unit.
     *
     * @param pool the unit pool
     * @param id   the slot index
     * @return {@code true} if the slot is allocated, its unit has a sprite and does not run the Die order, {@code false} otherwise
     */
    static boolean isLive(@NotNull UnitPool pool, int id) {
        if (id < 1 || id > pool.getCapacity() || !pool.isAllocated(id)) {
            return false;
        }

        Unit unit = pool.getUnit(id);

        return unit.getSpriteOrNull() != null && unit.getPrimaryOrder() != ScrOrderIds.DIE;
    }

    /**
     * Creates the array of the live units of a selection: the units of its positions up to the first empty one, in position order, without the
     * units that are not live.
     *
     * @param pool      the unit pool
     * @param selection the pool index at a position below {@link UnitSelection#MAXIMUM_SELECTED}, {@code 0} for an empty position
     * @return the unit ids
     */
    static @NotNull List<Integer> createSelectionIds(@NotNull UnitPool pool, @NotNull IntUnaryOperator selection) {
        List<Integer> ids = new ArrayList<>();

        for (int position = 0; position < UnitSelection.MAXIMUM_SELECTED; position++) {
            int id = selection.applyAsInt(position);

            if (id == LocalSelection.EMPTY_SLOT) {
                break;
            }

            if (isLive(pool, id)) {
                ids.add(id);
            }
        }

        return ids;
    }

    /**
     * Returns the live unit of a slot.
     *
     * @param pool the unit pool
     * @param id   the slot index
     * @return the unit
     * @throws ScriptRefusalException if the slot holds no live unit
     */
    static @NotNull Unit requireUnit(@NotNull UnitPool pool, int id) {
        if (!isLive(pool, id)) {
            throw ScriptRefusalException.newRangeError("The unit {0} does not exist.", id);
        }

        return pool.getUnit(id);
    }

    /**
     * Reads a raw amount of hit points, shields or energy.
     *
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument is negative
     */
    private static int readAmount(@NotNull ScriptCall call, int index) throws ScriptException {
        int amount = call.getInt(index);

        if (amount < 0) {
            throw ScriptRefusalException.newRangeError("The amount {0} is negative.", amount);
        }

        return amount;
    }

    /**
     * Reads a value of a unit field.
     *
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument is outside {@code 0} to the maximum
     */
    private static int readValue(@NotNull ScriptCall call, int index, int maximum) throws ScriptException {
        return ScriptCoreUtils.requireId("value", call.getInt(index), maximum + 1);
    }


    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptUnitCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptUnitCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.unit}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getCapacity", 0, call -> (double) this.getPool().getCapacity());
        namespace.defineFunction("getIds", 0, call -> {
            UnitPool pool = this.getPool();
            List<Integer> ids = new ArrayList<>();

            for (int id = 1; id <= pool.getCapacity(); id++) {
                if (isLive(pool, id)) {
                    ids.add(id);
                }
            }

            return ids;
        });
        namespace.defineFunction("exists", 1, call -> {
            int id = call.getInt(0);

            return isLive(this.getPool(), id);
        });
        namespace.defineFunction("getGeneration", 1, call -> {
            UnitPool pool = this.getPool();
            int id = call.getInt(0);

            if (id < 1 || id > pool.getCapacity()) {
                throw ScriptRefusalException.newRangeError("The unit slot {0} is not from 1 to {1}.", id, pool.getCapacity());
            }

            return (double) this.scriptGame.getUnitGenerations().getGeneration(id);
        });

        this.defineReads(namespace);
        this.defineWrites(namespace);
        this.defineStatusFunctions(namespace);
        this.defineProductionFunctions(namespace);
        this.defineMovementFunctions(namespace);
        this.defineVisionFunctions(namespace);
        this.defineOrderFunctions(namespace);
        this.defineFinderFunctions(namespace);
        this.defineStatFunctions(namespace);
    }

    private void defineReads(@NotNull ScriptNamespace namespace) {
        this.defineRead(namespace, "getType", Unit::getUnitId);
        this.defineRead(namespace, "getOwner", Unit::getOwnerIndex);
        this.defineRead(namespace, "getX", Unit::getPositionX);
        this.defineRead(namespace, "getY", Unit::getPositionY);
        this.defineRead(namespace, "getHp", Unit::getHitPoints);
        this.defineRead(namespace, "getShields", Unit::getShieldPoints);
        this.defineRead(namespace, "getEnergy", Unit::getEnergy);
        this.defineRead(namespace, "getMaxEnergy", this::getMaximumEnergy);
        this.defineRead(namespace, "getOrder", Unit::getPrimaryOrder);
        this.defineRead(namespace, "getTarget", unit -> this.toUnitId(unit.getOrderTargetUnit()));
        this.defineRead(namespace, "getTargetX", Unit::getOrderTargetX);
        this.defineRead(namespace, "getTargetY", Unit::getOrderTargetY);
        this.defineRead(namespace, "getStatus", Unit::getStatus);
        this.defineRead(namespace, "getImageType", unit -> {
            Sprite sprite = unit.getSpriteOrNull();
            SpriteImage image = sprite == null ? null : sprite.getMainImage();

            return image == null ? ScriptCoreUtils.NO_ID : image.getImageTypeId();
        });
        this.defineRead(namespace, "getSprite", unit -> {
            Sprite sprite = unit.getSpriteOrNull();

            return sprite == null ? ScriptCoreUtils.NO_ID : sprite.getPoolIndex();
        });
        this.defineRead(namespace, "getResources", Unit::getResources);
        this.defineRead(namespace, "getHangarCount", unit -> unit.getHangarCount(false) + unit.getHangarCount(true));

        this.defineStatusRead(namespace, "isCompleted", UnitStatusFlags.COMPLETED);
        this.defineStatusRead(namespace, "isCloaked", UnitStatusFlags.CLOAKED | UnitStatusFlags.PASSIVELY_CLOAKED);
        this.defineStatusRead(namespace, "isBurrowed", UnitStatusFlags.BURROWED);
        this.defineStatusRead(namespace, "isInvincible", UnitStatusFlags.INVINCIBLE);
        namespace.defineFunction("isDisabled", 1, call -> UnitOrderEligibility.isDisabled(this.readUnit(call, 0)));
    }

    private void defineWrites(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("setHp", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int hitPoints = readAmount(call, 1);

            this.getGame().getUnitHealth().setHitPoints(unit, Math.max(hitPoints, 1), this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.defineFunction("setShields", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int shields = readAmount(call, 1);

            if (this.getUnitTypes().getShieldEnabled(unit.getUnitId()) == 0) {
                return false;
            }

            unit.setShieldPoints(Math.min(shields, this.getMaximumShields(unit)));

            return true;
        });
        namespace.defineFunction("setEnergy", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int energy = readAmount(call, 1);

            if (!UnitTypeTraitsUtils.isSpellcaster(this.getUnitTypes(), unit)) {
                return false;
            }

            unit.setEnergy(Math.min(energy, this.getMaximumEnergy(unit)));

            return true;
        });
        namespace.defineFunction("setHpPercent", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int percent = readAmount(call, 1);

            this.getGame().getTriggerUnitActions().modifyHitPoints(unit, percent, this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.defineFunction("setShieldsPercent", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);

            return this.getGame().getTriggerUnitActions().modifyShields(unit, readAmount(call, 1));
        });
        namespace.defineFunction("setEnergyPercent", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);

            return this.getGame().getTriggerUnitActions().modifyEnergy(unit, readAmount(call, 1));
        });
        namespace.defineFunction("setInvincible", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            boolean invincible = call.getBoolean(1);

            this.getGame().getTriggerUnitActions().setInvincible(unit, invincible);

            return null;
        });
        namespace.defineFunction("enableDoodad", 1, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);

            this.getGame().getTriggerUnitActions().enableDoodad(unit, this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.defineFunction("disableDoodad", 1, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);

            this.getGame().getTriggerUnitActions().disableDoodad(unit, this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.defineFunction("setResources", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int amount = readAmount(call, 1);

            if (amount > MAXIMUM_RESOURCES) {
                throw ScriptRefusalException.newRangeError("The resource amount {0} is above {1}.", amount, MAXIMUM_RESOURCES);
            }

            return this.getGame().getTriggerUnitActions().modifyResources(unit, amount, this.scriptGame.getInstructionLimit());
        });
        namespace.defineFunction("addHangarCount", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int count = readAmount(call, 1);

            return this.getGame().getTriggerUnitActions().modifyHangar(unit, count, this.scriptGame.getInstructionLimit());
        });

        namespace.defineFunction("create", 4, call -> {
            this.scriptGame.checkWritable();

            return (double) this.createUnit(call);
        });
        namespace.defineFunction("kill", 1, call -> {
            this.scriptGame.checkWritable();

            return this.removeUnit(this.readUnit(call, 0), false);
        });
        namespace.defineFunction("damage", 4, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int amount = readAmount(call, 1);
            Unit source = this.readOptionalUnit(call, 2);
            int sourcePlayer = call.getInt(3);

            if (sourcePlayer != ScriptCoreUtils.NO_ID) {
                ScriptCoreUtils.requireId("player", sourcePlayer, PlayerTable.PLAYER_SLOTS);
            }

            if (this.isSubunitType(unit.getUnitId())) {
                return false;
            }

            this.getGame().getUnitDamage().dealUnitDamage(unit, amount, source, sourcePlayer, source != null, this.scriptGame.getInstructionLimit());

            return true;
        });
        namespace.defineFunction("applyDamage", 6, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int amount = readAmount(call, 1);
            Unit source = this.readOptionalUnit(call, 2);
            int sourcePlayer = ScriptCoreUtils.readPlayerId(call, 3);
            int weapon = call.getInt(4) == ScriptCoreUtils.NO_ID ? ScriptCoreUtils.NO_ID : ScriptBulletCore.readWeapon(call, 4);
            int damageType = call.getInt(5);

            if (damageType == ScriptCoreUtils.NO_ID && weapon != ScriptCoreUtils.NO_ID) {
                damageType = this.getGame().requireGameData().getWeaponTypes().getDamageType(weapon);
            } else {
                ScriptCoreUtils.requireId("damage type", damageType, ScrDamageKinds.getTypes().size());
            }

            if (this.isSubunitType(unit.getUnitId())) {
                return false;
            }

            int heading = source != null ? source.getHeading() : unit.getHeading();

            this.getGame().getUnitDamage().dealWeaponDamage(weapon, damageType, amount, FULL_DAMAGE_DIVISOR, source, sourcePlayer, unit, heading,
                                                            this.scriptGame.getInstructionLimit());

            return true;
        });
        namespace.defineFunction("remove", 1, call -> {
            this.scriptGame.checkWritable();

            return this.removeUnit(this.readUnit(call, 0), true);
        });
        namespace.defineFunction("move", 3, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);

            return this.moveUnit(unit, call.getInt(1), call.getInt(2));
        });
        namespace.defineFunction("give", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int owner = ScriptCoreUtils.readPlayerId(call, 1);

            return this.getGame().getUnitOwnership().giveUnit(unit, owner, this.scriptGame.getInstructionLimit());
        });
        namespace.defineFunction("issueOrder", 6, call -> {
            this.scriptGame.checkWritable();
            this.issueOrder(call);

            return null;
        });
    }

    /**
     * Defines the status timers, the cooldowns and the kill count.
     */
    private void defineStatusFunctions(@NotNull ScriptNamespace namespace) {
        UnitSpells spells = this.getGame().getUnitSpells();

        namespace.defineFunction("getStimTimer", 1, call -> (double) this.readUnit(call, 0).getSpeedIncreaseByte());
        namespace.defineFunction("setStimTimer", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int timer = readValue(call, 1, ScriptCoreUtils.BYTE_MAXIMUM);
            int previous = unit.getSpeedIncreaseByte();

            unit.setSpeedIncreaseByte(timer);

            if ((previous == 0) != (timer == 0)) {
                this.getGame().getEngineGame().getSystem(MovementSystem.KEY).recalculateSpeed(unit);
            }

            return null;
        });
        this.defineStatusTimer(namespace, "EnsnareTimer", Unit::getSpeedDecreaseByte, Unit::setSpeedDecreaseByte,
                               spells::applyEnsnare, spells::removeEnsnare);
        this.defineStatusTimer(namespace, "LockdownTimer", Unit::getLockdownTimer, Unit::setLockdownTimer,
                               spells::applyLockdown, spells::removeLockdown);
        this.defineStatusTimer(namespace, "StasisTimer", Unit::getStasisTimer, Unit::setStasisTimer, spells::applyStasis, spells::removeStasis);
        this.defineStatusTimer(namespace, "MaelstromTimer", Unit::getMaelstromTimer, Unit::setMaelstromTimer,
                               spells::applyMaelstrom, spells::removeMaelstrom);
        this.defineStatusTimer(namespace, "PlagueTimer", Unit::getPlagueTimer, Unit::setPlagueTimer,
                               spells::applyPlague, (unit, instructionLimit) -> spells.removePlague(unit));
        this.defineStatusTimer(namespace, "IrradiateTimer", Unit::getIrradiateTimer, Unit::setIrradiateTimer,
                               (unit, instructionLimit) -> spells.applyIrradiation(unit.getIrradiatedBy(), unit.getIrradiateOwner(), unit,
                                                                                   instructionLimit),
                               (unit, instructionLimit) -> spells.removeIrradiate(unit));

        namespace.defineFunction("getDefensiveMatrixTimer", 1, call -> (double) this.readUnit(call, 0).getDefensiveMatrixTimer());
        namespace.defineFunction("setDefensiveMatrixTimer", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int timer = readValue(call, 1, ScriptCoreUtils.BYTE_MAXIMUM);
            int previous = unit.getDefensiveMatrixTimer();

            if (timer == 0) {
                if (previous != 0) {
                    spells.dealDefensiveMatrixDamage(unit, unit.getDefensiveMatrixHealth(), this.scriptGame.getInstructionLimit());
                }

                return null;
            }

            unit.setDefensiveMatrixTimer(timer);

            if (previous == 0) {
                spells.createDefensiveMatrixImage(unit, this.scriptGame.getInstructionLimit());
            }

            return null;
        });
        this.defineFieldWrite(namespace, "DefensiveMatrixHp", Unit::getDefensiveMatrixHealth, Unit::setDefensiveMatrixHealth,
                              ScriptCoreUtils.WORD_MAXIMUM);

        namespace.defineFunction("getAcidSporeCount", 1, call -> (double) this.readUnit(call, 0).getAcidSporeCount());
        namespace.defineFunction("setAcidSporeCount", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int count = readValue(call, 1, ScriptCoreUtils.BYTE_MAXIMUM);

            if (count == 0) {
                if (unit.getAcidSporeCount() != 0) {
                    spells.removeAcidSpores(unit);
                }

                return null;
            }

            unit.setAcidSporeCount(count);
            spells.updateAcidSporeImage(unit, this.scriptGame.getInstructionLimit());

            return null;
        });

        this.defineFieldWrite(namespace, "StormTimer", Unit::getStormTimer, Unit::setStormTimer, ScriptCoreUtils.BYTE_MAXIMUM);
        this.defineFieldWrite(namespace, "RemoveTimer", Unit::getRemainingLifetime, Unit::setRemainingLifetime, ScriptCoreUtils.WORD_MAXIMUM);
        this.defineFieldWrite(namespace, "ParasiteFlags", Unit::getParasiteFlags, Unit::setParasiteFlags, ScriptCoreUtils.BYTE_MAXIMUM);
        this.defineFieldWrite(namespace, "BlindFlags", Unit::getBlindnessState, Unit::setBlindnessState, ScriptCoreUtils.BYTE_MAXIMUM);
        this.defineCooldown(namespace, "GroundCooldown", Unit.GROUND_COOLDOWN_SHIFT);
        this.defineCooldown(namespace, "AirCooldown", Unit.AIR_COOLDOWN_SHIFT);
        this.defineCooldown(namespace, "SpellCooldown", Unit.SPELL_COOLDOWN_SHIFT);
        this.defineFieldWrite(namespace, "KillCount", Unit::getKillCount, Unit::setKillCount, ScriptCoreUtils.BYTE_MAXIMUM);
    }

    /**
     * Defines the build queue, the remaining times, the research, the upgrade, the add-on, the rally point and the unit type change.
     */
    private void defineProductionFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getBuildQueue", 1, call -> {
            Unit unit = this.readUnit(call, 0);
            List<Integer> types = new ArrayList<>();

            for (int offset = 0; offset < Unit.BUILD_QUEUE_SLOTS; offset++) {
                int type = unit.getBuildQueueUnitType(Math.floorMod(unit.getBuildQueueIndex() + offset, Unit.BUILD_QUEUE_SLOTS));

                if (type == ScrUnitIds.NONE) {
                    break;
                }

                types.add(type);
            }

            return types;
        });
        this.defineFieldWrite(namespace, "RemainingBuildTime", Unit::getRemainingBuildTime, Unit::setRemainingBuildTime,
                              ScriptCoreUtils.WORD_MAXIMUM);
        this.defineFieldWrite(namespace, "RemainingResearchTime", Unit::getUpgradeResearchTime, Unit::setUpgradeResearchTime,
                              ScriptCoreUtils.WORD_MAXIMUM);
        this.defineRead(namespace, "getResearch", unit -> unit.getResearchType() < ScrTechIds.NONE ? unit.getResearchType() : ScriptCoreUtils.NO_ID);
        this.defineRead(namespace, "getUpgrade", unit -> unit.getUpgradeType() < ScrUpgradeIds.NONE ? unit.getUpgradeType() : ScriptCoreUtils.NO_ID);
        this.defineRead(namespace, "getAddon", unit -> this.toUnitId(unit.getAddon()));

        this.defineRead(namespace, "getRallyX", Unit::getRallyPositionX);
        this.defineRead(namespace, "getRallyY", Unit::getRallyPositionY);
        this.defineRead(namespace, "getRallyUnit", unit -> this.toUnitId(unit.getRallyTargetUnit()));
        namespace.defineFunction("setRallyPosition", 3, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int positionX = readValue(call, 1, ScriptCoreUtils.WORD_MAXIMUM);
            int positionY = readValue(call, 2, ScriptCoreUtils.WORD_MAXIMUM);

            if (!this.getUnitTypes().isRallyProducer(unit.getUnitId())) {
                return false;
            }

            unit.setRallyPositionX(positionX);
            unit.setRallyPositionY(positionY);

            return true;
        });
        namespace.defineFunction("setRallyUnit", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            Unit target = this.readOptionalUnit(call, 1);

            if (!this.getUnitTypes().isRallyProducer(unit.getUnitId())) {
                return false;
            }

            unit.setRallyTargetUnit(target);

            return true;
        });

        namespace.defineFunction("setType", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int type = ScriptCoreUtils.readUnitType(call, 1);

            return this.changeType(unit, type);
        });
    }

    /**
     * Defines the direction, the speeds and the movement target.
     */
    private void defineMovementFunctions(@NotNull ScriptNamespace namespace) {
        this.defineRead(namespace, "getDirection", Unit::getHeading);
        namespace.defineFunction("setDirection", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int direction = readValue(call, 1, ScriptCoreUtils.BYTE_MAXIMUM);

            unit.resetDirection(this.getGame(), direction);

            return null;
        });
        this.defineRead(namespace, "getCurrentSpeed", Unit::getCurrentSpeed);
        this.defineRead(namespace, "getTopSpeed", Unit::getTopSpeed);
        this.defineRead(namespace, "getMoveTargetX", Unit::getMovementDestinationX);
        this.defineRead(namespace, "getMoveTargetY", Unit::getMovementDestinationY);
        namespace.defineFunction("setMoveTarget", 3, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int positionX = readValue(call, 1, ScriptCoreUtils.WORD_MAXIMUM);
            int positionY = readValue(call, 2, ScriptCoreUtils.WORD_MAXIMUM);

            unit.setMovementDestinationX(positionX);
            unit.setMovementDestinationY(positionY);

            return null;
        });
    }

    /**
     * Defines the read and the write of a status timer with the native routines of its effect: a timer that starts runs the effect's apply
     * routine (overlay, disabling, speed) and then takes the value, a timer set to {@code 0} runs the effect's end routine, any other value
     * replaces the timer.
     */
    private void defineStatusTimer(@NotNull ScriptNamespace namespace, @NotNull String name,
                                   @NotNull ToIntFunction<Unit> read, @NotNull ObjIntConsumer<Unit> write,
                                   @NotNull ObjIntConsumer<Unit> apply, @NotNull ObjIntConsumer<Unit> remove) {
        this.defineRead(namespace, "get" + name, read);
        namespace.defineFunction("set" + name, 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int timer = readValue(call, 1, ScriptCoreUtils.BYTE_MAXIMUM);
            int previous = read.applyAsInt(unit);

            if (timer == 0) {
                if (previous != 0) {
                    remove.accept(unit, this.scriptGame.getInstructionLimit());
                }

                return null;
            }

            if (previous == 0) {
                apply.accept(unit, this.scriptGame.getInstructionLimit());
            }

            write.accept(unit, timer);

            return null;
        });
    }

    /**
     * Defines the read and the write of a field that no routine keeps, which the write stores as an EUD write does.
     */
    private void defineFieldWrite(@NotNull ScriptNamespace namespace, @NotNull String name,
                                  @NotNull ToIntFunction<Unit> read, @NotNull ObjIntConsumer<Unit> write, int maximum) {
        this.defineRead(namespace, "get" + name, read);
        namespace.defineFunction("set" + name, 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int value = readValue(call, 1, maximum);

            write.accept(unit, value);

            return null;
        });
    }

    /**
     * Defines the read and the write of a cooldown byte of the timer DWORD.
     */
    private void defineCooldown(@NotNull ScriptNamespace namespace, @NotNull String name, int shift) {
        int mask = ScriptCoreUtils.BYTE_MAXIMUM << shift;

        this.defineFieldWrite(namespace, name, unit -> (unit.getCooldownTimers() & mask) >>> shift,
                              (unit, value) -> unit.setCooldownTimers(unit.getCooldownTimers() & ~mask | value << shift),
                              ScriptCoreUtils.BYTE_MAXIMUM);
    }

    /**
     * Defines a read of a live unit that returns an integer.
     */
    private void defineRead(@NotNull ScriptNamespace namespace, @NotNull String name, @NotNull ToIntFunction<Unit> read) {
        namespace.defineFunction(name, 1, call -> (double) read.applyAsInt(this.readUnit(call, 0)));
    }

    /**
     * Defines a read of a live unit that tests status flags.
     */
    private void defineStatusRead(@NotNull ScriptNamespace namespace, @NotNull String name, int flags) {
        namespace.defineFunction(name, 1, call -> (this.readUnit(call, 0).getStatus() & flags) != 0);
    }

    private @NotNull Game getGame() {
        return this.scriptGame.getGame();
    }

    private @NotNull UnitPool getPool() {
        return this.scriptGame.getUnitPool();
    }

    private @NotNull ScrUnitTypeView getUnitTypes() {
        return this.getGame().requireGameData().getUnitTypes();
    }

    /**
     * Reads a unit argument.
     *
     * @param call  the call
     * @param index the argument index
     * @return the live unit the argument names
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no live unit
     */
    @NotNull Unit readUnit(@NotNull ScriptCall call, int index) throws ScriptException {
        return requireUnit(this.getPool(), call.getInt(index));
    }

    /**
     * Reads a unit argument or {@code -1} for none.
     *
     * @param call  the call
     * @param index the argument index
     * @return the live unit the argument names, or {@code null} for {@code -1}
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no live unit
     */
    @Nullable Unit readOptionalUnit(@NotNull ScriptCall call, int index) throws ScriptException {
        return call.getInt(index) == ScriptCoreUtils.NO_ID ? null : this.readUnit(call, index);
    }

    /**
     * @param unit a unit, or {@code null}
     * @return the id of a live unit, or {@code -1} for none or a unit that is gone
     */
    int toUnitId(@Nullable Unit unit) {
        return unit != null && isLive(this.getPool(), unit.getIndex()) ? unit.getIndex() : ScriptCoreUtils.NO_ID;
    }

    /**
     * Changes a unit's type through the morph routine, which keeps the unit, its owner, order and links, scales its hit points and rebuilds its
     * sprite and status overlays.
     *
     * @return {@code true} if the routine took the unit, {@code false} for a subunit, a subunit type or a type whose turret does not match the unit's
     */
    private boolean changeType(@NotNull Unit unit, int type) {
        boolean turret = unit.getSubunit() != null;
        boolean typeTurret = this.getUnitTypes().getFirstSubunit(type) != ScrUnitIds.NONE;

        if (this.isSubunitType(unit.getUnitId()) || this.isSubunitType(type) || turret != typeTurret) {
            return false;
        }

        this.getGame().getUnitMorphing().morph(unit, type, this.scriptGame.getInstructionLimit());

        return true;
    }

    private boolean isSubunitType(int unitType) {
        return (this.getUnitTypes().getFlags(unitType) & UnitTypeFlags.SUBUNIT) != 0;
    }

    private int getMaximumShields(@NotNull Unit unit) {
        ScrUnitTypeView units = this.getUnitTypes();

        return units.getShieldEnabled(unit.getUnitId()) != 0 ? units.getShieldAmount(unit.getUnitId()) << FIXED_POINT_SHIFT : 0;
    }

    private int getMaximumEnergy(@NotNull Unit unit) {
        ScrUnitTypeView units = this.getUnitTypes();

        return UnitTypeTraitsUtils.isSpellcaster(units, unit) ? this.getGame().getUnitInitializer().getMaximumEnergy(unit, units) : 0;
    }

    /**
     * Reads the owner argument of a unit to create: the neutral player owns every mineral field and Vespene Geyser.
     */
    private int readCreationOwner(@NotNull ScriptCall call, int type) throws ScriptException {
        int owner = ScriptCoreUtils.readPlayerId(call, 1);

        return this.getUnitTypes().isMineralField(type) || type == ScrUnitIds.RESOURCE_VESPENE_GEYSER ? PlayerTable.NEUTRAL_PLAYER_ID : owner;
    }

    /**
     * Creates a unit as Create Unit does for one player, without the messages of a failed creation: a mineral field or a Vespene Geyser belongs to
     * the neutral player.
     *
     * @return the id of the created unit, or {@code -1} if the routine creates none
     */
    private int createUnit(@NotNull ScriptCall call) throws ScriptException {
        int type = ScriptCoreUtils.readUnitType(call, 0);
        int owner = this.readCreationOwner(call, type);
        int positionX = call.getInt(2);
        int positionY = call.getInt(3);

        Unit unit = this.getGame().getTriggerUnitActions().createUnit(type, positionX, positionY, owner, false,
                                                                      this.scriptGame.getInstructionLimit());

        return unit != null ? unit.getIndex() : ScriptCoreUtils.NO_ID;
    }

    /**
     * Finds the position at which {@link #createUnit} places a unit, without creating it.
     *
     * @return the array {@code [x, y]}, or {@link ScriptNull#INSTANCE} if the routine finds none
     */
    private @NotNull Object findPlacement(@NotNull ScriptCall call) throws ScriptException {
        int type = ScriptCoreUtils.readUnitType(call, 0);
        int owner = this.readCreationOwner(call, type);
        int positionX = call.getInt(2);
        int positionY = call.getInt(3);
        int[] position = new int[UnitPositioning.POSITION_COORDINATES];

        if (!this.getGame().getTriggerUnitActions().findCreatePosition(type, positionX, positionY, owner, position)) {
            return ScriptNull.INSTANCE;
        }

        return List.of(position[UnitPositioning.X_INDEX], position[UnitPositioning.Y_INDEX]);
    }

    /**
     * Kills or removes a unit as Kill Unit and Remove Unit do without a location; a subunit stays with its unit.
     *
     * @return {@code true} if the routine took the unit, {@code false} for a subunit
     */
    private boolean removeUnit(@NotNull Unit unit, boolean remove) {
        if (this.isSubunitType(unit.getUnitId())) {
            return false;
        }

        this.getGame().getTriggerUnitActions().removeUnit(unit, remove, false);

        return true;
    }

    /**
     * Moves a unit as Move Unit does.
     *
     * @return {@code true} if Move Unit takes the unit, {@code false} otherwise
     */
    private boolean moveUnit(@NotNull Unit unit, int positionX, int positionY) {
        TriggerUnitActions actions = this.getGame().getTriggerUnitActions();

        if (!actions.canMoveUnit(unit)) {
            return false;
        }

        actions.moveUnit(unit, positionX, positionY, this.scriptGame.getInstructionLimit());

        return true;
    }

    /**
     * Issues an order: an order that replaces the queue to a position as the Order action gives it; a queued order, and an order to a target
     * unit, through the order system after the order requirement test for the unit's owner.
     */
    private void issueOrder(@NotNull ScriptCall call) throws ScriptException {
        Unit unit = this.readUnit(call, 0);
        int order = ScriptCoreUtils.requireId("order", call.getInt(1), ScrOrderIds.NONE);
        Unit target = this.readOptionalUnit(call, 2);
        int positionX = call.getInt(3);
        int positionY = call.getInt(4);
        boolean queued = call.getBoolean(5);

        if (order == ScrOrderIds.CLOAK) {
            throw ScriptRefusalException.newRangeError("The order {0} cannot be issued.", order);
        }

        int instructionLimit = this.scriptGame.getInstructionLimit();

        if (target == null && !queued) {
            this.getGame().getTriggerUnitActions().issueUnitOrder(unit, order, positionX, positionY, instructionLimit);
        } else if (this.getGame().getUnitOrderEligibility().canReceiveOrder(unit, order, unit.getOwnerIndex())) {
            this.getGame().getOrders().issue(unit, order, target, positionX, positionY, ScrUnitIds.NONE, queued, instructionLimit);
        }
    }

    /**
     * Defines the sight and detection of a unit and its strengths for the computer players.
     */
    private void defineVisionFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getVisibilityFlags", 1, call -> {
            Unit unit = this.readUnit(call, 0);

            return (double) Integer.toUnsignedLong(unit.requireSprite().getVisibilityFlags());
        });
        namespace.defineFunction("getDetectionFlags", 1, call -> {
            Unit unit = this.readUnit(call, 0);

            return (double) Integer.toUnsignedLong(unit.getDetectionFlags());
        });
        namespace.defineFunction("isVisibleTo", 2, call -> {
            Unit unit = this.readUnit(call, 0);
            int player = ScriptCoreUtils.readPlayerId(call, 1);
            org.fogofwarlabs.sc4j.engine.game.Game engine = this.getGame().getEngineGame();

            return engine.getSystem(VisibilitySystem.KEY).isUnitVisible(engine.getPlayer(player), unit);
        });
        namespace.defineFunction("isDetectedBy", 2, call -> {
            Unit unit = this.readUnit(call, 0);
            int player = ScriptCoreUtils.readPlayerId(call, 1);
            org.fogofwarlabs.sc4j.engine.game.Game engine = this.getGame().getEngineGame();

            return engine.getSystem(VisibilitySystem.KEY).isDetected(engine.getPlayer(player), unit);
        });
        this.defineRead(namespace, "getAirStrength", Unit::getAirStrength);
        this.defineRead(namespace, "getGroundStrength", Unit::getGroundStrength);
    }

    /**
     * Defines the order queue, the secondary order and the construction gains of a unit.
     */
    private void defineOrderFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("useWeapon", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int weapon = ScriptBulletCore.readWeapon(call, 1);

            this.getGame().getProjectilePhase().useWeapon(unit, weapon, this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.defineFunction("playAnimation", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int animation = call.getInt(1);

            if (animation <= IscriptExecutor.ANIMATION_DEATH || animation > IscriptExecutor.ANIMATION_ENABLE) {
                throw ScriptRefusalException.newRangeError("The animation {0} is not from {1} to {2}.",
                                                           animation, IscriptExecutor.ANIMATION_DEATH + 1, IscriptExecutor.ANIMATION_ENABLE);
            }

            this.getGame().getIscriptExecutor().runSpriteAnimation(unit.requireSprite(), unit, animation, 0, this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.defineFunction("getOrderQueue", 1, call -> {
            Unit unit = this.readUnit(call, 0);
            UnitPool pool = this.getPool();
            ScriptUnitGenerations generations = this.scriptGame.getUnitGenerations();
            List<Map<String, Object>> records = new ArrayList<>();

            for (OrderPool.Order order = unit.getFirstOrder(); order != null; order = order.getNext()) {
                Map<String, Object> record = new LinkedHashMap<>();
                Unit target = order.getTargetUnit();
                boolean live = target != null && isLive(pool, target.getIndex());

                record.put("order", order.getOrderId());
                record.put("target", live ? target.getIndex() : ScriptCoreUtils.NO_ID);
                record.put("targetGeneration", live ? generations.getGeneration(target.getIndex()) : ScriptCoreUtils.NO_ID);
                record.put("x", order.getTargetX());
                record.put("y", order.getTargetY());
                record.put("unitType", order.getUnitType() < ScrUnitIds.NONE ? order.getUnitType() : ScriptCoreUtils.NO_ID);
                records.add(ScriptCoreUtils.freeze(record));
            }

            return records;
        });

        this.defineRead(namespace, "getSecondaryOrder", Unit::getSecondaryOrder);
        this.defineRead(namespace, "getSecondaryOrderState", Unit::getSecondaryOrderState);
        namespace.defineFunction("setSecondaryOrder", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int order = ScriptCoreUtils.requireId("order", call.getInt(1), ScrOrderIds.NONE);

            ScrOrderSystem.setSecondaryOrder(unit, order);

            return null;
        });

        this.defineFieldWrite(namespace, "ButtonSet", Unit::getCurrentButtonSet, Unit::setCurrentButtonSet, ScriptCoreUtils.WORD_MAXIMUM);
        this.defineFieldWrite(namespace, "HpGain", Unit::getConstructionHitPointIncrement, Unit::setConstructionHitPointIncrement,
                              ScriptCoreUtils.WORD_MAXIMUM);
        this.defineFieldWrite(namespace, "ShieldGain", Unit::getConstructionShieldIncrement, Unit::setConstructionShieldIncrement,
                              ScriptCoreUtils.WORD_MAXIMUM);
        this.defineRead(namespace, "getPreviousHp", Unit::getPreviousVisibleHitPoints);
    }

    /**
     * Defines the searches of the unit finder, which share the finder's working state with the simulation and so run in shared code only.
     */
    private void defineFinderFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("findInRectangle", 4, call -> {
            this.scriptGame.checkShared();

            int left = call.getInt(0);
            int top = call.getInt(1);
            int right = call.getInt(2);
            int bottom = call.getInt(3);
            UnitSpatialIndex finder = this.requireFinder();

            if (!finder.hasQueryBounds()) {
                throw ScriptRefusalException.newTypeError("The unit finder has no query bounds.");
            }

            return this.createLiveIds(finder.findAllInRectangle(this.getUnitTypes(), left, top, right, bottom));
        });
        namespace.defineFunction("findAtPoint", 2, call -> {
            this.scriptGame.checkShared();

            int x = call.getInt(0);
            int y = call.getInt(1);

            return this.createLiveIds(this.requireFinder().findAllAtPoint(x, y));
        });
        namespace.defineFunction("canReach", 3, call -> {
            Unit unit = this.readUnit(call, 0);
            int x = ScriptCoreUtils.readMapX(call, 1, this.getGame().getMap());
            int y = ScriptCoreUtils.readMapY(call, 2, this.getGame().getMap());

            this.scriptGame.requireTerrainContours();

            return this.getGame().getUnitPositioning().isGroundReachable(unit, x, y);
        });
    }

    /**
     * Defines the stats of single units ({@link ScriptUnitStats}) and the placement search of {@code create}.
     */
    private void defineStatFunctions(@NotNull ScriptNamespace namespace) {
        ScriptUnitStats stats = this.scriptGame.getUnitStats();

        namespace.defineFunction("getWeaponRange", 2, call -> {
            Unit unit = this.readUnit(call, 0);
            int weapon = ScriptBulletCore.readWeapon(call, 1);

            return (double) this.getGame().getUnitTargeting().getWeaponMaximumRange(unit, weapon);
        });
        this.defineRead(namespace, "getWeaponRangeBonus", stats::getWeaponRangeBonus);
        namespace.defineFunction("setWeaponRangeBonus", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int bonus = call.getInt(1);
            Unit turret = unit.getSubunit();

            stats.setWeaponRangeBonus(unit, bonus);

            if (turret != null && this.isSubunitType(turret.getUnitId())) {
                stats.setWeaponRangeBonus(turret, bonus);
            }

            return null;
        });
        this.defineRead(namespace, "getSpeedPercent", stats::getSpeedPercent);
        namespace.defineFunction("setSpeedPercent", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int percent = readValue(call, 1, MAXIMUM_SPEED_PERCENT);

            stats.setSpeedPercent(unit, percent);
            this.getGame().getEngineGame().getSystem(MovementSystem.KEY).recalculateSpeed(unit);

            return null;
        });
        this.defineRead(namespace, "getMaxHp", unit -> this.getGame().getUnitHealth().getMaximumHitPoints(unit));
        namespace.defineFunction("setMaxHp", 2, call -> {
            this.scriptGame.checkWritable();

            Unit unit = this.readUnit(call, 0);
            int hitPoints = call.getInt(1);

            if (hitPoints < 1 && hitPoints != ScriptCoreUtils.NO_ID) {
                throw ScriptRefusalException.newRangeError("The maximum hit points {0} are below 1.", hitPoints);
            }

            stats.setMaximumHitPoints(unit, hitPoints == ScriptCoreUtils.NO_ID ? ScriptUnitStats.TYPE_MAXIMUM_HIT_POINTS : hitPoints);
            this.getGame().getUnitHealth().setHitPoints(unit, unit.getHitPoints(), this.scriptGame.getInstructionLimit());

            return null;
        });
        namespace.defineFunction("findPlacement", 4, call -> {
            this.scriptGame.checkShared();

            return this.findPlacement(call);
        });
    }

    /**
     * @return the unit finder of the game
     * @throws ScriptRefusalException if the game has none
     */
    private @NotNull UnitSpatialIndex requireFinder() {
        UnitSpatialIndex finder = this.getGame().getUnitSystem().getUnitSpatialIndex();

        if (finder == null) {
            throw ScriptRefusalException.newTypeError("The game has no unit finder.");
        }

        return finder;
    }

    /**
     * Creates the array of the live units among the pool indices of a search, in search order.
     */
    private @NotNull List<Integer> createLiveIds(int @NotNull [] indices) {
        UnitPool pool = this.getPool();
        List<Integer> ids = new ArrayList<>();

        for (int id : indices) {
            if (isLive(pool, id)) {
                ids.add(id);
            }
        }

        return ids;
    }
}
