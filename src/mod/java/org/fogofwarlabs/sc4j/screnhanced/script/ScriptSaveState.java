package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotSubject;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.ai.UnitStrengthTable;
import org.fogofwarlabs.sc4j.scr.game.combat.ProjectilePhase;
import org.fogofwarlabs.sc4j.scr.game.combat.UnitDamage;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.production.CostTests;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImagePool;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpritePool;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.visibility.MapVisibility;
import org.fogofwarlabs.sc4j.screnhanced.save.ExtendedSaveLayout;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.MapScript;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.util.Arrays;

/**
 * Writes and reads the state part of a saved game of a packed map ({@link ExtendedSaveLayout#STATE_PART}) for the plugin it is given. The part
 * holds, in a {@link DataOutputStream}:
 * <ol>
 * <li>the format {@value #FORMAT}, the mod and engine versions of the script host ({@link ScriptHost#getModVersion()},
 * {@link ScriptHost#getEngineVersion()}) and the map script's digest ({@link MapScript#computeSaveIdentity()}), which a load must match;</li>
 * <li>the leading block, read before the pool parts of the saved game: the graphics log of the script and its played sound files
 * ({@link MapScript#writeSavedGraphics}), and the tables the script and EUD writes change, as a state snapshot of the table subject: the
 * content tables of the engine game, the requirements, the game speed, the host button sets, the damage overlay counts of the game data, the
 * live unit strengths, the flee distances and damage multipliers, the mineral, gas and supply costs of the cost tests, the cheat flags but
 * {@link GameCheats#KEPT_FLAGS}, which a loaded game keeps from the game before it, and, in its local section, the stat text overrides, the fog
 * brightness of visible tiles and the player colour rows;</li>
 * <li>the trailing block, read after the trailer: the generations of every slot of the unit, sprite and image pools, the generation and the
 * held flag of every entry of the bullet storage, and the state snapshot of the plugin subject, the plugin's save form
 * ({@link ScriptSimulationPlugin#writeSaveForm}).</li>
 * </ol>
 * A restore of a snapshot reads every value and checks the state hash of its subject.
 */
final class ScriptSaveState {
    /**
     * The format number of the state part.
     */
    static final int FORMAT = 1;

    /**
     * The game of a state snapshot of a saved game: the SC:R frame as the tick, which a loaded game continues from, and the content types and the
     * players of the engine game.
     */
    private abstract static class GameSubject implements SnapshotSubject {
        private final @NotNull Game game;

        private GameSubject(@NotNull Game game) {
            this.game = game;
        }

        /**
         * @return the tick the state is at, between two ticks
         */
        @Override
        public int getTick() {
            return this.game.getCurrentFrame();
        }

        /**
         * @return the content whose registries the type references of the state name
         */
        @Override
        public @NotNull TypeResolver getTypes() {
            return this.game.getEngineGame().getTypes();
        }

        /**
         * @return the number of players the player references of the state name
         */
        @Override
        public int getPlayerCount() {
            return this.game.getEngineGame().getPlayerCount();
        }

        /**
         * Returns the player of a slot index.
         *
         * @param index the player slot index, {@code 0} up to {@link #getPlayerCount()} minus one
         * @return the player
         */
        @Override
        public @NotNull Player getPlayer(int index) {
            return this.game.getEngineGame().getPlayer(index);
        }
    }

    /**
     * The tables and values the script and EUD writes change that the native parts of a saved game do not hold; the pool parts read the tables.
     */
    private static final class TableSubject extends GameSubject {
        private TableSubject(@NotNull Game game) {
            super(game);
        }

        private @Nullable GameSpeed findSpeed() {
            ScrTriggerContext triggers = super.game.getTriggerContext();

            return triggers == null ? null : triggers.getFrameTiming();
        }

        private @Nullable MapVisibility findVisibility() {
            GameFrame frame = super.game.getFrame();

            return frame == null ? null : frame.getVisibility();
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            GameSpeed speed = this.findSpeed();
            UnitStrengthTable strengths = super.game.getUnitStrengthTable();
            UnitDamage damage = super.game.getUnitDamage();
            CostTests costs = super.game.getCostTests();
            MapVisibility visibility = this.findVisibility();

            super.game.getEngineGame().getContent().writeSnapshot(writer);
            super.game.getRequirements().writeSnapshot(writer);

            if (writer.writePresence(speed)) {
                speed.writeSnapshot(writer);
            }

            super.game.getGameContext().getHostButtonSets().writeSnapshot(writer);
            super.game.requireGameData().writeSnapshot(writer);

            if (writer.writePresence(strengths)) {
                writer.writeInts(strengths.getLiveStrengths());
            }

            writer.writeInts(damage.getFleeDistances());
            writer.writeInts(damage.getDamageMultipliers());
            writer.writeInts(costs.getMineralCosts());
            writer.writeInts(costs.getGasCosts());
            writer.writeInts(costs.getSupplyCosts());

            if (writer.writePresence(visibility)) {
                writer.writeInt(visibility.getCheatFlags() & ~GameCheats.KEPT_FLAGS);
            }
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            GameSpeed speed = this.findSpeed();
            UnitStrengthTable strengths = super.game.getUnitStrengthTable();
            UnitDamage damage = super.game.getUnitDamage();
            CostTests costs = super.game.getCostTests();
            MapVisibility visibility = this.findVisibility();

            super.game.getEngineGame().getContent().readSnapshot(reader);
            super.game.getRequirements().readSnapshot(reader);

            if (reader.readPresence(speed, "game speed")) {
                speed.readSnapshot(reader);
            }

            super.game.getGameContext().getHostButtonSets().readSnapshot(reader);
            super.game.requireGameData().readSnapshot(reader);

            if (reader.readPresence(strengths, "unit strength table")) {
                reader.readInts(strengths.getLiveStrengths());
            }

            reader.readInts(damage.getFleeDistances());
            reader.readInts(damage.getDamageMultipliers());
            reader.readInts(costs.getMineralCosts());
            reader.readInts(costs.getGasCosts());
            reader.readInts(costs.getSupplyCosts());

            if (reader.readPresence(visibility, "map visibility")) {
                int keptFlags = visibility.getCheatFlags() & GameCheats.KEPT_FLAGS;

                visibility.setCheatFlags((reader.readInt() & ~GameCheats.KEPT_FLAGS) | keptFlags);
            }
        }

        /**
         * Writes the local values of this part into the local section of a state snapshot.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
            PlayerColorRows rows = super.game.getPlayerTable().getPlayerColorRows();

            super.game.getLocalClient().getStatTextOverrides().writeLocalSnapshot(writer);
            writer.writeInt(super.game.getGameContext().getVisibleFogLevel());

            if (writer.writePresence(rows)) {
                rows.writeSnapshot(writer);
            }
        }

        /**
         * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the local section ends early or its values do not fit this part
         */
        @Override
        public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            PlayerColorRows rows = super.game.getPlayerTable().getPlayerColorRows();

            super.game.getLocalClient().getStatTextOverrides().readLocalSnapshot(reader);
            super.game.getGameContext().setVisibleFogLevel(reader.readInt());

            if (reader.readPresence(rows, "player color rows")) {
                rows.readSnapshot(reader);
            }
        }

        /**
         * Computes the state hash of the state.
         *
         * @return the state hash
         */
        @Override
        public long computeStateHash() {
            StateHash hash = new StateHash();
            GameSpeed speed = this.findSpeed();
            UnitStrengthTable strengths = super.game.getUnitStrengthTable();
            UnitDamage damage = super.game.getUnitDamage();
            CostTests costs = super.game.getCostTests();
            MapVisibility visibility = this.findVisibility();

            super.game.getEngineGame().getContent().contributeStateHash(hash, StateScope.SHARED);
            hash.mixBoolean(speed != null);

            if (speed != null) {
                speed.contributeStateHash(hash);
            }

            if (strengths != null) {
                hash.mixArray(strengths.getLiveStrengths());
            }

            hash.mixArray(damage.getFleeDistances());
            hash.mixArray(damage.getDamageMultipliers());
            hash.mixArray(costs.getMineralCosts());
            hash.mixArray(costs.getGasCosts());
            hash.mixArray(costs.getSupplyCosts());
            hash.mix(visibility == null ? 0 : visibility.getCheatFlags() & ~GameCheats.KEPT_FLAGS);

            return hash.getValue();
        }
    }

    /**
     * The plugin's state in its save form.
     */
    private static final class PluginSubject extends GameSubject {
        private final @NotNull ScriptSimulationPlugin plugin;

        private PluginSubject(@NotNull Game game, @NotNull ScriptSimulationPlugin plugin) {
            super(game);

            this.plugin = plugin;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.plugin.writeSaveForm(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.plugin.readSaveForm(reader);
        }

        /**
         * Computes the state hash of the state.
         *
         * @return the state hash
         */
        @Override
        public long computeStateHash() {
            StateHash hash = new StateHash();

            this.plugin.contributeStateHash(hash, StateScope.SHARED);

            return hash.getValue();
        }
    }

    /**
     * Checks the format of a state part and the versions that saved it against the script host of a started game, before the game reads
     * anything of the saved game.
     *
     * @param part the bytes of the part
     * @param host the script host of the started game
     * @throws IOException if the part ends early, has another format, or was saved by another version of SC:R Enhanced or SC4J
     */
    static void checkSaver(byte @NotNull [] part, @NotNull ScriptHost host) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(part))) {
            readSaver(input, host);
        } catch (EOFException exception) {
            throw Exceptions.newIOException(exception, "The saved game's script state ends early.");
        }
    }

    /**
     * Reads the format and the versions at the start of a state part and checks them against a script host.
     *
     * @throws IOException if the input ends early, the format differs, or the versions differ from those of the host
     */
    private static void readSaver(@NotNull DataInputStream input, @NotNull ScriptHost host) throws IOException {
        int format = input.readInt();

        if (format != FORMAT) {
            throw Exceptions.newIOException("The saved game's script state has the format {0}; this is {1}.", format, FORMAT);
        }

        String modVersion = input.readUTF();
        String engineVersion = input.readUTF();

        if (!modVersion.equals(host.getModVersion()) || !engineVersion.equals(host.getEngineVersion())) {
            throw Exceptions.newIOException("The saved game's script was saved by SC:R Enhanced {0} on SC4J {1}; this is {2} on {3}.",
                                            modVersion, engineVersion, host.getModVersion(), host.getEngineVersion());
        }
    }

    /**
     * Reads the capacity of a saved pool and checks it against the capacity of the started game.
     *
     * @throws IOException if the input ends early or the capacity differs from the expected one
     */
    private static void readCapacity(@NotNull DataInputStream input, int expected, @NotNull String kind) throws IOException {
        int capacity = input.readInt();

        if (capacity != expected) {
            throw Exceptions.newIOException("The saved game has {0} {1} slots; the started game has {2}.", capacity, kind, expected);
        }
    }

    private static @NotNull GameFrame requireFrame(@NotNull Game game) {
        GameFrame frame = game.getFrame();

        if (frame == null) {
            throw Exceptions.newIllegalStateException("The game has no frame loop.");
        }

        return frame;
    }


    private final @NotNull ScriptSimulationPlugin plugin;
    private final @NotNull Game game;

    /**
     * Creates a {@link ScriptSaveState} instance for a plugin.
     *
     * @param plugin the plugin
     * @param game   the plugin's game
     */
    ScriptSaveState(@NotNull ScriptSimulationPlugin plugin, @NotNull Game game) {
        this.plugin = plugin;
        this.game   = game;
    }

    /**
     * Captures the state part.
     *
     * @return the bytes of the part
     * @throws IllegalStateException if the state refers to an object that cannot be saved
     */
    byte @NotNull [] capture() {
        MapScript script = this.plugin.getScript();
        ScriptHost host = script.getHost();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(FORMAT);
            output.writeUTF(host.getModVersion());
            output.writeUTF(host.getEngineVersion());
            output.write(script.computeSaveIdentity());

            script.writeSavedGraphics(output);
            StateSnapshot.capture(new TableSubject(this.game)).write(output);

            byte[] trailing = this.captureTrailing();

            output.writeInt(trailing.length);
            output.write(trailing);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        return bytes.toByteArray();
    }

    /**
     * Reads the leading block of the state part: checks the format, the versions ({@link #checkSaver}) and the map script's digest, replays the
     * graphics log and the played sound files, and restores the tables.
     *
     * @param part the bytes of the part
     * @return the trailing block, which {@link #readTrailing} reads after the trailer
     * @throws IOException if the part is malformed, of another format, version or build, or does not fit the game
     */
    byte @NotNull [] readLeading(byte @NotNull [] part) throws IOException {
        MapScript script = this.plugin.getScript();
        ScriptHost host = script.getHost();

        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(part))) {
            readSaver(input, host);

            byte[] expectedIdentity = script.computeSaveIdentity();
            byte[] identity = new byte[expectedIdentity.length];

            input.readFully(identity);

            if (!Arrays.equals(identity, expectedIdentity)) {
                throw Exceptions.newIOException("The saved game's script was saved by another build of SC:R Enhanced {0}.", host.getModVersion());
            }

            script.replaySavedGraphics(input);
            StateSnapshot.read(input).restore(new TableSubject(this.game));

            int trailingSize = input.readInt();

            if (trailingSize < 0 || trailingSize > input.available()) {
                throw Exceptions.newIOException("The saved game's script state holds a trailing block of {0} bytes.", trailingSize);
            }

            byte[] trailing = new byte[trailingSize];

            input.readFully(trailing);

            if (input.read() >= 0) {
                throw Exceptions.newIOException("The saved game's script state has bytes after its end.");
            }

            return trailing;
        } catch (EOFException exception) {
            throw Exceptions.newIOException(exception, "The saved game's script state ends early.");
        }
    }

    /**
     * Reads the trailing block of the state part ({@link #readLeading}): sets the generations of the pools and the bullet storage, then restores
     * the plugin's state.
     *
     * @param trailing the trailing block
     * @throws IOException if the block is malformed, an allocated unit's generation differs, or the state does not fit the game
     */
    void readTrailing(byte @NotNull [] trailing) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(trailing))) {
            this.readGenerations(input);
            StateSnapshot.read(input).restore(new PluginSubject(this.game, this.plugin));

            if (input.read() >= 0) {
                throw Exceptions.newIOException("The saved game's script state has bytes after its end.");
            }
        } catch (EOFException exception) {
            throw Exceptions.newIOException(exception, "The saved game's script state ends early.");
        }
    }

    /**
     * Captures the trailing block: the generations and the plugin's state.
     */
    private byte @NotNull [] captureTrailing() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            this.writeGenerations(output);
            StateSnapshot.capture(new PluginSubject(this.game, this.plugin)).write(output);
        }

        return bytes.toByteArray();
    }

    /**
     * Writes the generation of every slot of the unit, sprite and image pools, and the generation and the held flag of every entry of the bullet
     * storage.
     */
    private void writeGenerations(@NotNull DataOutputStream output) throws IOException {
        UnitPool units = this.game.getUnitSystem().requireUnitPool();
        SpritePool sprites = this.game.getSpriteSystem().requireSpritePool();
        SpriteImagePool images = this.game.getSpriteSystem().requireImagePool();
        ProjectilePhase.Context bullets = requireFrame(this.game).getProjectiles();

        output.writeInt(units.getCapacity());

        for (int poolIndex = 1; poolIndex <= units.getCapacity(); poolIndex++) {
            output.writeInt(units.getGeneration(poolIndex));
        }

        output.writeInt(sprites.getCapacity());

        for (int poolIndex = 0; poolIndex < sprites.getCapacity(); poolIndex++) {
            output.writeInt(sprites.getGeneration(poolIndex));
        }

        output.writeInt(images.getCapacity());

        for (int poolIndex = 0; poolIndex < images.getCapacity(); poolIndex++) {
            output.writeInt(images.getGeneration(poolIndex));
        }

        output.writeLong(bullets.getGeneration());
        output.writeInt(bullets.getCapacity());

        for (int index = 0; index < bullets.getCapacity(); index++) {
            ProjectilePhase.Bullet bullet = bullets.getBullet(index);

            output.writeLong(bullet.getGeneration());
            output.writeBoolean(bullet.isHeld());
        }
    }

    /**
     * Reads the generations and the held flags of the bullets ({@link #writeGenerations}): an allocated unit slot must keep its saved generation,
     * every other slot takes it.
     *
     * @throws IOException if the input ends early, a capacity differs, or an allocated unit's generation differs
     */
    private void readGenerations(@NotNull DataInputStream input) throws IOException {
        UnitPool units = this.game.getUnitSystem().requireUnitPool();
        SpritePool sprites = this.game.getSpriteSystem().requireSpritePool();
        SpriteImagePool images = this.game.getSpriteSystem().requireImagePool();
        ProjectilePhase.Context bullets = requireFrame(this.game).getProjectiles();

        readCapacity(input, units.getCapacity(), "unit");

        for (int poolIndex = 1; poolIndex <= units.getCapacity(); poolIndex++) {
            int generation = input.readInt();

            if (!units.isAllocated(poolIndex)) {
                units.setGeneration(poolIndex, generation);
            } else if (units.getGeneration(poolIndex) != generation) {
                throw Exceptions.newIOException("The saved unit slot {0} has the generation {1}; the loaded unit has {2}.",
                                                poolIndex, generation, units.getGeneration(poolIndex));
            }
        }

        readCapacity(input, sprites.getCapacity(), "sprite");

        for (int poolIndex = 0; poolIndex < sprites.getCapacity(); poolIndex++) {
            sprites.setGeneration(poolIndex, input.readInt());
        }

        readCapacity(input, images.getCapacity(), "image");

        for (int poolIndex = 0; poolIndex < images.getCapacity(); poolIndex++) {
            images.setGeneration(poolIndex, input.readInt());
        }

        bullets.setGeneration(input.readLong());
        readCapacity(input, bullets.getCapacity(), "bullet");

        for (int index = 0; index < bullets.getCapacity(); index++) {
            ProjectilePhase.Bullet bullet = bullets.getBullet(index);

            bullet.setGeneration(input.readLong());
            bullet.setHeld(input.readBoolean());
        }
    }
}
