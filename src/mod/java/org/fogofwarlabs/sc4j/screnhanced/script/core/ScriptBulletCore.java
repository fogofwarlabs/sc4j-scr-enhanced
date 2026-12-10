package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.scr.data.format.dat.WeaponsDat;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.combat.ProjectilePhase;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Defines {@code core.bullet}: the bullets of the bullet table by their entry, from {@code 0} to {@code getCapacity()} minus one.
 * <p>
 * An entry holds a bullet while the bullet is in the active list, from its creation until it is released after dying; {@code getGeneration(id)}
 * tells apart the bullets that one entry holds in turn: every bullet takes the next generation when it joins the active list.
 * {@code getActiveCount()} is the active count of the table and {@code getIds()} lists the active bullets in the order of the active list.
 * Every other function needs an active bullet and throws a {@code RangeError} for another id.
 * <p>
 * Reads of the bullet's fields: {@code getWeapon}, {@code getFlingyType}, {@code getX}, {@code getY}, {@code getPlayer}, {@code getSource}
 * (the unit that fired, {@code -1} once it is gone), {@code getTarget} ({@code -1} for none), {@code getTargetX}, {@code getTargetY} (the
 * center of the hit), {@code getState} ({@code 0} init, {@code 1} move, {@code 2} follow, {@code 3} bounce, {@code 4} damage over time,
 * {@code 5} dying, {@code 6} hit near the target), {@code getRemainingTime}, {@code getRemainingBounces}, {@code getDirection},
 * {@code getSprite} ({@code -1} once its last image ended) and {@code isHeld}.
 * <p>
 * Writes of the fields, as an EUD write stores them, in shared code only: {@code setTarget(id, unit)} ({@code -1} for none; the follow, bounce
 * and hit-near-target states move toward the new target from the next frame and the hit damages it, the move state keeps its move target),
 * {@code setTargetPosition(id, x, y)} (the center of the hit; the move target does not change), {@code setRemainingTime(id, frames)} (a BYTE
 * that the move and damage-over-time states count down) and {@code setHeld(id, held)} (a held bullet runs neither its image script nor its
 * state, {@link ProjectilePhase.Bullet#setHeld}). {@code create(weapon, source, x, y)} runs the bullet creation of the game at a map
 * position for a live unit, which aims the bullet at its order target ({@link ProjectilePhase#create}): the new bullet, or {@code -1} when
 * the game creates none (no free entry, no sprite, an attack the unit cannot make). {@code create(weapon, source, x, y, targetUnit, targetX,
 * targetY, flingy, direction)} gives the inputs the bullet takes from its source otherwise: a target unit, else a target position when
 * {@code targetX} is not {@code -1}, else the source's order target; a flingy type ({@code -1} for the weapon's, registered types included); a
 * start direction from {@code 0} to {@code 255} ({@code -1} for the source's). {@code detonate(id)} ends a bullet as it ends at its target: it
 * starts dying and its Death animation applies the weapon at once; a dying bullet stays as it is. It works in shared code only.
 */
final class ScriptBulletCore {
    /**
     * The largest remaining time of a bullet, a BYTE.
     */
    private static final int MAXIMUM_REMAINING_TIME = 0xFF;
    /**
     * The largest direction of a bullet, a BYTE.
     */
    private static final int MAXIMUM_DIRECTION = 0xFF;

    private static final int TARGET_UNIT_ARGUMENT = 4;
    private static final int TARGET_X_ARGUMENT = 5;
    private static final int TARGET_Y_ARGUMENT = 6;
    private static final int FLINGY_ARGUMENT = 7;
    private static final int DIRECTION_ARGUMENT = 8;


    /**
     * Reads a {@code weapons.dat} entry argument.
     *
     * @param call  the call
     * @param index the argument index
     * @return the weapon
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument is not a {@code weapons.dat} entry
     */
    static int readWeapon(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("weapon type", call.getInt(index), WeaponsDat.WEAPON_COUNT);
    }


    private final @NotNull ScriptGame scriptGame;
    private final @NotNull ScriptUnitCore unitCore;
    private final @NotNull ScriptSpriteCore spriteCore;

    /**
     * Creates a {@link ScriptBulletCore} instance.
     *
     * @param scriptGame the game binding
     * @param unitCore   the unit functions, which read unit arguments
     * @param spriteCore the sprite functions, which give the ids of sprites
     */
    ScriptBulletCore(@NotNull ScriptGame scriptGame, @NotNull ScriptUnitCore unitCore, @NotNull ScriptSpriteCore spriteCore) {
        this.scriptGame = scriptGame;
        this.unitCore   = unitCore;
        this.spriteCore = spriteCore;
    }

    /**
     * Defines the functions of {@code core.bullet}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getCapacity", 0, call -> (double) this.getBullets().getCapacity());
        namespace.define("getActiveCount", 0, call -> (double) this.getBullets().getActiveCount());
        namespace.define("getIds", 0, call -> {
            ProjectilePhase.Context bullets = this.getBullets();
            List<Integer> ids = new ArrayList<>();

            for (int id = bullets.getFirstActive(); id >= 0; id = bullets.getNext(id)) {
                ids.add(id);
            }

            return ids;
        });
        namespace.define("exists", 1, call -> {
            int id = call.getInt(0);
            ProjectilePhase.Context bullets = this.getBullets();

            return id >= 0 && id < bullets.getCapacity() && bullets.getBullet(id).isActive();
        });
        namespace.define("getGeneration", 1, call -> {
            ProjectilePhase.Context bullets = this.getBullets();
            int id = ScriptCoreUtils.requireId("bullet entry", call.getInt(0), bullets.getCapacity());

            return (double) bullets.getBullet(id).getGeneration();
        });

        this.defineRead(namespace, "getWeapon", ProjectilePhase.Bullet::getWeapon);
        this.defineRead(namespace, "getFlingyType", ProjectilePhase.Bullet::getFlingyType);
        this.defineRead(namespace, "getX", ProjectilePhase.Bullet::getPositionX);
        this.defineRead(namespace, "getY", ProjectilePhase.Bullet::getPositionY);
        this.defineRead(namespace, "getPlayer", ProjectilePhase.Bullet::getOwner);
        this.defineRead(namespace, "getSource", bullet -> this.toUnitId(bullet.getSourceUnit()));
        this.defineRead(namespace, "getTarget", bullet -> this.toUnitId(bullet.getTargetUnit()));
        this.defineRead(namespace, "getTargetX", ProjectilePhase.Bullet::getTargetX);
        this.defineRead(namespace, "getTargetY", ProjectilePhase.Bullet::getTargetY);
        this.defineRead(namespace, "getState", ProjectilePhase.Bullet::getState);
        this.defineRead(namespace, "getRemainingTime", ProjectilePhase.Bullet::getRemainingTime);
        this.defineRead(namespace, "getRemainingBounces", ProjectilePhase.Bullet::getRemainingBounces);
        this.defineRead(namespace, "getDirection", ProjectilePhase.Bullet::getHeading);
        this.defineRead(namespace, "getSprite", bullet -> this.spriteCore.toSpriteId(bullet.getSprite()));
        namespace.define("isHeld", 1, call -> this.readBullet(call, 0).isHeld());

        this.defineWrites(namespace);
    }

    private void defineWrites(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("setTarget", 2, call -> {
            this.scriptGame.checkWritable();

            ProjectilePhase.Bullet bullet = this.readBullet(call, 0);
            Unit target = call.getInt(1) == ScriptCoreUtils.NO_ID ? null : this.unitCore.readUnit(call, 1);

            bullet.setTargetUnit(target);

            return null;
        });
        namespace.define("setTargetPosition", 3, call -> {
            this.scriptGame.checkWritable();

            ProjectilePhase.Bullet bullet = this.readBullet(call, 0);
            int x = this.readMapX(call, 1);
            int y = this.readMapY(call, 2);

            bullet.setTargetPosition(x, y);

            return null;
        });
        namespace.define("setRemainingTime", 2, call -> {
            this.scriptGame.checkWritable();

            ProjectilePhase.Bullet bullet = this.readBullet(call, 0);
            int frames = ScriptCoreUtils.requireId("remaining time", call.getInt(1), MAXIMUM_REMAINING_TIME + 1);

            bullet.setRemainingTime(frames);

            return null;
        });
        namespace.define("setHeld", 2, call -> {
            this.scriptGame.checkWritable();

            ProjectilePhase.Bullet bullet = this.readBullet(call, 0);
            boolean held = call.getBoolean(1);

            bullet.setHeld(held);

            return null;
        });
        namespace.define("create", 4, call -> {
            this.scriptGame.checkWritable();

            int weapon = readWeapon(call, 0);
            Unit source = this.unitCore.readUnit(call, 1);
            int x = this.readMapX(call, 2);
            int y = this.readMapY(call, 3);
            Game game = this.scriptGame.getGame();
            ProjectilePhase.Bullet bullet;

            if (call.getArgumentCount() <= TARGET_UNIT_ARGUMENT) {
                bullet = game.getProjectilePhase().create(source, weapon, x, y, this.scriptGame.getInstructionLimit());
            } else {
                bullet = this.createAimed(call, source, weapon, x, y);
            }

            return (double) (bullet == null ? ScriptCoreUtils.NO_ID : bullet.getPoolIndex());
        });
        namespace.define("detonate", 1, call -> {
            this.scriptGame.checkWritable();

            ProjectilePhase.Bullet bullet = this.readBullet(call, 0);

            if (bullet.getSprite() != null) {
                this.scriptGame.getGame().getProjectilePhase().detonate(bullet, this.scriptGame.getInstructionLimit());
            }

            return null;
        });
    }

    /**
     * Creates a bullet with the target, flingy type and direction arguments.
     *
     * @throws ScriptException     if an argument is not an integer
     * @throws ScriptCoreException if an argument is outside its range
     */
    private ProjectilePhase.@Nullable Bullet createAimed(@NotNull ScriptCall call, @NotNull Unit source, int weapon, int x, int y) throws ScriptException {
        Unit targetUnit = call.getInt(TARGET_UNIT_ARGUMENT) == ScriptCoreUtils.NO_ID ? null : this.unitCore.readUnit(call, TARGET_UNIT_ARGUMENT);
        boolean position = call.getInt(TARGET_X_ARGUMENT) != ScriptCoreUtils.NO_ID;
        int targetX = position ? this.readMapX(call, TARGET_X_ARGUMENT) : (short) source.getOrderTargetX();
        int targetY = position ? this.readMapY(call, TARGET_Y_ARGUMENT) : (short) source.getOrderTargetY();
        int flingy = call.getInt(FLINGY_ARGUMENT);
        int direction = call.getInt(DIRECTION_ARGUMENT);

        if (targetUnit == null && !position) {
            targetUnit = source.getOrderTargetUnit();
        }

        if (flingy != ScriptCoreUtils.NO_ID) {
            ScriptCoreUtils.requireId("flingy type", flingy, this.scriptGame.getContentCore().getFlingyTypeCount());
        }

        if (direction != ScriptCoreUtils.NO_ID) {
            ScriptCoreUtils.requireId("direction", direction, MAXIMUM_DIRECTION + 1);
        }

        return this.scriptGame.getGame().getProjectilePhase().create(source, weapon, x, y, targetUnit, targetX, targetY,
                                                                     flingy == ScriptCoreUtils.NO_ID ? ProjectilePhase.WEAPON_FLINGY : flingy,
                                                                     direction == ScriptCoreUtils.NO_ID ? source.getHeading() : direction,
                                                                     this.scriptGame.getInstructionLimit());
    }

    /**
     * Reads a bullet argument.
     *
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument names no active bullet
     */
    private @NotNull ProjectilePhase.Bullet readBullet(@NotNull ScriptCall call, int index) throws ScriptException {
        int id = call.getInt(index);
        ProjectilePhase.Context bullets = this.getBullets();

        if (id < 0 || id >= bullets.getCapacity() || !bullets.getBullet(id).isActive()) {
            throw ScriptCoreException.newRangeError("The bullet {0} does not exist.", id);
        }

        return bullets.getBullet(id);
    }

    private void defineRead(@NotNull ScriptCoreNamespace namespace, @NotNull String name, @NotNull ToIntFunction<ProjectilePhase.Bullet> read) {
        namespace.define(name, 1, call -> (double) read.applyAsInt(this.readBullet(call, 0)));
    }

    private int readMapX(@NotNull ScriptCall call, int index) throws ScriptException {
        int width = this.scriptGame.getGame().getMap().getWidth() * TerrainTileset.TILE_SIZE;

        return ScriptCoreUtils.requireId("x", call.getInt(index), width);
    }

    private int readMapY(@NotNull ScriptCall call, int index) throws ScriptException {
        int height = this.scriptGame.getGame().getMap().getHeight() * TerrainTileset.TILE_SIZE;

        return ScriptCoreUtils.requireId("y", call.getInt(index), height);
    }

    private int toUnitId(@Nullable Unit unit) {
        UnitPool pool = this.scriptGame.getUnitPool();

        return unit != null && ScriptUnitCore.isLive(pool, unit.getIndex()) ? unit.getIndex() : ScriptCoreUtils.NO_ID;
    }

    private @NotNull ProjectilePhase.Context getBullets() {
        return this.scriptGame.getGame().requireFrame().getProjectiles();
    }
}
