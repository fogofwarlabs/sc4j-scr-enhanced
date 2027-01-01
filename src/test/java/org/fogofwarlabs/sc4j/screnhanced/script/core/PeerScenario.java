package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrModCommandSubmitter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.screnhanced.TestGameUtils;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptLocalInput;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * One peer of a multiplayer game without game data: its own game and started map script, the slot of its player, and the commands the script
 * submits, which it records until they are taken. Closing the scenario closes the map script.
 */
final class PeerScenario implements ScrModCommandSubmitter, AutoCloseable {
    static final int UNLIMITED_ROOM = Integer.MAX_VALUE;

    /**
     * One command of a player in the command stream.
     */
    static final class Command {
        private final int slot;
        private final byte @NotNull [] data;

        Command(int slot, byte @NotNull [] data) {
            this.slot = slot;
            this.data = data;
        }

        /**
         * @return the data
         */
        byte @NotNull [] getData() {
            return this.data;
        }
    }

    /**
     * Takes the commands each peer submitted, in peer order.
     */
    static @NotNull List<@NotNull Command> takeCommands(@NotNull PeerScenario @NotNull ... peers) {
        List<Command> commands = new ArrayList<>();

        for (PeerScenario peer : peers) {
            commands.addAll(peer.commands);
            peer.commands.clear();
        }

        return commands;
    }

    /**
     * Runs the commands on every peer in their order at a frame, then the frame.
     */
    static void runCommands(int frame, @NotNull List<@NotNull Command> commands, @NotNull PeerScenario @NotNull ... peers) {
        for (PeerScenario peer : peers) {
            for (Command command : commands) {
                peer.getScript().queueModCommand(command.slot, command.data);
            }

            peer.runFrame(frame);
        }
    }


    private final int slot;
    private final @NotNull Game game;
    private final @NotNull ScriptGameScenario scenario;

    private final @NotNull List<Command> commands;
    private int room;

    /**
     * Creates a {@link PeerScenario} instance that starts the script.
     *
     * @param slot       the slot of the peer's player
     * @param mainSource the text of the main script
     */
    PeerScenario(int slot, @NotNull String mainSource) throws IOException {
        this.slot     = slot;
        this.game     = TestGameUtils.createGame();
        this.scenario = new ScriptGameScenario(this.game, mainSource);

        this.commands = new ArrayList<>();
        this.room     = UNLIMITED_ROOM;

        this.getScript().start();
        this.getScript().submitCommands(this);
    }

    /**
     * @return the peer's game
     */
    @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the map script
     */
    @NotNull MapScript getScript() {
        return this.scenario.getScript();
    }

    /**
     * @return the log lines of the script so far
     */
    @NotNull List<@NotNull String> getLines() {
        return this.scenario.getLines();
    }

    /**
     * @return the messages of the script's info lines so far
     */
    @NotNull List<@NotNull String> getInfoMessages() {
        return this.scenario.getInfoMessages();
    }

    /**
     * Changes how many more commands the peer accepts before it refuses them.
     *
     * @param room the number of commands, {@link #UNLIMITED_ROOM} for no limit
     */
    void setRoom(int room) {
        this.room = room;
    }


    /**
     * Runs a frame of the script and submits its commands.
     */
    void runFrame(int frame) {
        this.game.storeCurrentFrame(frame);
        this.getScript().runFrame(frame);
        this.getScript().submitCommands(this);
    }

    /**
     * Calls the local input hook of the script and submits its commands.
     *
     * @return {@code true} if the hook consumed the input, {@code false} otherwise
     */
    boolean callLocalInput(@NotNull ScriptLocalInput input) {
        boolean consumed = this.getScript().callLocalInput(input);

        this.getScript().submitCommands(this);

        return consumed;
    }


    @Override
    public boolean submitModCommand(byte @NotNull [] data) {
        if (this.room == 0) {
            return false;
        }

        this.room--;
        this.commands.add(new Command(this.slot, data.clone()));

        return true;
    }


    @Override
    public void close() {
        this.scenario.close();
    }
}
