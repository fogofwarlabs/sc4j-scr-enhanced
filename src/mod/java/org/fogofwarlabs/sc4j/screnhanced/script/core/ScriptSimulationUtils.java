package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.*;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Converts the SC:R simulation events and decisions to the records of {@code core.events} and of the {@code decide} entry point, and copies
 * the values a decision hook left in a decision record back into the decision.
 * <p>
 * A record is a plain object of numbers and booleans with the {@code kind} of the event or decision: a unit is its slot id under its name and
 * the slot's generation under the name followed by {@code Generation} ({@code -1} for no unit), the main unit of an event also its captured
 * {@code unitType} and {@code owner}; a bullet is its entry of the bullet table under {@code bullet} and the generation it had then under
 * {@code bulletGeneration}; players, types and orders are their ids ({@code -1} for none); hit points are raw {@code 1/256} units. A
 * decision value that is missing, not an integer or out of its range in the record leaves the decision's value as it is.
 */
final class ScriptSimulationUtils {
    private static final @NotNull String KIND_PROPERTY = "kind";
    private static final @NotNull String GENERATION_SUFFIX = "Generation";

    /**
     * Creates the record of an event.
     *
     * @param generations the generations of the unit slots
     * @param kind        the kind of the event
     * @param event       the event
     * @param frame       the frame the event happened in
     * @param positionX   the x position in map pixels of the unit of a death when the event was queued
     * @param positionY   the y position in map pixels of the unit of a death when the event was queued
     * @return the record
     */
    static @NotNull Map<String, Object> createEventRecord(@NotNull ScriptUnitGenerations generations, @NotNull ScriptEventKind kind,
                                                          @NotNull SimulationEvent event, int frame, int positionX, int positionY) {
        Map<String, Object> values = new LinkedHashMap<>();

        values.put(KIND_PROPERTY, kind.ordinal());
        values.put("frame", frame);

        switch (event) {
            case UnitCreatedEvent created -> putMainUnit(values, generations, created.getUnit());
            case UnitCompletedEvent completed -> putMainUnit(values, generations, completed.getUnit());
            case UnitDiedEvent died -> {
                putMainUnit(values, generations, died.getUnit());
                putUnit(values, generations, "killer", died.getKiller());
                values.put("killerPlayer", died.getKillerPlayer());
                values.put("weapon", died.getWeapon());
                values.put("x", positionX);
                values.put("y", positionY);
            }
            case UnitDamagedEvent damaged -> {
                putMainUnit(values, generations, damaged.getTarget());
                putUnit(values, generations, "source", damaged.getSource());
                values.put("sourcePlayer", damaged.getSourcePlayer());
                values.put("weapon", damaged.getWeapon());
                values.put("amount", damaged.getDamage());
            }
            case OrderIssuedEvent order -> {
                putMainUnit(values, generations, order.getUnit());
                values.put("order", order.getOrderId());
                putUnit(values, generations, "target", order.getTarget());
                values.put("targetX", order.getPositionX());
                values.put("targetY", order.getPositionY());
                values.put("buildType", order.getTargetUnitType());
                values.put("queued", order.isQueued());
            }
            case TargetAcquiredEvent acquired -> {
                putMainUnit(values, generations, acquired.getUnit());
                putUnit(values, generations, "target", acquired.getTarget());
            }
            case UnitTrainedEvent trained -> {
                putMainUnit(values, generations, trained.getUnit());
                putUnit(values, generations, "producer", trained.getProducer());
            }
            case ResearchCompletedEvent research -> {
                putMainUnit(values, generations, research.getUnit());
                values.put("tech", research.getTechnology());
            }
            case UpgradeCompletedEvent upgrade -> {
                putMainUnit(values, generations, upgrade.getUnit());
                values.put("upgrade", upgrade.getUpgrade());
                values.put("level", upgrade.getLevel());
            }
            case SpellCastEvent spell -> {
                putMainUnit(values, generations, spell.getCaster());
                values.put("tech", spell.getTechnology());
                putUnit(values, generations, "target", spell.getTarget());
                values.put("targetX", spell.getPositionX());
                values.put("targetY", spell.getPositionY());
            }
            case BulletCreatedEvent bullet -> {
                values.put("bullet", bullet.getBullet().getPoolIndex());
                values.put("bullet" + GENERATION_SUFFIX, bullet.getBulletGeneration());
                values.put("weapon", bullet.getWeapon());
                values.put("player", bullet.getOwnerIndex());
                putUnit(values, generations, "source", bullet.getSource());
                putUnit(values, generations, "target", bullet.getTarget());
                values.put("targetX", bullet.getTargetX());
                values.put("targetY", bullet.getTargetY());
            }
            case BulletHitEvent bullet -> {
                values.put("bullet", bullet.getBullet().getPoolIndex());
                values.put("bullet" + GENERATION_SUFFIX, bullet.getBulletGeneration());
                values.put("weapon", bullet.getWeapon());
                values.put("player", bullet.getOwnerIndex());
                putUnit(values, generations, "source", bullet.getSource());
                putUnit(values, generations, "target", bullet.getTarget());
                values.put("targetX", bullet.getTargetX());
                values.put("targetY", bullet.getTargetY());
                values.put("missed", bullet.isMissed());
            }
            case OwnerChangedEvent owner -> {
                putMainUnit(values, generations, owner.getUnit());
                values.put("previousOwner", owner.getPreviousOwner());
                values.put("owner", owner.getOwner());
            }
            case UnitLoadedEvent loaded -> {
                putMainUnit(values, generations, loaded.getUnit());
                putUnit(values, generations, "transport", loaded.getTransport());
            }
            case UnitUnloadedEvent unloaded -> {
                putMainUnit(values, generations, unloaded.getUnit());
                putUnit(values, generations, "transport", unloaded.getTransport());
            }
            case PlayerLeftEvent left -> {
                values.put("player", left.getPlayerIndex());
                values.put("reason", left.getReason());
            }
            case PlayerResultEvent result -> {
                values.put("player", result.getPlayerIndex());
                values.put("result", result.getVictoryState());
            }
            default -> {
            }
        }

        return values;
    }

    /**
     * Creates the record of a decision with the decision's current values.
     *
     * @param generations the generations of the unit slots
     * @param kind        the kind of the decision
     * @param decision    the decision
     * @return the record
     */
    static @NotNull Map<String, Object> createDecisionRecord(@NotNull ScriptUnitGenerations generations, @NotNull ScriptDecisionKind kind,
                                                             @NotNull SimulationDecision decision) {
        Map<String, Object> values = new LinkedHashMap<>();

        values.put(KIND_PROPERTY, kind.ordinal());

        switch (decision) {
            case WeaponDamageDecision damage -> {
                putMainUnit(values, generations, damage.getTarget());
                putUnit(values, generations, "source", damage.getSource());
                values.put("sourcePlayer", damage.getSourcePlayer());
                values.put("weapon", damage.getWeapon());
                values.put("amount", damage.getDamage());
                values.put("cancelled", damage.isCancelled());
            }
            case OrderDecision order -> {
                putMainUnit(values, generations, order.getUnit());
                values.put("order", order.getOrderId());
                putUnit(values, generations, "target", order.getTargetUnit());
                values.put("targetX", order.getPositionX());
                values.put("targetY", order.getPositionY());
                values.put("requestedX", order.getRequestedPositionX());
                values.put("requestedY", order.getRequestedPositionY());
                values.put("buildType", order.getTargetUnitType());
                values.put("queued", order.isQueued());
                values.put("inserted", order.isInserted());
                values.put("rejected", order.isCancelled());
            }
            case TargetAcquisitionDecision target -> {
                putMainUnit(values, generations, target.getUnit());
                putUnit(values, generations, "target", target.getTarget());
            }
            default -> {
            }
        }

        return values;
    }

    /**
     * Copies the values the decision hooks left in a decision record back into the decision. A changed target unit must be a live unit of
     * the generation the record names; any other target leaves the decision's target unit as it is.
     *
     * @param record      the decision record
     * @param pool        the unit pool
     * @param generations the generations of the unit slots
     * @param decision    the decision
     */
    static void applyDecision(@NotNull Map<String, ?> record, @NotNull UnitPool pool, @NotNull ScriptUnitGenerations generations,
                              @NotNull SimulationDecision decision) {
        switch (decision) {
            case WeaponDamageDecision damage -> {
                int amount = readInteger(record, "amount", damage.getDamage());

                if (amount >= 0) {
                    damage.setDamage(amount);
                }

                damage.setCancelled(readBoolean(record, "cancelled", damage.isCancelled()));
            }
            case OrderDecision order -> {
                int orderId = readInteger(record, "order", order.getOrderId());

                if (orderId >= 0 && orderId < ScrOrderIds.NONE) {
                    order.setOrderId(orderId);
                }

                order.setTargetUnit(readTargetUnit(record, pool, generations, order.getTargetUnit()));
                order.setPosition(readInteger(record, "targetX", order.getPositionX()), readInteger(record, "targetY", order.getPositionY()));
                order.setCancelled(readBoolean(record, "rejected", order.isCancelled()));
            }
            case TargetAcquisitionDecision target -> target.setTarget(readTargetUnit(record, pool, generations, target.getTarget()));
            default -> {
            }
        }
    }

    /**
     * Puts the main unit of an event or a decision: its slot, generation, captured type and captured owner.
     */
    private static void putMainUnit(@NotNull Map<String, Object> values, @NotNull ScriptUnitGenerations generations, @NotNull SimulationUnit unit) {
        putUnit(values, generations, "unit", unit);
        values.put("unitType", unit.getUnitType());
        values.put("owner", unit.getOwnerIndex());
    }

    /**
     * Puts a captured unit: its slot and the slot's generation when it was captured.
     */
    private static void putUnit(@NotNull Map<String, Object> values, @NotNull ScriptUnitGenerations generations,
                                @NotNull String name, @Nullable SimulationUnit unit) {
        values.put(name, unit == null ? ScriptCoreUtils.NO_ID : unit.getUnit().getIndex());
        values.put(name + GENERATION_SUFFIX, unit == null ? ScriptCoreUtils.NO_ID : generations.getGeneration(unit));
    }

    /**
     * Puts a unit with its slot's current generation.
     */
    private static void putUnit(@NotNull Map<String, Object> values, @NotNull ScriptUnitGenerations generations,
                                @NotNull String name, @Nullable Unit unit) {
        values.put(name, unit == null ? ScriptCoreUtils.NO_ID : unit.getIndex());
        values.put(name + GENERATION_SUFFIX, unit == null ? ScriptCoreUtils.NO_ID : generations.getGeneration(unit.getIndex()));
    }

    /**
     * Reads the target unit of a decision record: the current target while the record names its slot and generation, no unit for
     * {@code -1}, otherwise the live unit the record names.
     */
    private static @Nullable Unit readTargetUnit(@NotNull Map<String, ?> record, @NotNull UnitPool pool, @NotNull ScriptUnitGenerations generations,
                                                 @Nullable Unit current) {
        int currentId = current == null ? ScriptCoreUtils.NO_ID : current.getIndex();
        int id = readInteger(record, "target", currentId);
        int currentGeneration = current == null ? ScriptCoreUtils.NO_ID : generations.getGeneration(currentId);
        int generation = readInteger(record, "target" + GENERATION_SUFFIX, currentGeneration);

        if (id == ScriptCoreUtils.NO_ID) {
            return null;
        }

        if (id == currentId && current != null && generation == generations.getGeneration(currentId)) {
            return current;
        }

        return ScriptUnitCore.isLive(pool, id) && generations.getGeneration(id) == generation ? pool.getUnit(id) : current;
    }

    /**
     * Reads an integer of a decision record.
     *
     * @return the integer, or the fallback if the property is not an integral number inside the 32-bit range
     */
    private static int readInteger(@NotNull Map<String, ?> record, @NotNull String name, int fallback) {
        if (!(record.get(name) instanceof Number number)) {
            return fallback;
        }

        double value = number.doubleValue();

        return ScriptCoreUtils.isInteger(value) ? (int) value : fallback;
    }

    /**
     * Reads a boolean of a decision record.
     *
     * @return the boolean, or the fallback if the property is not a boolean
     */
    private static boolean readBoolean(@NotNull Map<String, ?> record, @NotNull String name, boolean fallback) {
        return record.get(name) instanceof Boolean value ? value : fallback;
    }


    private ScriptSimulationUtils() {
    }
}
