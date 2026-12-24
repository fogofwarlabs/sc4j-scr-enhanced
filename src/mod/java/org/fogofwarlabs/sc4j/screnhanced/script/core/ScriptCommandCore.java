package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptNull;
import org.fogofwarlabs.sc4j.engine.script.ScriptPlainValueUtils;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.screnhanced.script.sync.ScriptCommandMessage;
import org.fogofwarlabs.sc4j.screnhanced.script.sync.ScriptCommandOutbox;
import org.fogofwarlabs.sc4j.screnhanced.script.sync.ScriptCommands;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Defines {@code core.command}: the script commands, mod commands that carry one value from one machine to the scripts of every machine.
 * <p>
 * {@code submit(value)} encodes the value ({@link ScriptPlainValueUtils}) and queues its commands for the local player's outgoing turn
 * ({@link ScriptCommandOutbox}): when the turn is full they wait for the next one, and in a replay, for an observer and while the local code's
 * effects are held back ({@link ScriptGame#isEffectsHeldBack()}) they are dropped. It changes no game state and works anywhere; shared code,
 * which runs on every machine, submits once per machine of a human player. The mod commands of the players join into values
 * ({@link ScriptCommands}); each frame start ({@link #startFrame()}) makes the values that completed since the previous one the frame's
 * commands, in the order they ran.
 * {@code getExecuted()} returns them as new records {@code {player, value, selection, selectionGenerations}}: the sending player's slot id, a
 * new copy of the value, and the ids and generations of the live units the player had selected when the command that completed the value
 * ran, on every call; it works in shared code only.
 */
final class ScriptCommandCore {
    /**
     * A value of the script commands with the selection of its player when the command that completed it ran.
     */
    private static final class ExecutedCommand {
        private final @NotNull ScriptCommandMessage message;

        private final int @NotNull [] units;
        private final int @NotNull [] generations;

        private ExecutedCommand(@NotNull ScriptCommandMessage message, int @NotNull [] units, int @NotNull [] generations) {
            this.message = message;

            this.units       = units;
            this.generations = generations;
        }
    }

    private final @NotNull ScriptGame scriptGame;

    private final @NotNull ScriptCommandOutbox outbox;
    private final @NotNull ScriptCommands commands;

    private @NotNull List<ExecutedCommand> waiting;
    private @NotNull List<ExecutedCommand> frameCommands;

    /**
     * Creates a {@link ScriptCommandCore} instance without commands.
     *
     * @param scriptGame the game binding
     */
    ScriptCommandCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;

        this.outbox   = new ScriptCommandOutbox();
        this.commands = new ScriptCommands();

        this.waiting       = new ArrayList<>();
        this.frameCommands = new ArrayList<>();
    }

    /**
     * @return the commands that wait for the local player's outgoing turn, the same instance for the whole game
     */
    @NotNull ScriptCommandOutbox getOutbox() {
        return this.outbox;
    }

    /**
     * Reads a mod command of a player ({@link ScriptCommands#read}).
     *
     * @param player the slot id of the issuing player
     * @param data   the command data
     * @return the value the command completed, or {@code null} if it completed none
     */
    @Nullable ScriptCommandMessage read(int player, byte @NotNull [] data) {
        return this.commands.read(player, data);
    }

    /**
     * Adds a completed value to the values that wait for the next frame start, with the current selection of its player.
     *
     * @param message the value
     */
    void queue(@NotNull ScriptCommandMessage message) {
        Game game = this.scriptGame.getGame();
        UnitSelection selection = game.getSelection();
        UnitPool pool = game.getUnitSystem().getUnitPool();
        int player = message.getPlayer();
        int[] units = new int[UnitSelection.MAXIMUM_SELECTED];
        int count = 0;

        if (selection != null && pool != null && player < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            for (int position = 0; position < UnitSelection.MAXIMUM_SELECTED; position++) {
                int id = selection.getSelectedPoolIndexRaw(player, position);

                if (id == LocalSelection.EMPTY_SLOT) {
                    break;
                }

                if (ScriptUnitCore.isLive(pool, id)) {
                    units[count++] = id;
                }
            }
        }

        int[] generations = new int[count];

        for (int index = 0; index < count; index++) {
            generations[index] = pool.getGeneration(units[index]);
        }

        this.waiting.add(new ExecutedCommand(message, Arrays.copyOf(units, count), generations));
    }

    /**
     * Makes the waiting values the frame's commands.
     */
    void startFrame() {
        List<ExecutedCommand> messages = this.frameCommands;

        messages.clear();

        this.frameCommands = this.waiting;
        this.waiting       = messages;
    }

    /**
     * Forgets every command, also those that wait in the outbox.
     */
    void clear() {
        this.waiting.clear();
        this.frameCommands.clear();
        this.outbox.clear();
    }

    /**
     * Writes the open values of the players, the waiting values and the frame's commands into a state snapshot; the outbox, which holds the
     * local player's outgoing commands, is not written.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.commands.writeSnapshot(writer);
        writeCommands(writer, this.waiting);
        writeCommands(writer, this.frameCommands);
    }

    /**
     * Reads the open values, the waiting values and the frame's commands back from a state snapshot, replacing the current ones.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.commands.readSnapshot(reader);
        readCommands(reader, this.waiting);
        readCommands(reader, this.frameCommands);
    }

    /**
     * Mixes the open values, the waiting values and the frame's commands into a state hash: the player, the hash code of the value and the
     * selection of each.
     *
     * @param hash the hash being computed
     */
    void contributeStateHash(@NotNull StateHash hash) {
        this.commands.contributeStateHash(hash);

        for (List<ExecutedCommand> executed : List.of(this.waiting, this.frameCommands)) {
            hash.mix(executed.size());

            for (ExecutedCommand command : executed) {
                hash.mix(command.message.getPlayer());
                hash.mix(Arrays.hashCode(command.message.getValue()));
                hash.mixArray(command.units);
                hash.mixArray(command.generations);
            }
        }
    }

    /**
     * Defines the functions of {@code core.command}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptCoreNamespace namespace) {
        namespace.define("submit", 1, call -> {
            Object submitted = call.getPlainValue(0);
            byte[] value = ScriptPlainValueUtils.encode(submitted == null ? ScriptNull.INSTANCE : submitted);

            if (!this.scriptGame.isEffectsHeldBack()) {
                this.outbox.add(ScriptCommands.split(value));
            }

            return null;
        });
        namespace.define("getExecuted", 0, call -> {
            this.scriptGame.checkShared();

            List<Map<String, Object>> records = new ArrayList<>(this.frameCommands.size());

            for (ExecutedCommand command : this.frameCommands) {
                Map<String, Object> record = new LinkedHashMap<>();

                record.put("player", command.message.getPlayer());
                record.put("value", ScriptPlainValueUtils.decode(command.message.getValue()));
                record.put("selection", createNumbers(command.units));
                record.put("selectionGenerations", createNumbers(command.generations));

                records.add(record);
            }

            return records;
        });
    }

    /**
     * Writes the values of a list: their count, then the player, the value and the selection of each.
     */
    private static void writeCommands(@NotNull StateSnapshotWriter writer, @NotNull List<ExecutedCommand> executed) {
        writer.writeInt(executed.size());

        for (ExecutedCommand command : executed) {
            writer.writeInt(command.message.getPlayer());
            writer.writeBytes(command.message.getValue());
            writer.writeInts(command.units);
            writer.writeInts(command.generations);
        }
    }

    /**
     * Reads the values {@link #writeCommands} wrote into a list.
     */
    private static void readCommands(@NotNull StateSnapshotReader reader, @NotNull List<ExecutedCommand> executed) throws IOException {
        executed.clear();

        int count = reader.readCount(Integer.BYTES);

        for (int index = 0; index < count; index++) {
            ScriptCommandMessage message = new ScriptCommandMessage(reader.readInt(), reader.readByteArray());

            executed.add(new ExecutedCommand(message, reader.readIntArray(), reader.readIntArray()));
        }
    }

    private static @NotNull List<Integer> createNumbers(int @NotNull [] values) {
        List<Integer> numbers = new ArrayList<>(values.length);

        for (int value : values) {
            numbers.add(value);
        }

        return numbers;
    }
}
