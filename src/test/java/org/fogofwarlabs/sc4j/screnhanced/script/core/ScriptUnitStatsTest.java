package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the stats that a map script gives single units: they change the values of the unit, and last while the pool slot holds the same unit.
 */
final class ScriptUnitStatsTest {
    /**
     * The allocations of a unit slot after which its five-bit generation has the same value again.
     */
    private static final int GENERATION_COUNT = 32;

    private static final int RANGE_BONUS = 96;
    private static final int SPEED_PERCENT = 150;
    private static final int MAXIMUM_HIT_POINTS = 500 << 8;

    private static final int NATIVE_VALUE = 1000;

    /**
     * Creates a game without game data and upgrades whose unit pool has one slot.
     */
    private static @NotNull Game createGame() {
        Game game = TestGameUtils.createGame();

        game.getUnitSystem().initializeUnitPool(1);
        game.getPlayerTable().setPlayerUpgrades(PlayerProgressTestUtils.createPlayerUpgrades(true));

        return game;
    }

    /**
     * Commits the free slot of the unit pool as a unit creation does.
     */
    private static @NotNull Unit allocate(@NotNull UnitPool pool) {
        Unit unit = pool.getUnit(pool.getFirstFreeIndex());

        pool.advanceGeneration(unit);
        pool.commitInitializedUnit(unit);

        return unit;
    }

    private static void setStats(@NotNull ScriptUnitStats stats, @NotNull Unit unit) {
        stats.setWeaponRangeBonus(unit, RANGE_BONUS);
        stats.setSpeedPercent(unit, SPEED_PERCENT);
        stats.setMaximumHitPoints(unit, MAXIMUM_HIT_POINTS);
    }

    private static void assertNativeStats(@NotNull Game game, @NotNull Unit unit) {
        assertValues(game, unit, NATIVE_VALUE, NATIVE_VALUE, NATIVE_VALUE);
    }

    private static void assertValues(@NotNull Game game, @NotNull Unit unit, int weaponRange, int speed, int maximumHitPoints) {
        Assertions.assertEquals(weaponRange, game.applyModifiers(Stat.WEAPON_RANGE, unit, ScrWeaponIds.NONE, NATIVE_VALUE));
        Assertions.assertEquals(speed, game.applyModifiers(Stat.TOP_SPEED, unit, NATIVE_VALUE));
        Assertions.assertEquals(speed, game.applyModifiers(Stat.ACCELERATION, unit, NATIVE_VALUE));
        Assertions.assertEquals(maximumHitPoints, game.applyModifiers(Stat.HIT_POINTS, unit, NATIVE_VALUE));
    }


    @Test
    void unit_in_a_reused_slot_should_have_the_native_stats_when_the_generation_has_the_same_value_again() {
        Game game = createGame();
        UnitPool pool = game.getUnitSystem().requireUnitPool();
        ScriptUnitStats stats = game.getEngineGame().getSystem(ScriptUnitStats.KEY);
        Unit unit = allocate(pool);
        int handle = pool.getHandle(unit.getIndex());

        setStats(stats, unit);

        assertValues(game, unit, NATIVE_VALUE + RANGE_BONUS, NATIVE_VALUE * SPEED_PERCENT / 100, MAXIMUM_HIT_POINTS);

        for (int allocation = 0; allocation < GENERATION_COUNT; allocation++) {
            pool.recycleFinalized(unit.getIndex());

            Assertions.assertSame(unit, allocate(pool));
        }

        Assertions.assertEquals(handle, pool.getHandle(unit.getIndex()));
        assertNativeStats(game, unit);
    }

    @Test
    void free_slot_should_have_the_native_stats() {
        Game game = createGame();
        UnitPool pool = game.getUnitSystem().requireUnitPool();
        ScriptUnitStats stats = game.getEngineGame().getSystem(ScriptUnitStats.KEY);
        Unit unit = allocate(pool);

        setStats(stats, unit);
        pool.recycleFinalized(unit.getIndex());

        assertNativeStats(game, unit);
    }
}
