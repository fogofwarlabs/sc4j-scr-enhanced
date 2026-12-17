package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.sprite.SelectionImages;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImagePool;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Numbers the objects that the state of graphics replacements in a saved game refers to: each object takes the next number when it is first
 * written, and that first use also writes its recipe, by which a read in another process creates or finds an equal object; a later use writes
 * the number only. The recipes are:
 * <ul>
 * <li>the hidden graphics ({@link ImageGraphics#HIDDEN});</li>
 * <li>an object of the graphics log ({@link Log}), such as a picture, a sheet or the graphics of sheet frames, by its log index;</li>
 * <li>graphics of a GRP and anims ({@link ImageGraphics#of}), by the log indices of the parts;</li>
 * <li>a unit by its pool index, an image of the game's image pools by its pool and pool index, and one of those image pools;</li>
 * <li>a byte array by its bytes.</li>
 * </ul>
 * Each capture and each restore uses an instance of its own. The instance is not thread-safe.
 */
public final class SavedReferences implements ReplacementReferences {
    /**
     * The number of no object.
     */
    private static final int NONE = -1;

    /**
     * The recipes a first use writes, each followed by its values.
     */
    private static final int HIDDEN_RECIPE = 0;
    private static final int LOGGED_RECIPE = 1;
    private static final int PARTS_RECIPE = 2;
    private static final int UNIT_RECIPE = 3;
    private static final int IMAGE_RECIPE = 4;
    private static final int IMAGE_POOL_RECIPE = 5;
    private static final int BYTES_RECIPE = 6;

    /**
     * The image pools of the game an image may belong to, by the index the recipes write.
     */
    private static final int MAIN_IMAGE_POOL = 0;
    private static final int CIRCLE_IMAGE_POOL = 1;
    private static final int HEALTH_BAR_IMAGE_POOL = 2;

    /**
     * Finds the objects of the graphics log of a game, which a restore rebuilds before the references are read.
     */
    public interface Log {
        /**
         * Finds the log index of an object.
         *
         * @param object the object
         * @return the log index, or {@code -1} if the log does not hold the object
         */
        int findLogIndex(@NotNull Object object);

        /**
         * Finds the object of a log index.
         *
         * @param logIndex the log index
         * @return the object, or {@code null} if the log has no such index
         */
        @Nullable Object findLogged(int logIndex);

        /**
         * Finds the object of a log index that must be of a type.
         *
         * @param <T>      the type of the object
         * @param logIndex the log index
         * @param type     the class of the object
         * @return the object
         * @throws IOException if the log has no object of the type at the index
         */
        default <T> @NotNull T requireLogged(int logIndex, @NotNull Class<T> type) throws IOException {
            Object object = this.findLogged(logIndex);

            if (!type.isInstance(object)) {
                throw Exceptions.newIOException("The saved game refers to the graphics log entry {0}, which is no {1}.",
                                                logIndex, type.getSimpleName());
            }

            return type.cast(object);
        }
    }

    private final @NotNull Game game;
    private final @NotNull Log log;

    private final @NotNull List<Object> objects;
    private final @NotNull Map<Object, Integer> numbers;

    /**
     * Creates a {@link SavedReferences} instance without numbered objects.
     *
     * @param game the game whose units and images the references name
     * @param log  the graphics log of the game
     */
    public SavedReferences(@NotNull Game game, @NotNull Log log) {
        this.game = game;
        this.log  = log;

        this.objects = new ArrayList<>();
        this.numbers = new IdentityHashMap<>();
    }

    /**
     * Writes the reference of an object.
     * <p>
     * Writes the number of the object; the first use of an object also writes its recipe.
     *
     * @param writer the writer of the state
     * @param object the object, or {@code null} for none
     * @throws IllegalStateException if the object has no recipe
     */
    @Override
    public void write(@NotNull StateSnapshotWriter writer, @Nullable Object object) {
        if (object == null) {
            writer.writeInt(NONE);

            return;
        }

        Integer number = this.numbers.get(object);

        if (number != null) {
            writer.writeInt(number);

            return;
        }

        int newNumber = this.objects.size();

        this.objects.add(object);
        this.numbers.put(object, newNumber);

        writer.writeInt(newNumber);
        this.writeRecipe(writer, object);
    }

    /**
     * Reads the reference of an object and returns the object.
     * <p>
     * Reads the number of the object; the first use of a number also reads its recipe and creates or finds the object.
     *
     * @param <T>    the type of the object
     * @param reader the reader of the state
     * @param type   the class of the object
     * @return the object, or {@code null} for none
     * @throws IOException if the state ends early, a recipe does not fit the game, or the number names no object of the type
     */
    @Override
    public <T> @Nullable T read(@NotNull StateSnapshotReader reader, @NotNull Class<T> type) throws IOException {
        int number = reader.readInt();

        if (number == NONE) {
            return null;
        }

        Object object;

        if (number == this.objects.size()) {
            object = this.readRecipe(reader);

            this.objects.add(object);
        } else {
            object = number >= 0 && number < this.objects.size() ? this.objects.get(number) : null;
        }

        if (!type.isInstance(object)) {
            throw Exceptions.newIOException("The saved game refers to the object {0}, which is no {1}.", number, type.getSimpleName());
        }

        return type.cast(object);
    }

    /**
     * Writes the recipe of an object at its first use.
     *
     * @throws IllegalStateException if the object has no recipe
     */
    private void writeRecipe(@NotNull StateSnapshotWriter writer, @NotNull Object object) {
        int logIndex = this.log.findLogIndex(object);

        if (object == ImageGraphics.HIDDEN) {
            writer.writeInt(HIDDEN_RECIPE);
        } else if (logIndex >= 0) {
            writer.writeInt(LOGGED_RECIPE);
            writer.writeInt(logIndex);
        } else if (object instanceof ImageGraphics graphics && !graphics.isSheet()) {
            writer.writeInt(PARTS_RECIPE);
            this.writePart(writer, graphics.getGrp());
            this.writePart(writer, graphics.getHdAnim());
            this.writePart(writer, graphics.getHd2Anim());
        } else if (object instanceof Unit unit) {
            writer.writeInt(UNIT_RECIPE);
            writer.writeInt(unit.getIndex());
        } else if (object instanceof SpriteImage image) {
            writer.writeInt(IMAGE_RECIPE);
            writer.writeInt(this.findPoolIndex(image.getPool()));
            writer.writeInt(image.getIndex());
        } else if (object instanceof SpriteImagePool pool) {
            writer.writeInt(IMAGE_POOL_RECIPE);
            writer.writeInt(this.findPoolIndex(pool));
        } else if (object instanceof byte[] bytes) {
            writer.writeInt(BYTES_RECIPE);
            writer.writeBytes(bytes);
        } else {
            throw Exceptions.newIllegalStateException("The {0} that the graphics replacements refer to cannot be saved.",
                                                      object.getClass().getSimpleName());
        }
    }

    /**
     * Reads the recipe of a number's first use and creates or finds the object.
     *
     * @throws IOException if the state ends early or the recipe does not fit the game
     */
    private @NotNull Object readRecipe(@NotNull StateSnapshotReader reader) throws IOException {
        int recipe = reader.readInt();

        return switch (recipe) {
            case HIDDEN_RECIPE -> ImageGraphics.HIDDEN;
            case LOGGED_RECIPE -> this.log.requireLogged(reader.readInt(), Object.class);
            case PARTS_RECIPE -> this.readPartsGraphics(reader);
            case UNIT_RECIPE -> this.readUnit(reader.readInt());
            case IMAGE_RECIPE -> this.readImage(this.readPool(reader.readInt()), reader.readInt());
            case IMAGE_POOL_RECIPE -> this.readPool(reader.readInt());
            case BYTES_RECIPE -> reader.readByteArray();
            default -> throw Exceptions.newIOException("The saved game holds the unknown reference recipe {0}.", recipe);
        };
    }

    /**
     * Creates the graphics of a GRP and anims from the log indices of the parts, {@code -1} for none.
     */
    private @NotNull ImageGraphics readPartsGraphics(@NotNull StateSnapshotReader reader) throws IOException {
        ImageGrp grp = this.readPart(reader, ImageGrp.class);
        ImageAnim hdAnim = this.readPart(reader, ImageAnim.class);
        ImageAnim hd2Anim = this.readPart(reader, ImageAnim.class);

        try {
            return ImageGraphics.of(grp, hdAnim, hd2Anim);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The saved graphics do not fit their parts: {0}", exception.getMessage());
        }
    }

    private @NotNull Unit readUnit(int poolIndex) throws IOException {
        UnitPool units = this.game.getUnitSystem().requireUnitPool();

        if (poolIndex < 1 || poolIndex > units.getCapacity()) {
            throw Exceptions.newIOException("The saved game refers to the unit slot {0}, which the game does not have.", poolIndex);
        }

        return units.getUnit(poolIndex);
    }

    private @NotNull SpriteImage readImage(@NotNull SpriteImagePool pool, int poolIndex) throws IOException {
        if (poolIndex < 0 || poolIndex >= pool.getCapacity()) {
            throw Exceptions.newIOException("The saved game refers to the image slot {0}, which the game does not have.", poolIndex);
        }

        return pool.getImage(poolIndex);
    }

    private @NotNull SpriteImagePool readPool(int index) throws IOException {
        SelectionImages selection = this.game.getSelectionImages();

        return switch (index) {
            case MAIN_IMAGE_POOL -> this.game.getSpriteSystem().requireImagePool();
            case CIRCLE_IMAGE_POOL -> selection.getCirclePool();
            case HEALTH_BAR_IMAGE_POOL -> selection.getHealthBarPool();
            default -> throw Exceptions.newIOException("The saved game refers to the unknown image pool {0}.", index);
        };
    }

    /**
     * Finds the index of an image pool of the game.
     *
     * @throws IllegalStateException if the pool is no image pool of the game
     */
    private int findPoolIndex(@NotNull SpriteImagePool pool) {
        SelectionImages selection = this.game.getSelectionImages();

        if (pool == this.game.getSpriteSystem().getImagePool()) {
            return MAIN_IMAGE_POOL;
        }

        if (pool == selection.getCirclePool()) {
            return CIRCLE_IMAGE_POOL;
        }

        if (pool == selection.getHealthBarPool()) {
            return HEALTH_BAR_IMAGE_POOL;
        }

        throw Exceptions.newIllegalStateException("The graphics replacements refer to an image pool that is not the game's.");
    }

    /**
     * Writes the log index of a part of graphics, {@code -1} for no part.
     *
     * @throws IllegalStateException if the log does not hold the part
     */
    private void writePart(@NotNull StateSnapshotWriter writer, @Nullable Object part) {
        if (part == null) {
            writer.writeInt(NONE);

            return;
        }

        int logIndex = this.log.findLogIndex(part);

        if (logIndex < 0) {
            throw Exceptions.newIllegalStateException("The {0} of graphics the replacements refer to cannot be saved.",
                                                      part.getClass().getSimpleName());
        }

        writer.writeInt(logIndex);
    }

    /**
     * Reads the log index of a part of graphics and returns the part, {@code null} for {@code -1}.
     *
     * @throws IOException if the state ends early or the log has no object of the type at the index
     */
    private <T> @Nullable T readPart(@NotNull StateSnapshotReader reader, @NotNull Class<T> type) throws IOException {
        int logIndex = reader.readInt();

        return logIndex == NONE ? null : this.log.requireLogged(logIndex, type);
    }
}
