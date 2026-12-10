package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Numbers the objects that a state snapshot of graphics replacements refers to, such as the graphics, pictures, units and images they hold: each
 * object takes the next number when it is first written and keeps it, so a snapshot holds the numbers and a read finds the same objects again.
 * The numbers are valid in the process that wrote them: such a snapshot serves a rollback of the game in the same process. The objects stay
 * referenced as long as the instance lives. The instance is not thread-safe.
 */
public final class SnapshotReferences {
    /**
     * The number of no object.
     */
    private static final int NONE = -1;

    private final @NotNull List<Object> objects;
    private final @NotNull Map<Object, Integer> numbers;

    /**
     * Creates a {@link SnapshotReferences} instance without numbered objects.
     */
    public SnapshotReferences() {
        this.objects = new ArrayList<>();
        this.numbers = new IdentityHashMap<>();
    }


    /**
     * Writes the number of an object, which it takes now when it has none yet.
     *
     * @param writer the writer of the snapshot
     * @param object the object, or {@code null} for none
     */
    public void write(@NotNull StateSnapshotWriter writer, @Nullable Object object) {
        if (object == null) {
            writer.writeInt(NONE);

            return;
        }

        Integer number = this.numbers.get(object);

        if (number == null) {
            number = this.objects.size();

            this.objects.add(object);
            this.numbers.put(object, number);
        }

        writer.writeInt(number);
    }

    /**
     * Reads the number of an object and returns the object.
     *
     * @param <T>    the type of the object
     * @param reader the reader of the snapshot
     * @param type   the class of the object
     * @return the object, or {@code null} for none
     * @throws IOException if the snapshot ends early, or the number names no object of the type
     */
    public <T> @Nullable T read(@NotNull StateSnapshotReader reader, @NotNull Class<T> type) throws IOException {
        int number = reader.readInt();

        if (number == NONE) {
            return null;
        }

        Object object = number >= 0 && number < this.objects.size() ? this.objects.get(number) : null;

        if (!type.isInstance(object)) {
            throw Exceptions.newIOException("The state snapshot refers to the object {0}, which is no {1} of this game.",
                                            number, type.getSimpleName());
        }

        return type.cast(object);
    }

    /**
     * Reads the number of an object that is never {@code null} and returns the object.
     *
     * @param <T>    the type of the object
     * @param reader the reader of the snapshot
     * @param type   the class of the object
     * @return the object
     * @throws IOException if the snapshot ends early, or the number names no object of the type
     */
    public <T> @NotNull T require(@NotNull StateSnapshotReader reader, @NotNull Class<T> type) throws IOException {
        T object = this.read(reader, type);

        if (object == null) {
            throw Exceptions.newIOException("The state snapshot refers to no {0} where one is needed.", type.getSimpleName());
        }

        return object;
    }
}
