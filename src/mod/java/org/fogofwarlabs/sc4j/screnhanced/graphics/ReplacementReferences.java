package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Writes the objects that the state of graphics replacements refers to, such as the graphics, pictures, units and images they hold, as
 * references a read finds the same objects again by: numbers valid in this process ({@link SnapshotReferences}) or numbers with the recipe of
 * each object, valid in a saved game ({@link SavedReferences}).
 */
public interface ReplacementReferences {
    /**
     * Writes the reference of an object.
     *
     * @param writer the writer of the state
     * @param object the object, or {@code null} for none
     * @throws IllegalStateException if the object cannot be referred to
     */
    void write(@NotNull StateSnapshotWriter writer, @Nullable Object object);

    /**
     * Reads the reference of an object and returns the object.
     *
     * @param <T>    the type of the object
     * @param reader the reader of the state
     * @param type   the class of the object
     * @return the object, or {@code null} for none
     * @throws IOException if the state ends early, or the reference names no object of the type
     */
    <T> @Nullable T read(@NotNull StateSnapshotReader reader, @NotNull Class<T> type) throws IOException;

    /**
     * Reads the reference of an object that is never {@code null} and returns the object.
     *
     * @param <T>    the type of the object
     * @param reader the reader of the state
     * @param type   the class of the object
     * @return the object
     * @throws IOException if the state ends early, or the reference names no object of the type
     */
    default <T> @NotNull T require(@NotNull StateSnapshotReader reader, @NotNull Class<T> type) throws IOException {
        T object = this.read(reader, type);

        if (object == null) {
            throw Exceptions.newIOException("The state refers to no {0} where one is needed.", type.getSimpleName());
        }

        return object;
    }
}
