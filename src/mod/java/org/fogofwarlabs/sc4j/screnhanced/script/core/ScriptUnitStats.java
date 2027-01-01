package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * The stats a game's script gives single units ({@code core.unit}): a weapon range bonus added to the maximum range of the unit's weapons, a speed
 * percentage of its movement speeds and acceleration, and its maximum hit points. The simulation reads them through the stat modifiers that
 * {@link #extendDefinition} adds for {@link Stat#WEAPON_RANGE}, {@link Stat#TOP_SPEED}, {@link Stat#ACCELERATION} and {@link Stat#HIT_POINTS}; the
 * reads do not allocate.
 * <p>
 * The stats are columns of the unit pool ({@link #declareColumns}): the pool sets them to the native stats when it commits a new unit, and the
 * engine writes them to the state hash and to the game snapshot. A dying unit, whose slot is retired, keeps its stats. A unit whose slot is neither
 * allocated nor retired, which includes a unit under initialization, has the native stats. The stats are written in shared code only. A saved game
 * holds them in the save form of the script ({@link #writeSaveForm}).
 */
final class ScriptUnitStats implements GameSystem {
    /**
     * The key of the system, whose instance holds the stats of its game.
     */
    static final @NotNull SystemKey<ScriptUnitStats> KEY = SystemKey.of("scr-enhanced.unit-stats", ScriptUnitStats.class);

    /**
     * The speed percentage of a unit without one: the native speeds.
     */
    static final int NATIVE_SPEED_PERCENT = 100;

    /**
     * The maximum hit points of a unit without its own: those of its type.
     */
    static final int TYPE_MAXIMUM_HIT_POINTS = 0;

    private static final @NotNull ColumnKey<IntColumn> WEAPON_RANGE_BONUS = ColumnKey.ofInt("scr-enhanced.weapon-range-bonus", 0,
                                                                                            ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> SPEED_PERCENT = ColumnKey.ofInt("scr-enhanced.speed-percent", NATIVE_SPEED_PERCENT,
                                                                                       ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MAXIMUM_HIT_POINTS = ColumnKey.ofInt("scr-enhanced.maximum-hit-points",
                                                                                            TYPE_MAXIMUM_HIT_POINTS, ColumnReset.ON_ALLOCATE);

    /**
     * Adds the system of the stats to the games of a definition, and the modifiers that apply the stats after the native rules of the values. A
     * modifier keeps the value of a query without a unit.
     *
     * @param definition the open definition builder
     */
    static void extendDefinition(GameDefinition.@NotNull Builder definition) {
        ContentRegistry content = definition.getContent();

        definition.useSystem(KEY, context -> new ScriptUnitStats());

        content.addModifier(Stat.WEAPON_RANGE, ScriptUnitStats::modifyWeaponRange);
        content.addModifier(Stat.TOP_SPEED, ScriptUnitStats::modifySpeed);
        content.addModifier(Stat.ACCELERATION, ScriptUnitStats::modifySpeed);
        content.addModifier(Stat.HIT_POINTS, ScriptUnitStats::modifyMaximumHitPoints);
    }

    /**
     * Adds the unit's weapon range bonus to the maximum range of one of its weapons.
     *
     * @param query the query of the value
     * @param value the range in pixels
     * @return the range in pixels
     */
    private static int modifyWeaponRange(@NotNull StatQuery<WeaponType> query, int value) {
        org.fogofwarlabs.sc4j.engine.entity.Unit unit = query.findUnit();

        return unit != null ? value + getStats(query).getWeaponRangeBonus(unit) : value;
    }

    /**
     * Applies the unit's speed percentage to a movement speed or the acceleration, rounded toward zero.
     *
     * @param query the query of the value
     * @param value the speed in {@code 1/256} pixels per frame, or the acceleration
     * @return the speed or the acceleration
     */
    private static int modifySpeed(@NotNull StatQuery<UnitType> query, int value) {
        org.fogofwarlabs.sc4j.engine.entity.Unit unit = query.findUnit();

        if (unit == null) {
            return value;
        }

        int percent = getStats(query).getSpeedPercent(unit);

        return percent != NATIVE_SPEED_PERCENT ? (int) ((long) value * percent / NATIVE_SPEED_PERCENT) : value;
    }

    /**
     * Replaces the maximum hit points of the unit's type with the unit's own.
     *
     * @param query the query of the value
     * @param value the maximum hit points of the unit's type with eight fractional bits
     * @return the maximum hit points with eight fractional bits
     */
    private static int modifyMaximumHitPoints(@NotNull StatQuery<UnitType> query, int value) {
        org.fogofwarlabs.sc4j.engine.entity.Unit unit = query.findUnit();

        if (unit == null) {
            return value;
        }

        int ownHitPoints = getStats(query).getMaximumHitPoints(unit);

        return ownHitPoints != TYPE_MAXIMUM_HIT_POINTS ? ownHitPoints : value;
    }

    /**
     * Returns the stats of the game of a query.
     *
     * @param query the query
     * @return the stats
     */
    private static @NotNull ScriptUnitStats getStats(@NotNull StatQuery<?> query) {
        return query.getGame().getSystem(KEY);
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The unit stats are not attached.");
        }

        return value;
    }


    private @Nullable EntityPool<?> pool;

    private @Nullable IntColumn weaponRangeBonuses;
    private @Nullable IntColumn speedPercents;
    private @Nullable IntColumn maximumHitPoints;

    /**
     * Creates a {@link ScriptUnitStats} instance that is not attached.
     */
    private ScriptUnitStats() {
        this.pool = null;

        this.weaponRangeBonuses = null;
        this.speedPercents      = null;
        this.maximumHitPoints   = null;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of the stats.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, WEAPON_RANGE_BONUS);
        registrar.addColumn(Unit.KIND, SPEED_PERCENT);
        registrar.addColumn(Unit.KIND, MAXIMUM_HIT_POINTS);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Resolves the unit pool and the columns of the stats.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.pool = game.getPool(Unit.KIND);

        this.weaponRangeBonuses = this.pool.getColumn(WEAPON_RANGE_BONUS);
        this.speedPercents      = this.pool.getColumn(SPEED_PERCENT);
        this.maximumHitPoints   = this.pool.getColumn(MAXIMUM_HIT_POINTS);
    }


    /**
     * Checks whether the columns hold the stats of a unit: its slot is allocated, or retired while the unit dies.
     */
    private boolean hasStats(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        EntityPool<?> pool = requireAttached(this.pool);

        return pool.isAllocated(unit.getIndex()) || pool.isRetired(unit.getIndex());
    }

    /**
     * @param unit the unit
     * @return the range in pixels added to the maximum range of the unit's weapons, {@code 0} without a bonus
     */
    int getWeaponRangeBonus(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.hasStats(unit) ? requireAttached(this.weaponRangeBonuses).get(unit.getIndex()) : 0;
    }

    /**
     * Sets the range in pixels added to the maximum range of the unit's weapons.
     *
     * @param unit  a live unit
     * @param bonus the bonus in pixels, negative to shorten the range
     */
    void setWeaponRangeBonus(@NotNull Unit unit, int bonus) {
        requireAttached(this.weaponRangeBonuses).set(unit.getIndex(), bonus);
    }

    /**
     * @param unit the unit
     * @return the percentage of the unit's movement speeds and acceleration, {@link #NATIVE_SPEED_PERCENT} for the native ones
     */
    int getSpeedPercent(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.hasStats(unit) ? requireAttached(this.speedPercents).get(unit.getIndex()) : NATIVE_SPEED_PERCENT;
    }

    /**
     * Sets the percentage of the unit's movement speeds and acceleration.
     *
     * @param unit    a live unit
     * @param percent the percentage, at least {@code 0}
     */
    void setSpeedPercent(@NotNull Unit unit, int percent) {
        requireAttached(this.speedPercents).set(unit.getIndex(), percent);
    }

    /**
     * @param unit the unit
     * @return the unit's own maximum hit points with eight fractional bits, {@link #TYPE_MAXIMUM_HIT_POINTS} for those of its type
     */
    int getMaximumHitPoints(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.hasStats(unit) ? requireAttached(this.maximumHitPoints).get(unit.getIndex()) : TYPE_MAXIMUM_HIT_POINTS;
    }

    /**
     * Sets the unit's own maximum hit points.
     *
     * @param unit             a live unit
     * @param maximumHitPoints the maximum hit points with eight fractional bits, at least {@code 1}, or {@link #TYPE_MAXIMUM_HIT_POINTS}
     */
    void setMaximumHitPoints(@NotNull Unit unit, int maximumHitPoints) {
        requireAttached(this.maximumHitPoints).set(unit.getIndex(), maximumHitPoints);
    }


    /**
     * Writes the stats of every slot for a saved game, whose native layout does not hold the columns.
     *
     * @param writer the writer of the state
     */
    void writeSaveForm(@NotNull StateSnapshotWriter writer) {
        requireAttached(this.weaponRangeBonuses).writeSnapshot(writer);
        requireAttached(this.speedPercents).writeSnapshot(writer);
        requireAttached(this.maximumHitPoints).writeSnapshot(writer);
    }

    /**
     * Reads the stats of every slot back from a saved game ({@link #writeSaveForm}), after its units were loaded, replacing the current ones.
     *
     * @param reader the reader of the state
     * @throws IOException if the state ends early or holds another number of slots
     */
    void readSaveForm(@NotNull StateSnapshotReader reader) throws IOException {
        requireAttached(this.weaponRangeBonuses).readSnapshot(reader);
        requireAttached(this.speedPercents).readSnapshot(reader);
        requireAttached(this.maximumHitPoints).readSnapshot(reader);
    }
}
