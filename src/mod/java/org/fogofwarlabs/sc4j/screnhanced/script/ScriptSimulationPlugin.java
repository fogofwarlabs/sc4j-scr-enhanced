package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationDecision;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SpriteCreatedEvent;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.UnitDiedEvent;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameContext;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.screnhanced.graphics.*;
import org.fogofwarlabs.sc4j.screnhanced.save.ExtendedSaveLayout;
import org.fogofwarlabs.sc4j.screnhanced.save.ExtendedSaveState;
import org.fogofwarlabs.sc4j.screnhanced.script.inspector.ScriptGameInspector;
import org.fogofwarlabs.sc4j.screnhanced.script.runtime.ScriptRuntime;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs the script package of one game's scenario in the game's simulation.
 * <p>
 * The plugin creates the {@link ScriptRuntime} with the game API, the map's resources and a seed from the game's setup seed, the same on every
 * machine and in every replay, and starts it at the first frame start. The runtime writes to the SC:R Enhanced log, and its log output also goes
 * to the client's DevTools console ({@link ScriptGameInspector}). The runtime runs on the release build of the script host; at the first frame
 * start, when the game type is known, it moves to the debug build only if the console's server runs and the game is a single-player game or a
 * replay ({@link ScriptGameInspector#isDebuggable}); a live multiplayer game runs the release build. A game loaded from a saved game runs the
 * build its saved state was made on, since the machine's memory of one build does not fit the other.
 * <p>
 * The events of the game go into the runtime's queue with their frame, the events from before the first frame (the units the map and the
 * game start create) as well, and the runtime delivers them at the next frame start, before the triggers. A frame start whose frame number
 * did not advance runs no script while the Pause command of the game menu holds the game, when the triggers do not run either, and runs it
 * with the same frame number while Pause Game holds the game, when the triggers run. Decisions go to the runtime at once. The mod commands of
 * the players go to the runtime, which joins the script commands into values and delivers them at the next frame start. After each frame start
 * the script commands the script submitted go to the local player's outgoing turn ({@link ScriptRuntime#submitCommands}); the game's
 * {@link ScriptInputPlugin} sends those of the local code at once.
 * <p>
 * The classic image graphics of the game draw the image graphics the script replaces ({@link #getImageReplacements()}), and the classic terrain
 * graphics the terrain pictures it replaces ({@link #getTerrainReplacements()}); every frame start first forgets the image replacements of units
 * whose slot was freed. The classic console of the game merges the console settings of the script ({@link #getConsoleSettings()}). The
 * adjustments of the simulation answer with the stats the script gives single units ({@link ScriptRuntime#getUnitStats()}).
 * <p>
 * The plugin's state is part of the game's state snapshot ({@link #writeSnapshot}): the runtime writes the machine's memory, which holds the
 * state of shared and of local code, and the state of the game binding, whose graphics it writes as numbers valid in this process; the
 * snapshot serves a restore of the game in the same process only. The game's state hash covers the shared state of the runtime outside the
 * machine ({@link #contributeStateHash}); the machine's memory is left out. The runtime closes with the plugin ({@link #close()}).
 * <p>
 * Once the script started, the game can be saved in the extended layout ({@link ExtendedSaveLayout}), with the script's source and its state
 * as trailer parts ({@link #createSaveParts}); a game whose script stopped saves without the machine's memory. A game loaded from such a file
 * gets a plugin that waits for its state ({@link #createLoaded}): until the saved state is read ({@link #readSavedState}) it runs no frame,
 * hears no event, decides nothing and takes no mod command. The replay of a loaded game is not recorded, nor the replay of a game that was
 * saved: a replay holds no Save Game command, while the save changes the game and the script hears it.
 */
public final class ScriptSimulationPlugin implements ScrSimulationPlugin, SnapshotContributor, StateHashContributor, ImageReplacementSource,
                                                     TerrainReplacementSource, ConsoleSettingsSource, ExtendedSaveState {
    /**
     * Creates a {@link ScriptSimulationPlugin} instance of a game loaded from a saved game, which waits for its saved state
     * ({@link #readSavedState}).
     *
     * @param host          the script host of the run, which creates the script machine and holds the DevTools console of the run's games
     * @param game          the game
     * @param scriptPackage the script package of the saved game's source part
     * @param resources     the resources of the map the saved game was played on
     * @param sourceSection the saved game's source part ({@link ExtendedSaveLayout#SOURCE_PART})
     * @return the created {@link ScriptSimulationPlugin} instance
     */
    public static @NotNull ScriptSimulationPlugin createLoaded(@NotNull ScriptHost host, @NotNull Game game,
                                                               @NotNull ScriptPackage scriptPackage, @NotNull ScriptResources resources,
                                                               byte @NotNull [] sourceSection) {
        ScriptSimulationPlugin plugin = new ScriptSimulationPlugin(host, game, scriptPackage, resources, sourceSection);

        plugin.awaitingState = true;

        return plugin;
    }


    private final @NotNull Game game;
    private final @NotNull ScriptGameInspector inspector;
    private final @NotNull ScriptRuntime runtime;
    /**
     * The source part of the game's saved games ({@link ExtendedSaveLayout#SOURCE_PART}).
     */
    private final byte @NotNull [] sourceSection;

    private boolean started;
    private int lastFrame;

    /**
     * Whether the game was saved ({@link #createSaveParts}), so its replay is not recorded.
     */
    private boolean saved;

    /**
     * Whether the plugin of a loaded game waits for its saved state ({@link #readSavedState}).
     */
    private boolean awaitingState;
    /**
     * The trailing block of the saved state between the two reads of a load, {@code null} otherwise.
     */
    private byte @Nullable [] pendingState;

    /**
     * Creates a {@link ScriptSimulationPlugin} instance whose script has not started.
     *
     * @param host          the script host of the run, which creates the script machine and holds the DevTools console of the run's games
     * @param game          the game
     * @param scriptPackage the script package of the game's scenario
     * @param resources     the resources of the game's map
     * @param sourceSection the source part of the game's saved games, as a replay stores the script trailer ({@link ScriptStorageUtils#createReplaySection})
     */
    public ScriptSimulationPlugin(@NotNull ScriptHost host, @NotNull Game game,
                                  @NotNull ScriptPackage scriptPackage, @NotNull ScriptResources resources, byte @NotNull [] sourceSection) {
        this.game          = game;
        this.inspector     = host.getInspector();
        this.runtime       = ScriptRuntime.create(host,
                                                  scriptPackage, game, resources,
                                                  Integer.toUnsignedLong(game.getSetup().getSeed()), ScriptRuntime.STEP_LIMIT,
                                                  this.inspector.createLogOutput(game));
        this.sourceSection = sourceSection.clone();

        this.started   = false;
        this.lastFrame = 0;

        this.saved = false;

        this.awaitingState = false;
        this.pendingState  = null;
    }

    /**
     * @return the script runtime of the game's script package
     */
    public @NotNull ScriptRuntime getRuntime() {
        return this.runtime;
    }

    /**
     * @return the image graphics the script replaces, the same instance for the whole game
     */
    @Override
    public @NotNull ImageReplacements getImageReplacements() {
        return this.runtime.getImageReplacements();
    }

    /**
     * @return the terrain pictures the plugin replaces, the same instance for the whole game
     */
    @Override
    public @NotNull TerrainReplacements getTerrainReplacements() {
        return this.runtime.getTerrainReplacements();
    }

    /**
     * @return the console settings of the plugin, the same instance for the whole game
     */
    @Override
    public @NotNull ConsoleSettings getConsoleSettings() {
        return this.runtime.getConsoleSettings();
    }


    /**
     * Called once per frame when the frame's trigger step runs, before the triggers, with the random generator enabled as for the triggers; the
     * trigger step also runs while the game is paused.
     * <p>
     * Forgets the image replacements of units whose slot was freed. The first call moves the runtime to the debug build when the DevTools
     * console may debug the game ({@link ScriptGameInspector#isDebuggable}) and starts the script. The first call, a call whose frame number
     * advanced and a call while Pause Game holds the game run the script's frame. Every call then runs the code of the client's DevTools console
     * ({@link ScriptGameInspector#onFrameStarted}), hands the waiting script commands to the game's mod command submitter, which drops them in a
     * replay or for an observer, plays the sounds the script's local code played since the previous call, and applies the map tile changes the
     * script queued. A plugin that waits for its saved state does nothing.
     */
    @Override
    public void onFrameStarted() {
        if (this.awaitingState) {
            return;
        }

        int frame = this.game.getCurrentFrame();
        boolean first = !this.started;
        ScrTriggerContext triggers = this.game.getTriggerContext();
        boolean triggerPaused = triggers != null && triggers.getPhaseGate() != 0 && triggers.getTriggersEnabledWhileGated() != 0;

        this.runtime.getImageReplacements().removeFreedUnits();

        if (first) {
            this.started = true;

            if (this.inspector.isDebuggable(this.game)) {
                this.runtime.useDebugBuild();
            }

            this.runtime.start();
        }

        if (first || frame != this.lastFrame || triggerPaused) {
            this.lastFrame = frame;

            this.runtime.runFrame(frame);
        }

        this.inspector.onFrameStarted(this.game, this.runtime);
        this.runtime.submitCommands(this.game.getInterfaceLink().getModCommandSubmitter());
        this.runtime.playLocalSounds();
        this.runtime.applyTerrainChanges();
    }

    /**
     * Called when something happens in the simulation, from inside the routine where it happens.
     * <p>
     * A unit's death and a sprite an iscript created go to the image replacements, which give the remains their graphics
     * ({@link ImageReplacements#onUnitDied}, {@link ImageReplacements#onSpriteCreated}). The event goes into the runtime's queue with the current
     * frame. A plugin that waits for its saved state ignores the event.
     *
     * @param event the event; its kind is its class
     */
    @Override
    public void onEvent(@NotNull SimulationEvent event) {
        if (this.awaitingState) {
            return;
        }

        if (event instanceof UnitDiedEvent died) {
            this.runtime.getImageReplacements().onUnitDied(died.getUnit().getUnit());
        } else if (event instanceof SpriteCreatedEvent created) {
            this.runtime.getImageReplacements().onSpriteCreated(created.getSprite(), created.getSourceSprite());
        }

        this.runtime.queueEvent(event, this.game.getCurrentFrame());
    }

    /**
     * Called at a decision point of a simulation routine, which continues with the values the plugins leave in the decision; the plugins decide
     * in extension order, each on the values the previous one left.
     * <p>
     * The script's decision hooks decide with the game read-only; a plugin that waits for its saved state leaves the decision as it is.
     *
     * @param decision the decision; its kind is its class
     */
    @Override
    public void decide(@NotNull SimulationDecision decision) {
        if (!this.awaitingState) {
            this.runtime.decide(decision);
        }
    }

    /**
     * Adjusts the maximum range of a unit's weapon after the native bonuses (the Bunker, the range upgrades and the heroes), wherever the
     * simulation reads the range: the attack range tests, the target searches and the spell ranges of weapons.
     * <p>
     * The unit's weapon range bonus is added.
     *
     * @param unit   the attacking unit or turret
     * @param weapon the weapons.dat entry
     * @param range  the range in pixels
     * @return the range in pixels, compared unsigned
     */
    @Override
    public int adjustWeaponRange(@NotNull Unit unit, int weapon, int range) {
        return this.runtime.getUnitStats().adjustWeaponRange(unit, range);
    }

    /**
     * Adjusts a movement speed of a unit after its speed modifiers (the speed upgrades, Stim Packs and Ensnare): the {@code flingy.dat} top speed
     * when the unit's movement fields are recalculated, and the speed each iscript {@code move} instruction gives a unit that its iscript moves,
     * which also makes the top speed sampled from its Walking animation.
     * <p>
     * The unit's speed percentage applies.
     *
     * @param unit  the unit
     * @param speed the speed in {@code 1/256} pixels per frame
     * @return the speed in {@code 1/256} pixels per frame
     */
    @Override
    public int adjustMovementSpeed(@NotNull Unit unit, int speed) {
        return this.runtime.getUnitStats().adjustSpeed(unit, speed);
    }

    /**
     * Adjusts the acceleration of a unit after its speed modifiers, when the unit's movement fields are recalculated.
     * <p>
     * The unit's speed percentage applies.
     *
     * @param unit         the unit
     * @param acceleration the {@code flingy.dat} acceleration after the speed modifiers
     * @return the acceleration, a WORD
     */
    @Override
    public int adjustAcceleration(@NotNull Unit unit, int acceleration) {
        return this.runtime.getUnitStats().adjustSpeed(unit, acceleration);
    }

    /**
     * Adjusts the maximum hit points of a unit, wherever the game reads the maximum of a unit: the hit point limit, completion, repair,
     * construction, the percentages of the triggers and the display.
     * <p>
     * The unit's own maximum hit points replace those of its type.
     *
     * @param unit             the unit
     * @param maximumHitPoints the {@code units.dat} hit points of the unit's type in {@code 1/256} points
     * @return the maximum hit points in {@code 1/256} points
     */
    @Override
    public int adjustMaximumHitPoints(@NotNull Unit unit, int maximumHitPoints) {
        return this.runtime.getUnitStats().adjustMaximumHitPoints(unit, maximumHitPoints);
    }

    /**
     * Called when a mod command of a player runs, at its place in the command stream of the frame. The player is the record the command's issuer
     * resolved to, the issuing player's own record also in a team game, where the other commands of every member act for the team's leader. A
     * live game queues the mod commands of the local player through the game's mod command submitter
     * ({@link InterfaceLink#getModCommandSubmitter()}).
     * <p>
     * The data goes to the runtime with the slot of the player ({@link ScriptRuntime#queueModCommand}); the data of a player without a slot, and
     * any data while the plugin waits for its saved state, is ignored.
     *
     * @param player the issuing player's record
     * @param data   the command data, which every plugin of the game receives; the plugin does not change it
     */
    @Override
    public void onModCommand(@NotNull Player player, byte @NotNull [] data) {
        if (this.awaitingState) {
            return;
        }

        int slot = this.findSlot(player);

        if (slot >= 0) {
            this.runtime.queueModCommand(slot, data);
        }
    }

    /**
     * Tells whether the game can be saved while this plugin runs it; a game is saved only when every plugin allows it
     * ({@link Game#isSaveAllowed()}), so a plugin whose state a saved game would lose returns {@code false}. A plugin's state can go into a saved
     * game through the parts a saved-game layout adds ({@link SaveLayout#createModParts}). The SC:R mod asks when it offers a save, when it sends
     * a save command, when it writes a saved game and when it loads one ({@link SaveGameUtils#read}).
     * <p>
     * The game can be saved once the script started, and loaded while the plugin waits for its saved state; the runtime must be open.
     *
     * @return {@code true} if the game can be saved, {@code false} otherwise
     */
    @Override
    public boolean allowsSave() {
        return !this.runtime.isClosed() && (this.started || this.awaitingState);
    }

    /**
     * Tells whether the replay of the live game is recorded while this plugin runs it; a replay is recorded only when every plugin allows it
     * ({@link Game#isReplayAllowed()}), so a plugin whose game a replay would not play back returns {@code false}. The SC:R mod asks when it
     * writes the replay of a live game.
     * <p>
     * The replay of a game loaded from a saved game ({@link GameSetup#getSavedGameStart()}) is not recorded, nor the replay of a game that was
     * saved ({@link #createSaveParts}).
     *
     * @return {@code true} if the replay is recorded, {@code false} otherwise
     */
    @Override
    public boolean allowsReplay() {
        return this.game.getSetup().getSavedGameStart() == null && !this.saved;
    }

    /**
     * Creates the tagged trailer parts of the plugin's state, before anything of the game is written or changed.
     * <p>
     * Marks the game as saved, so its replay is not recorded ({@link #allowsReplay()}): the save goes on and changes the game even if the parts
     * cannot be created. Creates the source part ({@link ExtendedSaveLayout#SOURCE_PART}) and the state part ({@link ExtendedSaveLayout#STATE_PART},
     * {@link ScriptSaveState}).
     *
     * @param context the running game
     * @return the parts by tag, in file order
     * @throws IllegalStateException if the script did not start, the runtime is closed or runs a call, or the state refers to an unsavable object
     */
    @Override
    public @NotNull Map<@NotNull String, byte @NotNull []> createSaveParts(@NotNull SaveGameContext context) {
        if (!this.allowsSave() || this.awaitingState) {
            throw Exceptions.newIllegalStateException("The script of the game cannot be saved now.");
        }

        this.saved = true;

        Map<String, byte[]> parts = new LinkedHashMap<>();

        parts.put(ExtendedSaveLayout.SOURCE_PART, this.sourceSection.clone());
        parts.put(ExtendedSaveLayout.STATE_PART, new ScriptSaveState(this, this.game).capture());

        return parts;
    }

    /**
     * Reads the parts of the state that the pool parts of a saved game depend on, after the game structure, the random state and the local
     * relations and before the pool parts.
     * <p>
     * Reads the leading block of the state part ({@link ScriptSaveState#readLeading}) and keeps the trailing block for {@link #readSavedState}.
     *
     * @param context   the started game
     * @param statePart the data of the saved game's state part ({@link ExtendedSaveLayout#STATE_PART})
     * @throws IOException if the part is malformed or does not fit the started game, or the plugin waits for no saved state
     */
    @Override
    public void readSavedTables(@NotNull SaveGameContext context, byte @NotNull [] statePart) throws IOException {
        if (!this.awaitingState || this.pendingState != null) {
            throw Exceptions.newIOException("The script of the started game takes no saved state.");
        }

        this.pendingState = new ScriptSaveState(this, this.game).readLeading(statePart);
    }

    /**
     * Reads the rest of the state after the trailer, before the completed Pylons join the provider list.
     * <p>
     * Reads the trailing block of the state part ({@link ScriptSaveState#readTrailing}); the plugin then runs the script again.
     *
     * @param context the started game
     * @throws IOException if the state does not fit the started game, or the plugin read no leading block
     */
    @Override
    public void readSavedState(@NotNull SaveGameContext context) throws IOException {
        byte[] trailing = this.pendingState;

        if (trailing == null) {
            throw Exceptions.newIOException("The script of the started game read no saved tables.");
        }

        new ScriptSaveState(this, this.game).readTrailing(trailing);

        this.awaitingState = false;
        this.pendingState  = null;
    }

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     * <p>
     * Returns {@code true} while the script runtime is open.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        return !this.runtime.isClosed();
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or
     * changes only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and
     * writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for another
     * capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads this part's state, the game binding's state and the units its queued events name, and changes only memos of this part: the
     * records of the queued events and the numbers of the objects the replacements refer to ({@link SnapshotReferences}). The script runtime must
     * be ready ({@link ScriptRuntime#canCaptureConcurrently()}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return this.runtime.canCaptureConcurrently();
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the script started and the frame number of the last frame start that ran the script's frame, then the state of the runtime
     * ({@link ScriptRuntime#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.started);
        writer.writeInt(this.lastFrame);

        this.runtime.writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.started   = reader.readBoolean();
        this.lastFrame = reader.readInt();

        this.runtime.readSnapshot(reader);
    }

    /**
     * Writes the plugin's state for a saved game: whether the script started and the frame number of the last frame start that ran the
     * script's frame, then the save form of the runtime ({@link ScriptRuntime#writeSaveForm}).
     *
     * @param writer the writer of the state
     * @throws IllegalStateException if the runtime runs a call or the state refers to an object that cannot be saved
     */
    void writeSaveForm(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.started);
        writer.writeInt(this.lastFrame);

        this.runtime.writeSaveForm(writer);
    }

    /**
     * Reads the plugin's state back from a saved game ({@link #writeSaveForm}), replacing the current values.
     *
     * @param reader the reader of the state
     * @throws IOException if the state ends early or does not fit the plugin
     */
    void readSaveForm(@NotNull StateSnapshotReader reader) throws IOException {
        this.started   = reader.readBoolean();
        this.lastFrame = reader.readInt();

        this.runtime.readSaveForm(reader);
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes whether the script started and the frame number of the last frame start that ran the script's frame, then the shared state of
     * the runtime that the game's own state leaves out ({@link ScriptRuntime#contributeStateHash}), without the machine's memory.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixBoolean(this.started);
        hash.mix(this.lastFrame);

        this.runtime.contributeStateHash(hash, scope);
    }

    /**
     * Finds the slot of a player record in the game's player table.
     *
     * @return the slot id, or {@code -1} if no slot holds the record
     */
    private int findSlot(@NotNull Player player) {
        PlayerTable table = this.game.getPlayerTable();

        for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
            if (table.getPlayer(slot) == player) {
                return slot;
            }
        }

        return -1;
    }

    /**
     * Called at most once, when the owner of the game is done with it ({@link Game#closeSimulationPlugins()}): the client replaced the game with
     * another one, dropped it or closed; an engine replay player replaced the game by a restart or was closed
     * ({@link ReplayPlayer#close()}); or the creation of the game failed after the plugin was created. The
     * plugin releases what it holds; no other method is called afterwards. An owner that never closes the game, such as an engine replay player
     * that is never closed, never calls it.
     * <p>
     * Called outside the simulation, on the thread of the game's owner, after the game's last frame; not in the same order on every machine. The
     * plugin changes no game state here.
     * <p>
     * The script runtime closes.
     */
    @Override
    public void close() {
        this.runtime.close();
    }
}
