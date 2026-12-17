package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.sprite.*;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptExecutor;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.visibility.SpriteVisibility;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Defines {@code core.sprite} and {@code core.image}: the sprites of the sprite pool and the images of the image pool, by their slot from
 * {@code 0} to {@code getCapacity()} minus one.
 * <p>
 * A slot holds a sprite or an image while it is allocated; {@code getGeneration(id)} tells apart the sprites, or the images, that one slot
 * holds in turn: every allocation advances the generation of its slot, so a sprite or an image is its slot and generation, and generations of
 * different slots are not related. {@code getIds()} lists the allocated sprites in slot order. Every other function needs an allocated slot
 * and throws a {@code RangeError} for another id. The pools also hold the sprites and images of the buildings the local player remembers in
 * the fog of war, so the slots and generations can differ from machine to machine in a network game: shared code may show them but should not let
 * them decide the game.
 * <p>
 * {@code core.sprite}: {@code getType} (the {@code sprites.dat} entry), {@code getX}, {@code getY}, {@code getOwner}, {@code getElevation},
 * {@code getFlags}, {@code getVisibilityFlags} (the players that see the sprite, one bit per player), {@code getImages(id)} (the images of the
 * image pool in the order of the sprite's list, from the image drawn on top; the local selection circles and health bars are no images of the
 * pool) and {@code getMainImage(id)} ({@code -1} for none). {@code createEffect(spriteType, x, y, owner, elevation)} creates a sprite that lives
 * as long as its iscripts run, as the game creates the sprite of a spell or of dust ({@code IscriptExecutor.createSpriteEffect}), then
 * sets its elevation and its visibility from the tile below it, as every native caller does; it returns the sprite or {@code -1} when the pools
 * are full. It works in shared code only. {@code remove(id)} removes the sprite of a sprite effect as the game retires a sprite: its images go
 * back to the image pool first, then the sprite to the sprite pool and its sprite effect to the effect pool. It returns {@code false} for a
 * sprite of no sprite effect, as a sprite of a unit or a bullet, and works in shared code only. {@code playAnimation(id, animation)} requests an
 * iscript animation ({@code 1} Death to {@code 27} Enable) on every image of the sprite of a sprite effect, as the game requests one; Init
 * throws a {@code RangeError}, the sprite of a unit or a bullet a {@code TypeError}. It works in shared code only. The sprite types of
 * {@code createEffect} include the types the script registered ({@code core.spriteType.create}).
 * <p>
 * {@code core.image}: {@code getType} (the {@code images.dat} entry), {@code getSprite} ({@code -1} for none), {@code getFrame} (the image
 * frame it draws), {@code getDirection} (the frame offset of the direction inside the frame group), {@code getDrawFunction}, {@code getFlags},
 * {@code getOffsetX} and {@code getOffsetY}.
 */
final class ScriptSpriteCore {
    /**
     * The largest elevation level of a sprite, a BYTE.
     */
    private static final int MAXIMUM_ELEVATION = 0xFF;
    /**
     * The animations of an iscript header, Init through Enable.
     */
    private static final int ANIMATION_COUNT = 28;

    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptSpriteCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptSpriteCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.sprite}.
     *
     * @param namespace the namespace
     */
    void defineSprites(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getCapacity", 0, call -> (double) this.getSpritePool().getCapacity());
        namespace.define("getIds", 0, call -> {
            SpritePool pool = this.getSpritePool();
            List<Integer> ids = new ArrayList<>();

            for (int id = 0; id < pool.getCapacity(); id++) {
                if (pool.isAllocated(id)) {
                    ids.add(id);
                }
            }

            return ids;
        });
        namespace.define("exists", 1, call -> {
            int id = call.getInt(0);
            SpritePool pool = this.getSpritePool();

            return id >= 0 && id < pool.getCapacity() && pool.isAllocated(id);
        });
        namespace.define("getGeneration", 1, call -> {
            SpritePool pool = this.getSpritePool();
            int id = ScriptCoreUtils.requireId("sprite slot", call.getInt(0), pool.getCapacity());

            return (double) pool.getGeneration(id);
        });

        this.defineSpriteRead(namespace, "getType", Sprite::getSpriteTypeId);
        this.defineSpriteRead(namespace, "getX", Sprite::getX);
        this.defineSpriteRead(namespace, "getY", Sprite::getY);
        this.defineSpriteRead(namespace, "getOwner", Sprite::getOwner);
        this.defineSpriteRead(namespace, "getElevation", Sprite::getElevationLevel);
        this.defineSpriteRead(namespace, "getFlags", Sprite::getFlags);
        this.defineSpriteRead(namespace, "getVisibilityFlags", Sprite::getVisibilityFlags);
        this.defineSpriteRead(namespace, "getMainImage", sprite -> this.toImageId(sprite.getMainImage()));
        namespace.define("getImages", 1, call -> {
            Sprite sprite = this.readSprite(call, 0);
            SpriteImagePool pool = this.getImagePool();
            List<Integer> ids = new ArrayList<>();

            for (SpriteImage image : sprite.getImages()) {
                if (image.getPool() == pool) {
                    ids.add(image.getIndex());
                }
            }

            return ids;
        });
        namespace.define("createEffect", 5, call -> {
            this.scriptGame.checkWritable();

            Game game = this.scriptGame.getGame();
            int spriteType = ScriptCoreUtils.requireId("sprite type", call.getInt(0), this.scriptGame.getContentCore().getSpriteTypeCount());
            int x = ScriptCoreUtils.requireId("x", call.getInt(1), game.getMap().getWidth() * TerrainTileset.TILE_SIZE);
            int y = ScriptCoreUtils.requireId("y", call.getInt(2), game.getMap().getHeight() * TerrainTileset.TILE_SIZE);
            int owner = ScriptCoreUtils.requireId("player", call.getInt(3), PlayerTable.PLAYER_SLOTS);
            int elevation = ScriptCoreUtils.requireId("elevation", call.getInt(4), MAXIMUM_ELEVATION + 1);
            SpriteEffect effect = game.getIscriptExecutor().createSpriteEffect(spriteType, x, y, owner, this.scriptGame.getInstructionLimit());

            if (effect == null) {
                return (double) ScriptCoreUtils.NO_ID;
            }

            Sprite sprite = effect.getSprite();

            sprite.setElevationLevel(elevation);
            SpriteVisibility.updatePositionTile(sprite, game.getMap(), game.getLocalVision().getComparisonMask());

            return (double) sprite.getPoolIndex();
        });
        namespace.define("remove", 1, call -> {
            this.scriptGame.checkWritable();

            return this.removeEffect(this.readSprite(call, 0));
        });
        namespace.define("playAnimation", 2, call -> {
            this.scriptGame.checkWritable();

            Sprite sprite = this.readSprite(call, 0);
            int animation = ScriptCoreUtils.requireId("animation", call.getInt(1), ANIMATION_COUNT);

            if (animation == IscriptExecutor.ANIMATION_INIT) {
                throw ScriptCoreException.newRangeError("A sprite plays Init only when it is created.");
            }

            if (this.findEffect(sprite) == null) {
                throw ScriptCoreException.newTypeError("The sprite {0} belongs to no effect: a unit or a bullet plays its own animations.",
                                                       sprite.getPoolIndex());
            }

            Game game = this.scriptGame.getGame();

            game.getIscriptExecutor().runSpriteAnimation(sprite, null, animation, 0, this.scriptGame.getInstructionLimit());

            return null;
        });
    }

    /**
     * Finds the sprite effect of a sprite, the startup sprite effect left out.
     *
     * @param sprite the sprite
     * @return the sprite effect, or {@code null} if the sprite belongs to none
     */
    private @Nullable SpriteEffect findEffect(@NotNull Sprite sprite) {
        SpriteSystem system = this.scriptGame.getGame().getSpriteSystem();
        SpriteEffectPool effects = system.getSpriteEffectPool();

        if (effects == null) {
            return null;
        }

        for (int index = effects.getFirstActiveIndex(); index >= 0; index = effects.getNextIndex(index)) {
            SpriteEffect effect = effects.getSpriteEffect(index);

            if (effect.getSpriteOrNull() == sprite && effect != system.getStartupSpriteEffect()) {
                return effect;
            }
        }

        return null;
    }

    /**
     * Removes the sprite of a sprite effect: its images, then the sprite, then the sprite effect; the startup sprite effect stays.
     *
     * @param sprite the sprite
     * @return {@code true} if the sprite belonged to an active sprite effect, {@code false} otherwise
     * @throws IllegalStateException if the sprite cannot leave its sprite row
     */
    private boolean removeEffect(@NotNull Sprite sprite) {
        Game game = this.scriptGame.getGame();
        SpriteSystem system = game.getSpriteSystem();
        SpriteEffect effect = this.findEffect(sprite);
        SpriteEffectPool effects = system.getSpriteEffectPool();

        if (effect == null || effects == null) {
            return false;
        }

        for (SpriteImage image : sprite.getImages()) {
            system.requireImagePool().recycle(image);
        }

        sprite.clearImages();

        if (!system.requireSpritePool().recycleEmptySprite(sprite, game.getMap().getHeight())) {
            throw Exceptions.newIllegalStateException("The sprite {0} could not leave its sprite row.", sprite.getPoolIndex());
        }

        effects.recycle(effect);

        return true;
    }

    /**
     * Defines the functions of {@code core.image}.
     *
     * @param namespace the namespace
     */
    void defineImages(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("getCapacity", 0, call -> (double) this.getImagePool().getCapacity());
        namespace.define("exists", 1, call -> {
            int id = call.getInt(0);
            SpriteImagePool pool = this.getImagePool();

            return id >= 0 && id < pool.getCapacity() && pool.isAllocated(id);
        });
        namespace.define("getGeneration", 1, call -> {
            SpriteImagePool pool = this.getImagePool();
            int id = ScriptCoreUtils.requireId("image slot", call.getInt(0), pool.getCapacity());

            return (double) pool.getGeneration(id);
        });

        this.defineImageRead(namespace, "getType", SpriteImage::getImageTypeId);
        this.defineImageRead(namespace, "getSprite", image -> {
            Sprite sprite = image.getSprite();

            return sprite == null ? ScriptCoreUtils.NO_ID : sprite.getPoolIndex();
        });
        this.defineImageRead(namespace, "getFrame", SpriteImage::getDrawnFrameIndex);
        this.defineImageRead(namespace, "getDirection", SpriteImage::getFrameIndexOffset);
        this.defineImageRead(namespace, "getDrawFunction", SpriteImage::getModifier);
        this.defineImageRead(namespace, "getFlags", SpriteImage::getFlags);
        this.defineImageRead(namespace, "getOffsetX", SpriteImage::getOffsetX);
        this.defineImageRead(namespace, "getOffsetY", SpriteImage::getOffsetY);
    }

    /**
     * Reads a sprite argument.
     *
     * @param call  the call
     * @param index the argument index
     * @return the allocated sprite the argument names
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument names no allocated sprite
     */
    @NotNull Sprite readSprite(@NotNull ScriptCall call, int index) throws ScriptException {
        int id = call.getInt(index);
        SpritePool pool = this.getSpritePool();

        if (id < 0 || id >= pool.getCapacity() || !pool.isAllocated(id)) {
            throw ScriptCoreException.newRangeError("The sprite {0} does not exist.", id);
        }

        return pool.getSprite(id);
    }

    /**
     * Reads an image argument.
     *
     * @param call  the call
     * @param index the argument index
     * @return the allocated image of the image pool the argument names
     * @throws ScriptException     if the argument is not an integer
     * @throws ScriptCoreException if the argument names no allocated image
     */
    @NotNull SpriteImage readImage(@NotNull ScriptCall call, int index) throws ScriptException {
        int id = call.getInt(index);
        SpriteImagePool pool = this.getImagePool();

        if (id < 0 || id >= pool.getCapacity() || !pool.isAllocated(id)) {
            throw ScriptCoreException.newRangeError("The image {0} does not exist.", id);
        }

        return pool.getImage(id);
    }

    /**
     * @param sprite a sprite, or {@code null}
     * @return the slot of the sprite while it is allocated, or {@code -1} for none
     */
    int toSpriteId(@Nullable Sprite sprite) {
        if (sprite == null) {
            return ScriptCoreUtils.NO_ID;
        }

        SpritePool pool = this.getSpritePool();
        int id = sprite.getPoolIndex();

        return id >= 0 && id < pool.getCapacity() && pool.getSprite(id) == sprite && pool.isAllocated(id) ? id : ScriptCoreUtils.NO_ID;
    }

    private int toImageId(@Nullable SpriteImage image) {
        return image == null || image.getPool() != this.getImagePool() ? ScriptCoreUtils.NO_ID : image.getIndex();
    }

    private void defineSpriteRead(@NotNull ScriptCoreNamespace namespace, @NotNull String name, @NotNull ToIntFunction<Sprite> read) {
        namespace.define(name, 1, call -> (double) read.applyAsInt(this.readSprite(call, 0)));
    }

    private void defineImageRead(@NotNull ScriptCoreNamespace namespace, @NotNull String name, @NotNull ToIntFunction<SpriteImage> read) {
        namespace.define(name, 1, call -> (double) read.applyAsInt(this.readImage(call, 0)));
    }

    private @NotNull SpritePool getSpritePool() {
        return this.scriptGame.getGame().getSpriteSystem().requireSpritePool();
    }

    private @NotNull SpriteImagePool getImagePool() {
        return this.scriptGame.getGame().getSpriteSystem().requireImagePool();
    }
}
