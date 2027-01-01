package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptPlainValueUtils;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.UnitDiedEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Defines {@code core.events}: what happened in the simulation, delivered as records at the frame start after it happened.
 * <p>
 * The simulation events wait from the moment they happen ({@link #queue}); each frame start ({@link #startFrame()}) makes the waiting events
 * the frame's events, in the order they happened. {@code getFrameEvents()} returns a new array of the records of the frame's events, read-only
 * plain objects of numbers and booleans: the {@code kind} (the ordinal of {@link ScriptEventKind}), the {@code frame} the event happened in
 * and the event's values ({@link ScriptSimulationUtils}); a death also holds the position the unit had when the event was queued. Reading does
 * not take the events: every call of a frame returns the same records, and the events that happen meanwhile wait for the next frame start. It
 * works in shared code only. {@code getKindCount()} and {@code getKindName(kind)} name the kinds.
 */
final class ScriptEventCore {
    /**
     * One waiting event: its kind, the frame it happened in and the position of its unit when it was queued, or the record a snapshot held.
     */
    private static final class QueuedEvent {
        private final int kind;
        private final @Nullable SimulationEvent event;
        private final int frame;

        private final int positionX;
        private final int positionY;

        private @Nullable Map<String, Object> record;

        private QueuedEvent(@NotNull ScriptEventKind kind, @NotNull SimulationEvent event, int frame, int positionX, int positionY) {
            this.kind  = kind.ordinal();
            this.event = event;
            this.frame = frame;

            this.positionX = positionX;
            this.positionY = positionY;

            this.record = null;
        }

        private QueuedEvent(int kind, int frame, @NotNull Map<String, Object> record) {
            this.kind  = kind;
            this.event = null;
            this.frame = frame;

            this.positionX = 0;
            this.positionY = 0;

            this.record = record;
        }

        /**
         * Returns the record of the event, created once: its values are those the event captured when it happened.
         */
        private @NotNull Map<String, Object> getRecord(@NotNull ScriptUnitGenerations generations) {
            Map<String, Object> created = this.record;

            if (created == null) {
                created     = ScriptSimulationUtils.createEventRecord(generations, ScriptEventKind.values()[this.kind],
                                                                      Objects.requireNonNull(this.event), this.frame, this.positionX, this.positionY);
                this.record = created;
            }

            return created;
        }
    }

    /**
     * Writes the events of a list: their count, then the kind, the frame and the encoded record of each ({@link ScriptPlainValueUtils#encode}).
     */
    private static void writeEvents(@NotNull StateSnapshotWriter writer, @NotNull List<QueuedEvent> events,
                                    @NotNull ScriptUnitGenerations generations) {
        writer.writeInt(events.size());

        for (QueuedEvent queued : events) {
            writer.writeInt(queued.kind);
            writer.writeInt(queued.frame);
            writer.writeBytes(ScriptPlainValueUtils.encode(queued.getRecord(generations)));
        }
    }

    /**
     * Reads the events {@link #writeEvents} wrote into a list.
     */
    @SuppressWarnings("unchecked")
    private static void readEvents(@NotNull StateSnapshotReader reader, @NotNull List<QueuedEvent> events) throws IOException {
        events.clear();

        int count = reader.readCount(Integer.BYTES);

        for (int index = 0; index < count; index++) {
            int kind = reader.readInt();
            int frame = reader.readInt();
            Object record;

            try {
                record = ScriptPlainValueUtils.decode(reader.readByteArray());
            } catch (IllegalStateException exception) {
                throw Exceptions.newIOException(exception, "The state snapshot holds an event record that does not decode.");
            }

            if (kind < 0 || kind >= ScriptEventKind.values().length || !(record instanceof Map)) {
                throw Exceptions.newIOException("The state snapshot holds an event of the kind {0} without a record.", kind);
            }

            events.add(new QueuedEvent(kind, frame, (Map<String, Object>) record));
        }
    }


    private final @NotNull ScriptGame scriptGame;

    private @NotNull List<QueuedEvent> waiting;
    private @NotNull List<QueuedEvent> frameEvents;

    private @Nullable List<Map<String, Object>> records;

    /**
     * Creates a {@link ScriptEventCore} instance without events.
     *
     * @param scriptGame the game binding
     */
    ScriptEventCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;

        this.waiting     = new ArrayList<>();
        this.frameEvents = new ArrayList<>();

        this.records = null;
    }

    /**
     * Adds an event to the waiting events with the position of a dying unit; an event of no kind is left out.
     *
     * @param event the event, whose values were captured when it happened
     * @param frame the frame it happened in
     */
    void queue(@NotNull SimulationEvent event, int frame) {
        ScriptEventKind kind = ScriptEventKind.findByEvent(event);

        if (kind == null) {
            return;
        }

        Unit unit = event instanceof UnitDiedEvent died ? died.getUnit().getUnit() : null;

        this.waiting.add(new QueuedEvent(kind, event, frame, unit == null ? 0 : unit.getPositionX(), unit == null ? 0 : unit.getPositionY()));
    }

    /**
     * Makes the waiting events the frame's events.
     */
    void startFrame() {
        List<QueuedEvent> events = this.frameEvents;

        events.clear();

        this.frameEvents = this.waiting;
        this.waiting     = events;
        this.records     = null;
    }

    /**
     * Removes every event.
     */
    void clear() {
        this.waiting.clear();
        this.frameEvents.clear();

        this.records = null;
    }

    /**
     * Writes the waiting events and the frame's events into a state snapshot as their records.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ScriptUnitGenerations generations = this.scriptGame.getUnitGenerations();

        writeEvents(writer, this.waiting, generations);
        writeEvents(writer, this.frameEvents, generations);
    }

    /**
     * Reads the waiting events and the frame's events back from a state snapshot, replacing the current ones.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds an event that does not decode
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        readEvents(reader, this.waiting);
        readEvents(reader, this.frameEvents);

        this.records = null;
    }

    /**
     * Mixes the number, the kinds and the frames of the waiting events and of the frame's events into a state hash.
     *
     * @param hash the hash being computed
     */
    void contributeStateHash(@NotNull StateHash hash) {
        for (List<QueuedEvent> events : List.of(this.waiting, this.frameEvents)) {
            hash.mix(events.size());

            for (QueuedEvent queued : events) {
                hash.mix(queued.kind);
                hash.mix(queued.frame);
            }
        }
    }

    /**
     * Defines the functions of {@code core.events}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        ScriptEventKind[] kinds = ScriptEventKind.values();

        namespace.defineFunction("getFrameEvents", 0, call -> {
            this.scriptGame.checkShared();

            return new ArrayList<>(this.getRecords());
        });
        namespace.defineFunction("getKindCount", 0, call -> (double) kinds.length);
        namespace.defineFunction("getKindName", 1, call -> {
            int kind = ScriptCoreUtils.requireId("event kind", call.getInt(0), kinds.length);

            return kinds[kind].getKindName();
        });
    }

    /**
     * Creates the records of the frame's events once per frame.
     */
    private @NotNull List<Map<String, Object>> getRecords() {
        List<Map<String, Object>> frameRecords = this.records;

        if (frameRecords != null) {
            return frameRecords;
        }

        frameRecords = new ArrayList<>(this.frameEvents.size());

        ScriptUnitGenerations generations = this.scriptGame.getUnitGenerations();

        for (QueuedEvent queued : this.frameEvents) {
            frameRecords.add(ScriptCoreUtils.freeze(queued.getRecord(generations)));
        }

        this.records = frameRecords;

        return frameRecords;
    }
}
