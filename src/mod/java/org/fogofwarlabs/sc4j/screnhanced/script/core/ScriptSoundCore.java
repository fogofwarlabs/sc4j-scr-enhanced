package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.game.presentation.UnitSounds;
import org.fogofwarlabs.sc4j.screnhanced.graphics.SavedReferences;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines {@code core.sound}: the game sounds a map script plays. The functions run in shared and local code; shared code plays a sound on every
 * machine, local code only on the local machine. They change no game state.
 * <p>
 * {@code playAt(soundId, x, y)} plays a sound of {@code sfxdata.dat}, from {@code 0} to {@value SfxdataDat#SOUND_COUNT} minus one, at a map
 * position without a source ({@link UnitSounds#playAtPosition}): the interface plays it by its distance from the screen, louder the nearer it is,
 * whether the players see the position or not. {@code playResourceAt(sound, x, y)} plays a sound file of the map's resources, a handle of
 * {@code core.resources.getSound} ({@link ScriptGraphicsCore}), at a map position the same way, on the channels of the map sound files that
 * Play WAV plays on: each sound file takes a sound id past the sound table on its first play, which the game's plugin answers with the file
 * ({@link #findSoundFile}). The game plays the sounds of a game loop iteration after it; a sound of local code, which runs between the
 * iterations, waits for the next frame start ({@link #playLocalSounds()}). A sound of local code that runs again after a restore of the game,
 * with its effects held back ({@link ScriptGame#isEffectsHeldBack()}), waits again: the run again of that frame start raises it again, and the
 * game's tick effects play it once, as a sound the first run raised.
 */
final class ScriptSoundCore {
    /**
     * The bytes of a waiting sound in a state snapshot: its sound id and its position.
     */
    private static final int WAITING_SOUND_BYTES = 3 * Integer.BYTES;

    /**
     * A sound that waits: its sound id and map position.
     */
    private static final class WaitingSound {
        private final int soundId;
        private final int positionX;
        private final int positionY;

        private WaitingSound(int soundId, int positionX, int positionY) {
            this.soundId   = soundId;
            this.positionX = positionX;
            this.positionY = positionY;
        }
    }


    private final @NotNull ScriptGame scriptGame;
    private final @NotNull List<WaitingSound> localSounds;

    /**
     * The played sound files: the sound id of a file is {@value SfxdataDat#SOUND_COUNT} plus its index.
     */
    private final @NotNull List<byte[]> files;
    private final @NotNull Map<byte[], Integer> fileIndices;

    /**
     * Creates a {@link ScriptSoundCore} instance without waiting sounds and sound files.
     *
     * @param scriptGame the game binding
     */
    ScriptSoundCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame  = scriptGame;
        this.localSounds = new ArrayList<>();

        this.files       = new ArrayList<>();
        this.fileIndices = new IdentityHashMap<>();
    }

    /**
     * Defines the functions of {@code core.sound}.
     *
     * @param namespace    the namespace
     * @param graphicsCore the resource functions, which read sound handle arguments
     */
    void define(@NotNull ScriptNamespace namespace, @NotNull ScriptGraphicsCore graphicsCore) {
        namespace.defineFunction("playAt", 3, call -> {
            int soundId = ScriptCoreUtils.requireId("sound", call.getInt(0), SfxdataDat.SOUND_COUNT);

            this.play(soundId, call.getInt(1), call.getInt(2));

            return null;
        });
        namespace.defineFunction("playResourceAt", 3, call -> {
            int soundId = this.findSoundId(graphicsCore.readSoundFile(call, 0));

            this.play(soundId, call.getInt(1), call.getInt(2));

            return null;
        });
    }

    /**
     * Plays the sounds local code played since the previous call, in order, with the sounds of the current game loop iteration.
     */
    void playLocalSounds() {
        for (WaitingSound sound : this.localSounds) {
            this.hold(sound.soundId, sound.positionX, sound.positionY);
        }

        this.localSounds.clear();
    }

    /**
     * Writes the sounds of local code that wait for the next frame start into a state snapshot: their count, then the sound id and the position
     * of each. The played sound files are not written: a sound file keeps its sound id for the whole game.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.localSounds.size());

        for (WaitingSound sound : this.localSounds) {
            writer.writeInt(sound.soundId);
            writer.writeInt(sound.positionX);
            writer.writeInt(sound.positionY);
        }
    }

    /**
     * Reads the sounds of local code that wait back from a state snapshot, replacing the current ones.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.localSounds.clear();

        int count = reader.readCount(WAITING_SOUND_BYTES);

        for (int index = 0; index < count; index++) {
            this.localSounds.add(new WaitingSound(reader.readInt(), reader.readInt(), reader.readInt()));
        }
    }

    /**
     * Writes the played sound files for a saved game: the log index of each file in sound id order ({@link SavedReferences.Log}).
     *
     * @param output the output
     * @param log    the graphics log, which holds the sound files as resource handles
     * @throws IOException           if the output fails
     * @throws IllegalStateException if the log does not hold a played file
     */
    void writeFiles(@NotNull DataOutputStream output, @NotNull SavedReferences.Log log) throws IOException {
        output.writeInt(this.files.size());

        for (byte[] file : this.files) {
            int logIndex = log.findLogIndex(file);

            if (logIndex < 0) {
                throw Exceptions.newIllegalStateException("The graphics log holds no sound file the script played.");
            }

            output.writeInt(logIndex);
        }
    }

    /**
     * Replays the played sound files of a saved game ({@link #writeFiles}), which take the same sound ids again.
     *
     * @param input the input
     * @param log   the replayed graphics log
     * @throws IOException           if the input ends early, the count is larger than the rest of the input holds or a log index names no sound file
     * @throws IllegalStateException if a sound file was played already
     */
    void replayFiles(@NotNull DataInputStream input, @NotNull SavedReferences.Log log) throws IOException {
        if (!this.files.isEmpty()) {
            throw Exceptions.newIllegalStateException("The script played sound files already.");
        }

        int count = input.readInt();

        if (count < 0 || count > input.available() / Integer.BYTES) {
            throw Exceptions.newIOException("The saved game holds {0} played sound files.", count);
        }

        for (int index = 0; index < count; index++) {
            if (!(log.findLogged(input.readInt()) instanceof byte[] file) || this.fileIndices.containsKey(file)) {
                throw Exceptions.newIOException("The saved played sound file {0} is no sound file of the graphics log.", index);
            }

            this.files.add(file);
            this.fileIndices.put(file, index);
        }
    }

    /**
     * Finds the sound file of a sound id that a played sound file took.
     *
     * @param soundId the sound id of a played sound event
     * @return the sound file, or {@code null} for a sound id that no sound file took
     */
    byte @Nullable [] findSoundFile(int soundId) {
        int index = soundId - SfxdataDat.SOUND_COUNT;

        return index >= 0 && index < this.files.size() ? this.files.get(index) : null;
    }

    /**
     * Returns the sound id of a sound file, which takes the next free id past the sound table on its first play.
     */
    private int findSoundId(byte @NotNull [] file) {
        Integer index = this.fileIndices.get(file);

        if (index == null) {
            index = this.files.size();
            this.files.add(file);
            this.fileIndices.put(file, index);
        }

        return SfxdataDat.SOUND_COUNT + index;
    }

    /**
     * Plays a sound at a map position: at once in shared code, at the next frame start in local code.
     */
    private void play(int soundId, int positionX, int positionY) {
        if (this.scriptGame.isLocal()) {
            this.localSounds.add(new WaitingSound(soundId, positionX, positionY));
        } else {
            this.hold(soundId, positionX, positionY);
        }
    }

    /**
     * Holds a sound at a map position without a source in the game's sounds ({@link UnitSounds#playAtPosition}).
     *
     * @param soundId   the sound id
     * @param positionX the horizontal position in pixels
     * @param positionY the vertical position in pixels
     */
    private void hold(int soundId, int positionX, int positionY) {
        this.scriptGame.getGame().getUnitSounds().playAtPosition(soundId, positionX, positionY);
    }
}
