package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotSubject;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the references of a saved game: objects come back from their recipes, a repeated object comes back as the same object, and an object
 * without a recipe is refused.
 */
final class SavedReferencesTest {
    private static final int MAP_TILE_SIZE = 4;
    private static final int MAP_TILESET = 0;

    private static final byte @NotNull [] BYTES = {1, 2, 3};

    /**
     * A log of plain objects.
     */
    private static final class ListLog implements SavedReferences.Log {
        private final @NotNull List<Object> objects;

        private ListLog(@NotNull List<Object> objects) {
            this.objects = objects;
        }

        @Override
        public int findLogIndex(@NotNull Object object) {
            for (int index = 0; index < this.objects.size(); index++) {
                if (this.objects.get(index) == object) {
                    return index;
                }
            }

            return -1;
        }

        @Override
        public @Nullable Object findLogged(int logIndex) {
            return logIndex >= 0 && logIndex < this.objects.size() ? this.objects.get(logIndex) : null;
        }
    }

    /**
     * Writes a list of objects as references and reads them back.
     */
    private static final class ReferenceSubject implements SnapshotSubject {
        private final @NotNull Game game;
        private final @NotNull SavedReferences references;
        private final @NotNull List<@Nullable Object> objects;

        private ReferenceSubject(@NotNull Game game, @NotNull SavedReferences references, @NotNull List<@Nullable Object> objects) {
            this.game       = game;
            this.references = references;
            this.objects    = objects;
        }

        @Override
        public int getTick() {
            return this.game.getEngineGame().getTick();
        }

        @Override
        public @NotNull TypeResolver getTypes() {
            return this.game.getEngineGame().getTypes();
        }

        @Override
        public int getPlayerCount() {
            return this.game.getEngineGame().getPlayerCount();
        }

        @Override
        public @NotNull Player getPlayer(int index) {
            return this.game.getEngineGame().getPlayer(index);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.objects.size());

            for (Object object : this.objects) {
                this.references.write(writer, object);
            }
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            int count = reader.readInt();

            this.objects.clear();

            for (int index = 0; index < count; index++) {
                this.objects.add(this.references.read(reader, Object.class));
            }
        }

        @Override
        public long computeStateHash() {
            return 0;
        }
    }

    private static @NotNull Game createGame() {
        return Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, MAP_TILESET, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);
    }


    @Test
    void objects_come_back_from_their_recipes_and_a_repeated_object_as_the_same_object() throws IOException {
        Game game = createGame();
        Object first = new Object();
        Object second = new Object();
        ListLog savedLog = new ListLog(List.of(first, second));
        List<Object> written = new ArrayList<>(Arrays.asList(ImageGraphics.HIDDEN, second, BYTES, null, second, first));
        StateSnapshot snapshot = StateSnapshot.capture(new ReferenceSubject(game, new SavedReferences(game, savedLog), written));
        Object loadedFirst = new Object();
        Object loadedSecond = new Object();
        List<Object> read = new ArrayList<>();

        snapshot.restore(new ReferenceSubject(game, new SavedReferences(game, new ListLog(List.of(loadedFirst, loadedSecond))), read));

        Assertions.assertEquals(written.size(), read.size());
        Assertions.assertSame(ImageGraphics.HIDDEN, read.get(0));
        Assertions.assertSame(loadedSecond, read.get(1), "a logged object comes back as the object at its log index");
        Assertions.assertArrayEquals(BYTES, (byte[]) read.get(2));
        Assertions.assertNull(read.get(3));
        Assertions.assertSame(read.get(1), read.get(4), "a repeated object comes back as the same object");
        Assertions.assertSame(loadedFirst, read.get(5));
    }

    @Test
    void an_object_without_a_recipe_is_refused() {
        Game game = createGame();
        List<Object> written = new ArrayList<>(List.of(new Object()));

        Assertions.assertThrows(IllegalStateException.class,
                                () -> StateSnapshot.capture(new ReferenceSubject(game, new SavedReferences(game, new ListLog(List.of())), written)));
    }

    @Test
    void a_log_index_the_loaded_log_does_not_hold_is_refused() {
        Game game = createGame();
        Object logged = new Object();
        List<Object> written = new ArrayList<>(List.of(logged));
        SavedReferences savedReferences = new SavedReferences(game, new ListLog(List.of(logged)));
        StateSnapshot snapshot = StateSnapshot.capture(new ReferenceSubject(game, savedReferences, written));
        ReferenceSubject restored = new ReferenceSubject(game, new SavedReferences(game, new ListLog(List.of())), new ArrayList<>());

        Assertions.assertThrows(IOException.class, () -> snapshot.restore(restored));
    }
}
