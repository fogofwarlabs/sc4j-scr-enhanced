package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.script.ScriptApiDefinition;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptPlainValueUtils;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalActionJournal;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrImages;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrButtonInput;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrDrawList;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationDecision;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.map.ScrTerrainChanges;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.screnhanced.graphics.*;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicMemory;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptContentExtension;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptButtonPress;
import org.fogofwarlabs.sc4j.screnhanced.script.input.ScriptLocalInput;
import org.fogofwarlabs.sc4j.screnhanced.script.sync.ScriptCommandMessage;
import org.fogofwarlabs.sc4j.screnhanced.script.sync.ScriptCommandOutbox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.IntPredicate;

/**
 * Binds a map script to one SC:R {@link Game}: the {@code core} global, the lower API of the game, and the shared, local and
 * read-only modes of its functions.
 * <p>
 * The namespaces of {@code core}, {@code game}, {@code player}, {@code unit}, {@code location}, {@code terrain}, {@code creep},
 * {@code sprite}, {@code image}, {@code bullet}, {@code vision}, {@code leaderboard}, {@code combat}, {@code ai}, {@code requirements},
 * {@code unitType}, {@code weaponType}, {@code flingyType}, {@code spriteType}, {@code imageType}, {@code upgradeType}, {@code techType},
 * {@code orderType}, {@code dat}, {@code events}, {@code command}, {@code resources}, {@code graphics}, {@code local}, {@code screen},
 * {@code world}, {@code ground}, {@code minimap}, {@code console}, {@code strings}, {@code messages}, {@code sound} and {@code buttons}, take
 * and return ids and raw values (hit points, shields and energy in {@code 1/256} units, supply in half units, DAT values as the tables hold
 * them) and plain records of them; a write takes the routine that the trigger action or the order system runs for it. A text that a routine
 * shows as a map string takes a registered map string ({@link #findStringIndex}). No function takes a callback.
 * <p>
 * Every function belongs to shared code, to local code or to both. The functions that change the game state ({@link #checkWritable()}) and
 * the frame's events and commands ({@link ScriptEventCore}, {@link ScriptCommandCore}, {@link #checkShared()}) work in shared code only; the
 * local information ({@link ScriptLocalCore}) and the drawing and screen of {@code core.screen} ({@link ScriptScreenCore},
 * {@link #checkLocal()}) in local code only; the reads, the presentation (the graphics replacements of {@link ScriptGraphicsCore}, the
 * console, the texts, the messages, the sounds, the player colours and the screen pixels) and {@code core.command.submit} anywhere. A call in
 * the wrong code throws a {@code TypeError}. While the game is read-only, as while a decision runs, the functions that change the game state
 * throw a {@code TypeError} as well.
 */
public final class ScriptGame {
    /**
     * The name of the lower API's global.
     */
    public static final @NotNull String CORE_NAME = "core";
    /**
     * The fog level of explored tiles that leaves the native level, half of the fog level of visible tiles.
     */
    public static final int NATIVE_EXPLORED_FOG_LEVEL = -1;

    /**
     * The number of switches of the trigger state.
     */
    private static final int SWITCH_COUNT = 256;
    /**
     * The string index of no map string, which an empty text takes.
     */
    private static final int NO_STRING_INDEX = 0;

    /**
     * Adds what the game binding keeps for each unit to the games of a definition: the unit stats, with the stat modifiers that apply them, and the
     * generations of the unit slots.
     *
     * @param definition the open definition builder
     */
    public static void extendDefinition(GameDefinition.@NotNull Builder definition) {
        ScriptUnitStats.extendDefinition(definition);
        ScriptUnitGenerations.extendDefinition(definition);
    }

    /**
     * Creates a {@link ScriptGame} instance for a game and defines the {@code core} namespace and its functions.
     *
     * @param work       the work scope that the image replacements prepare their sprite sheets in
     * @param definition the script API that the {@code core} namespace is added to
     * @param game       the game
     * @param resources  the resources of the map
     * @return the created {@link ScriptGame} instance
     */
    public static @NotNull ScriptGame create(@NotNull WorkScope work, @NotNull ScriptApiDefinition definition,
                                             @NotNull Game game, @NotNull ScriptResources resources) {
        ScriptNamespace core = definition.createNamespace(CORE_NAME);
        ScriptGame scriptGame = new ScriptGame(work, game);
        ScriptUnitCore unitCore = new ScriptUnitCore(scriptGame);
        ScriptSpriteCore spriteCore = new ScriptSpriteCore(scriptGame);
        ScriptGraphicsCore graphicsCore = new ScriptGraphicsCore(scriptGame, unitCore, spriteCore, resources);
        ScriptScreenCore screenCore = new ScriptScreenCore(scriptGame, scriptGame.screenPixels, graphicsCore);
        ScriptTextCore textCore = new ScriptTextCore(scriptGame);

        ScriptNamespace gameNamespace = core.createNamespace("game");

        scriptGame.defineGameFunctions(gameNamespace);
        new ScriptGameSettingsCore(scriptGame).define(gameNamespace);
        new ScriptPlayerCore(scriptGame).define(core.createNamespace("player"));
        unitCore.define(core.createNamespace("unit"));
        new ScriptLocationCore(scriptGame).define(core.createNamespace("location"));
        new ScriptTerrainCore(scriptGame, graphicsCore).define(core.createNamespace("terrain"));
        new ScriptCreepCore(scriptGame).define(core.createNamespace("creep"));
        spriteCore.defineSprites(core.createNamespace("sprite"));
        spriteCore.defineImages(core.createNamespace("image"));
        new ScriptBulletCore(scriptGame, unitCore, spriteCore).define(core.createNamespace("bullet"));
        new ScriptVisionCore(scriptGame).define(core.createNamespace("vision"));
        new ScriptLeaderboardCore(scriptGame).define(core.createNamespace("leaderboard"));
        new ScriptCombatCore(scriptGame).define(core.createNamespace("combat"));
        new ScriptAiCore(scriptGame).define(core.createNamespace("ai"));
        new ScriptRequirementCore(scriptGame, unitCore).define(core.createNamespace("requirements"));
        scriptGame.contentCore = ScriptTypeCore.define(scriptGame, graphicsCore, core);
        new ScriptDatCore(scriptGame).define(core.createNamespace("dat"));
        scriptGame.eventCore.define(core.createNamespace("events"));
        scriptGame.commandCore.define(core.createNamespace("command"));
        graphicsCore.defineResources(core.createNamespace("resources"));
        graphicsCore.defineGraphics(core.createNamespace("graphics"));
        scriptGame.localCore.define(core.createNamespace("local"));

        ScriptNamespace screen = core.createNamespace("screen");

        screenCore.defineDrawing(screen, ScrDrawList.Space.SCREEN);
        screenCore.defineScreen(screen);
        screenCore.defineDrawing(core.createNamespace("world"), ScrDrawList.Space.WORLD);
        screenCore.defineDrawing(core.createNamespace("ground"), ScrDrawList.Space.GROUND);
        screenCore.defineDrawing(core.createNamespace("minimap"), ScrDrawList.Space.MINIMAP);
        new ScriptConsoleCore(scriptGame, scriptGame.consoleSettings, graphicsCore).define(core.createNamespace("console"));
        textCore.defineStrings(core.createNamespace("strings"));
        textCore.defineMessages(core.createNamespace("messages"));
        scriptGame.soundCore.define(core.createNamespace("sound"), graphicsCore);
        new ScriptButtonCore(scriptGame).define(core.createNamespace("buttons"));

        scriptGame.screenCore   = screenCore;
        scriptGame.graphicsCore = graphicsCore;

        return scriptGame;
    }

    /**
     * Counts the image types that may take graphics: the native ones and the entries {@link ScriptContentExtension} reserved.
     */
    private static int countImageTypes(@NotNull Game game) {
        GameData gameData = game.getGameData();
        ScriptContentExtension.Entries entries = gameData == null ? null : ScriptContentExtension.findEntries(gameData.getAddedGraphics());

        return entries == null ? ScrImages.COUNT : entries.getFirstImage() + ScriptContentExtension.IMAGE_COUNT;
    }


    private final @NotNull Game game;

    private final @NotNull ImageReplacements imageReplacements;
    private final @NotNull TerrainReplacements terrainReplacements;
    private final @NotNull ConsoleSettings consoleSettings;
    private final @NotNull ScreenPixels screenPixels;
    private final @NotNull ScriptUnitStats unitStats;
    private final @NotNull ScriptUnitGenerations unitGenerations;
    private final @NotNull ScrTerrainChanges terrainChanges;

    private final @NotNull ScriptEventCore eventCore;
    private final @NotNull ScriptCommandCore commandCore;
    private final @NotNull ScriptLocalCore localCore;
    private final @NotNull ScriptSoundCore soundCore;
    private @Nullable ScriptScreenCore screenCore;
    private @Nullable ScriptContentCore contentCore;
    private @Nullable ScriptGraphicsCore graphicsCore;

    private final @NotNull Map<String, Integer> registeredTexts;
    /**
     * The numbers of the graphics, units and images the snapshots of the replacements refer to.
     */
    private final @NotNull SnapshotReferences snapshotReferences;

    /**
     * The kinds of the local player's camera input that local code blocks ({@code core.local}), which stay blocked after the script stops.
     */
    private final @NotNull Set<ScrCameraInput> blockedCameraInputs;
    /**
     * Whether key presses reach the local input hooks while the triggers pause the game ({@code core.local}), kept after the script stops.
     */
    private boolean keyInputWhilePaused;
    /**
     * Whether the pointer moves to the middle of the game screen when the triggers resume the game ({@code core.local}), kept after the script
     * stops.
     */
    private boolean pointerRecentredAtResume;

    /**
     * The fog level the world view draws explored tiles that are not visible at ({@code core.vision}), or
     * {@value #NATIVE_EXPLORED_FOG_LEVEL} for the native level.
     */
    private int exploredFogLevel;

    private boolean readOnly;
    private boolean local;
    private boolean typeRegistration;

    /**
     * Creates a {@link ScriptGame} instance without image replacements, screen pixels, events, commands, registered texts and blocked
     * camera input, without key input while the triggers pause the game, with the pointer recentred at their resume and the native fog
     * level of explored tiles, neither read-only nor local.
     *
     * @param work the work scope that the image replacements prepare their sprite sheets in
     * @param game the game
     */
    private ScriptGame(@NotNull WorkScope work, @NotNull Game game) {
        IntPredicate turning = imageTypeId -> {
            GameData gameData = game.getGameData();

            return gameData != null && gameData.getImageTypes().getGraphicTurns(imageTypeId) != 0;
        };

        this.game = game;

        this.imageReplacements   = new ImageReplacements(work,
                                                         () -> game.getUnitSystem().getUnitPool(), () -> game.getSpriteSystem().getSpritePool(),
                                                         game::getCurrentFrame, countImageTypes(game), turning);
        this.terrainReplacements = new TerrainReplacements();
        this.consoleSettings     = new ConsoleSettings();
        this.screenPixels        = new ScreenPixels(ClassicMemory.SCREEN_WIDTH, ClassicMemory.SCREEN_HEIGHT);
        this.unitStats           = game.getEngineGame().getSystem(ScriptUnitStats.KEY);
        this.unitGenerations     = game.getEngineGame().getSystem(ScriptUnitGenerations.KEY);
        this.terrainChanges      = new ScrTerrainChanges(game);

        this.eventCore    = new ScriptEventCore(this);
        this.commandCore  = new ScriptCommandCore(this);
        this.localCore    = new ScriptLocalCore(this);
        this.soundCore    = new ScriptSoundCore(this);
        this.screenCore   = null;
        this.contentCore  = null;
        this.graphicsCore = null;

        this.registeredTexts    = new HashMap<>();
        this.snapshotReferences = new SnapshotReferences();

        this.blockedCameraInputs      = EnumSet.noneOf(ScrCameraInput.class);
        this.keyInputWhilePaused      = false;
        this.pointerRecentredAtResume = true;

        this.exploredFogLevel = NATIVE_EXPLORED_FOG_LEVEL;

        this.readOnly         = false;
        this.local            = false;
        this.typeRegistration = false;
    }

    /**
     * @return the game
     */
    @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the map tile changes of {@code core.terrain}, the same instance for the whole game
     */
    @NotNull ScrTerrainChanges getTerrainChanges() {
        return this.terrainChanges;
    }

    /**
     * @return the image graphics the script replaces ({@code core.graphics}), the same instance for the whole game
     */
    public @NotNull ImageReplacements getImageReplacements() {
        return this.imageReplacements;
    }

    /**
     * @return the terrain pictures the script replaces ({@code core.terrain}), the same instance for the whole game
     */
    public @NotNull TerrainReplacements getTerrainReplacements() {
        return this.terrainReplacements;
    }

    /**
     * @return the console settings of the script ({@code core.console}), the same instance for the whole game
     */
    public @NotNull ConsoleSettings getConsoleSettings() {
        return this.consoleSettings;
    }

    /**
     * @return the classic screen pixels of the script ({@code core.screen}), the same instance for the whole game
     */
    public @NotNull ScreenPixels getScreenPixels() {
        return this.screenPixels;
    }

    /**
     * @return the stats the script gives single units ({@code core.unit}), the same instance for the whole game
     */
    @NotNull ScriptUnitStats getUnitStats() {
        return this.unitStats;
    }

    /**
     * @return the generations of the unit slots that the script sees ({@code core.unit}), the same instance for the whole game
     */
    @NotNull ScriptUnitGenerations getUnitGenerations() {
        return this.unitGenerations;
    }

    /**
     * @return the script commands that wait for the local player's outgoing turn ({@code core.command}), the same instance for the whole game
     */
    public @NotNull ScriptCommandOutbox getCommandOutbox() {
        return this.commandCore.getOutbox();
    }

    /**
     * Finds what the last completed render call drew ({@code core.screen}, {@code core.world}, {@code core.ground} and {@code core.minimap}).
     *
     * @return the draw list, or {@code null} if the last call drew nothing or no call completed
     */
    public @Nullable ScrDrawList findDrawList() {
        return this.requireScreenCore().findDrawList();
    }

    /**
     * Finds the sound file that a sound id of {@code core.sound.playResourceAt} plays.
     *
     * @param soundId the sound id of a played sound event
     * @return the sound file, or {@code null} for a sound id that no sound file took
     */
    public byte @Nullable [] findSoundFile(int soundId) {
        return this.soundCore.findSoundFile(soundId);
    }

    /**
     * Starts a render call: the drawing functions add to a new draw list until {@link #endRender(boolean)}.
     */
    public void beginRender() {
        this.requireScreenCore().beginRender();
    }

    /**
     * Ends a render call: its draw list becomes the drawn one, or is dropped and nothing is drawn.
     *
     * @param completed {@code true} to draw the call's list, {@code false} to drop it
     */
    public void endRender(boolean completed) {
        this.requireScreenCore().endRender(completed);
    }

    private @NotNull ScriptScreenCore requireScreenCore() {
        ScriptScreenCore screen = this.screenCore;

        if (screen == null) {
            throw Exceptions.newIllegalStateException("The script game has no screen functions.");
        }

        return screen;
    }

    /**
     * @return the registration of the image, sprite and flingy types
     * @throws IllegalStateException if the type functions are not defined yet
     */
    @NotNull ScriptContentCore requireContentCore() {
        ScriptContentCore content = this.contentCore;

        if (content == null) {
            throw Exceptions.newIllegalStateException("The script game has no type functions.");
        }

        return content;
    }

    /**
     * Returns the fog level the world view draws explored tiles that are not visible at ({@code core.vision}).
     *
     * @return the level, {@code 0} to {@code 255}, or {@value #NATIVE_EXPLORED_FOG_LEVEL} for the native level
     */
    public int getExploredFogLevel() {
        return this.exploredFogLevel;
    }

    /**
     * Sets the fog level the world view draws explored tiles that are not visible at.
     *
     * @param exploredFogLevel the level, {@code 0} to {@code 255}, or {@value #NATIVE_EXPLORED_FOG_LEVEL} for the native level
     */
    void setExploredFogLevel(int exploredFogLevel) {
        this.exploredFogLevel = exploredFogLevel;
    }

    /**
     * @param input a kind of the local player's camera input
     * @return {@code true} if {@code core.local.setCameraInputEnabled} blocks the input, also after the script stopped, {@code false} otherwise
     */
    public boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        return this.blockedCameraInputs.contains(input);
    }

    /**
     * Sets whether a kind of the local player's camera input is blocked; it stays as last set when the script stops.
     *
     * @param input   a kind of the local player's camera input
     * @param blocked {@code true} to block the input, {@code false} to let it move the camera
     */
    void setCameraInputBlocked(@NotNull ScrCameraInput input, boolean blocked) {
        if (blocked) {
            this.blockedCameraInputs.add(input);
        } else {
            this.blockedCameraInputs.remove(input);
        }
    }

    /**
     * Checks whether key presses reach the local input hooks while the triggers pause the game ({@code core.local.setKeyInputWhilePaused}).
     * The setting stays after the script stops.
     *
     * @return {@code true} if key presses reach the local input hooks while the triggers pause the game, {@code false} otherwise
     */
    public boolean isKeyInputWhilePaused() {
        return this.keyInputWhilePaused;
    }

    /**
     * Sets whether key presses reach the local input hooks while the triggers pause the game; it stays as last set when the script stops.
     *
     * @param keyInputWhilePaused {@code true} to deliver the key presses, {@code false} for none
     */
    void setKeyInputWhilePaused(boolean keyInputWhilePaused) {
        this.keyInputWhilePaused = keyInputWhilePaused;
    }

    /**
     * Checks whether the pointer moves to the middle of the game screen when the triggers resume the game
     * ({@code core.local.setPointerRecentredAtResume}). The setting stays after the script stops.
     *
     * @return {@code true} if the pointer moves to the middle of the game screen at the resume, {@code false} if it stays
     */
    public boolean isPointerRecentredAtResume() {
        return this.pointerRecentredAtResume;
    }

    /**
     * Sets whether the pointer moves to the middle of the game screen when the triggers resume the game; it stays as last set when the script
     * stops.
     *
     * @param pointerRecentredAtResume {@code true} to move the pointer, {@code false} to leave it where it is
     */
    void setPointerRecentredAtResume(boolean pointerRecentredAtResume) {
        this.pointerRecentredAtResume = pointerRecentredAtResume;
    }

    /**
     * @return {@code true} while the script may register types ({@code core.imageType.create} and the others), {@code false} otherwise
     */
    public boolean isTypeRegistration() {
        return this.typeRegistration;
    }

    /**
     * Sets whether the script may register types: while the main script loads and while {@code onStart} runs, the same on every machine.
     *
     * @param typeRegistration {@code true} while the script may register types
     */
    public void setTypeRegistration(boolean typeRegistration) {
        this.typeRegistration = typeRegistration;
    }

    /**
     * @return {@code true} if the {@code core} functions that change the game state throw, {@code false} otherwise
     */
    public boolean isReadOnly() {
        return this.readOnly;
    }

    /**
     * Sets whether the {@code core} functions that change the game state throw a {@code TypeError}.
     *
     * @param readOnly {@code true} to make the game read-only
     */
    public void setReadOnly(boolean readOnly) {
        this.readOnly = readOnly;
    }

    /**
     * @return {@code true} if local code runs, {@code false} if shared code runs
     */
    public boolean isLocal() {
        return this.local;
    }

    /**
     * Sets whether local code runs: the shared-only functions then throw a {@code TypeError} and the local-only functions work. The caller also
     * makes the game read-only.
     *
     * @param local {@code true} while local code runs
     */
    public void setLocal(boolean local) {
        this.local = local;
    }

    /**
     * Checks whether local code runs again after a restore of the game: the game's local action journal replays the local input or local frame
     * that ran it ({@link LocalActionJournal#isReplaying()}). Local code then rebuilds its own state as on the first run, but its effects outside
     * the script are held back: it submits no script command, moves no screen, sends no pause request and changes no button set.
     *
     * @return {@code true} if local code runs again with its effects held back, {@code false} otherwise
     */
    public boolean isEffectsHeldBack() {
        return this.local && this.getLocalActions().isReplaying();
    }

    /**
     * @return the local action journal of the game's engine game, which keeps the local calls of the script between frames for a restore
     */
    public @NotNull LocalActionJournal getLocalActions() {
        return this.game.getEngineGame().getLocalActions();
    }

    /**
     * @return the instruction limit of the iscripts that a write runs, that of the current frame
     * @throws IllegalStateException if the game has no frame
     */
    int getInstructionLimit() {
        return this.game.requireFrame().getInstructionLimit();
    }

    /**
     * @return the unit pool of the game
     * @throws IllegalStateException if the game has no unit pool
     */
    @NotNull UnitPool getUnitPool() {
        return this.game.getUnitSystem().requireUnitPool();
    }

    /**
     * @return the map of the game
     * @throws ScriptRefusalException if the map has no tile flags
     */
    @NotNull GameMap requireTileFlags() {
        GameMap map = this.game.getMap();

        if (!map.hasTileFlags()) {
            throw ScriptRefusalException.newTypeError("The map has no tile flags.");
        }

        return map;
    }

    /**
     * @return the terrain contours the game has now
     * @throws ScriptRefusalException if the game has no pathing regions
     */
    @NotNull TerrainContours requireTerrainContours() {
        TerrainContours contours = this.game.getPathSystem().getTerrainContours();

        if (contours == null) {
            throw ScriptRefusalException.newTypeError("The game has no pathing regions.");
        }

        return contours;
    }

    /**
     * @return the trigger context of the game
     * @throws ScriptRefusalException if the game has no trigger context
     */
    @NotNull ScrTriggerContext requireTriggerContext() {
        ScrTriggerContext context = this.game.getTriggerContext();

        if (context == null) {
            throw ScriptRefusalException.newTypeError("The game has no trigger state.");
        }

        return context;
    }


    /**
     * Checks that shared code runs, which alone changes the game state, and that the game is not read-only.
     *
     * @throws ScriptRefusalException if local code runs or the game is read-only
     */
    void checkWritable() {
        this.checkShared();

        if (this.readOnly) {
            throw ScriptRefusalException.newTypeError("The game state cannot change here: the game is read-only.");
        }
    }

    /**
     * Checks that shared code runs.
     *
     * @throws ScriptRefusalException if local code runs
     */
    void checkShared() {
        if (this.local) {
            throw ScriptRefusalException.newTypeError("This function works only in shared code, not in local code.");
        }
    }

    /**
     * Checks that local code runs, which alone reads the local information.
     *
     * @throws ScriptRefusalException if no local code runs
     */
    void checkLocal() {
        if (!this.local) {
            throw ScriptRefusalException.newTypeError("This function works only in local code: onLocalFrame, onRender and the local input hooks.");
        }
    }

    /**
     * Finds the local player: the local player of the trigger evaluation in a live game when it is a playable player.
     *
     * @return the slot id of the local player, or {@code -1} in a replay, for an observer and in a game without trigger state
     */
    int findLocalPlayer() {
        ScrTriggerContext context = this.game.getTriggerContext();

        if (this.game.isReplayPlayback() || context == null) {
            return ScriptCoreUtils.NO_ID;
        }

        int player = context.getLocalPlayer();

        return player >= 0 && player < PlayerTable.PLAYABLE_PLAYER_SLOTS ? player : ScriptCoreUtils.NO_ID;
    }

    /**
     * Adds a simulation event to the events that wait for the next frame start ({@code core.events}); an event of no known kind is left out.
     *
     * @param event the event, whose values were captured when it happened
     * @param frame the frame it happened in
     */
    public void queueEvent(@NotNull SimulationEvent event, int frame) {
        this.eventCore.queue(event, frame);
    }

    /**
     * Reads a mod command of a player as a script command ({@code core.command}).
     *
     * @param player the slot id of the issuing player
     * @param data   the command data
     * @return the value the command completed, or {@code null} if the data is no script command or the value continues
     */
    public @Nullable ScriptCommandMessage readModCommand(int player, byte @NotNull [] data) {
        return this.commandCore.read(player, data);
    }

    /**
     * Adds a completed value of the script commands to those that wait for the next frame start, after checking that it decodes.
     *
     * @param message the value
     * @throws IllegalStateException if the value is not one encoded plain value
     */
    public void queueCommand(@NotNull ScriptCommandMessage message) {
        ScriptPlainValueUtils.decode(message.getValue());

        this.commandCore.queue(message);
    }

    /**
     * Starts a frame: the waiting events and script commands become the frame's ({@code core.events}, {@code core.command}).
     */
    public void startFrame() {
        this.eventCore.startFrame();
        this.commandCore.startFrame();
    }

    /**
     * Starts a local frame: the local inputs since the previous one become the frame's ({@code core.local.getInputEvents}).
     */
    public void startLocalFrame() {
        this.localCore.startLocalFrame();
    }

    /**
     * Plays the sounds local code played since the previous call ({@code core.sound.playAt}) with the sounds of the current game loop iteration.
     */
    public void playLocalSounds() {
        this.soundCore.playLocalSounds();
    }

    /**
     * Applies the map tile changes the script queued ({@code core.terrain}): the tiles, the contours and regions, the paths and the ground units
     * on terrain that no longer carries them. Nothing happens without a queued change.
     *
     * @throws IllegalStateException         if the tileset cannot be loaded
     * @throws UnsupportedOperationException if the contours of the changed map cannot be built
     */
    public void applyTerrainChanges() {
        this.terrainChanges.apply();
    }

    /**
     * Finds the kind of a simulation decision.
     *
     * @param decision the decision
     * @return the id of the decision's kind, or {@code -1} if no script decides it
     */
    public int findDecisionKind(@NotNull SimulationDecision decision) {
        ScriptDecisionKind kind = ScriptDecisionKind.findByDecision(decision);

        return kind == null ? ScriptCoreUtils.NO_ID : kind.ordinal();
    }

    /**
     * Creates the record of a decision ({@link ScriptSimulationUtils}).
     *
     * @param decision the decision, of a known kind ({@link #findDecisionKind})
     * @return the record
     * @throws IllegalArgumentException if no script decides the decision
     * @throws IllegalStateException    if the game has no unit pool
     */
    public @NotNull Map<String, Object> createDecisionRecord(@NotNull SimulationDecision decision) {
        ScriptDecisionKind kind = ScriptDecisionKind.findByDecision(decision);

        if (kind == null) {
            throw Exceptions.newIllegalArgumentException("No script decides a {0}.", decision.getClass().getSimpleName());
        }

        return ScriptSimulationUtils.createDecisionRecord(this.unitGenerations, kind, decision);
    }

    /**
     * Copies the values the decision hooks left in a decision record ({@link #createDecisionRecord}) back into the decision.
     *
     * @param record   the decision record
     * @param decision the decision
     * @throws IllegalStateException if the game has no unit pool
     */
    public void applyDecision(@NotNull Map<String, ?> record, @NotNull SimulationDecision decision) {
        ScriptSimulationUtils.applyDecision(record, this.getUnitPool(), this.unitGenerations, decision);
    }

    /**
     * Creates the record of a local input ({@link ScriptLocalCore#createInputRecord}).
     *
     * @param input the local input
     * @return the record
     */
    public @NotNull Map<String, Object> createInputRecord(@NotNull ScriptLocalInput input) {
        return ScriptLocalCore.createInputRecord(input);
    }

    /**
     * Creates the local input of a command card button press or target: the condition and action as the ids of {@code core.buttons}, a
     * targeted unit as its id and generation.
     *
     * @param input the button input
     * @return the created {@link ScriptLocalInput} instance
     */
    public @NotNull ScriptLocalInput createButtonInput(@NotNull ScrButtonInput input) {
        Unit target = input.getTarget();
        UnitPool pool = this.game.getUnitSystem().getUnitPool();
        boolean live = target != null && pool != null && ScriptUnitCore.isLive(pool, target.getIndex());
        ScriptButtonPress press = new ScriptButtonPress(input.getSet(), input.getIndex(), input.getPosition(),
                                                        ScriptButtonCore.findConditionId(input.getCondition()), input.getConditionValue(),
                                                        ScriptButtonCore.findActionId(input.getAction()), input.getActionValue(),
                                                        input.isQueued(), input.isHotkey(),
                                                        input.getMapX(), input.getMapY(),
                                                        live ? target.getIndex() : ScriptButtonPress.NONE,
                                                        live ? this.unitGenerations.getGeneration(target.getIndex()) : ScriptButtonPress.NONE);

        return ScriptLocalInput.ofButton(press, input.isTargeted());
    }

    /**
     * Adds the record of a local input that went through the {@code localInput} entry point to the next local frame's inputs; it becomes
     * read-only.
     *
     * @param record the record
     * @return the read-only record, which the inputs hold
     */
    public @NotNull Map<String, Object> addInput(@NotNull Map<String, Object> record) {
        return this.localCore.addInput(record);
    }

    /**
     * Finds the map string index of a text for the routines that show a map string: the empty text has no map string, any other text is
     * registered in the map strings ({@link MapStringSection#registerString}) as UTF-8, the encoding the map strings decode first.
     * <p>
     * An identical text registers once and keeps its index for the whole game. The indices follow the order of the first registrations, the
     * same on every machine.
     *
     * @param text the text
     * @return the map string index, {@code 0} for the empty text
     * @throws ScriptRefusalException if the text holds a NUL character, the game has no map strings or no map string index is left
     */
    int findStringIndex(@NotNull String text) {
        if (text.isEmpty()) {
            return NO_STRING_INDEX;
        }

        Integer registered = this.registeredTexts.get(text);

        if (registered != null) {
            return registered;
        }

        if (text.indexOf('\0') >= 0) {
            throw ScriptRefusalException.newRangeError("A map string text holds no NUL character.");
        }

        MapStringSection strings = this.game.getLocalClient().getMessageLines().getMapStringSection();

        if (strings == null) {
            throw ScriptRefusalException.newTypeError("The game has no map strings.");
        }

        int stringIndex;

        try {
            stringIndex = strings.registerString(text.getBytes(StandardCharsets.UTF_8));
        } catch (IllegalStateException exception) {
            throw ScriptRefusalException.newRangeError("No map string index is left for a new text.");
        }

        this.registeredTexts.put(text, stringIndex);

        return stringIndex;
    }

    /**
     * Defines {@code core.game}: {@code getFrame()}, {@code getMapTileWidth()}, {@code getMapTileHeight()}, {@code getTileset()},
     * {@code getFrameDuration()} (milliseconds per frame at the fastest speed), {@code print(text)} (all players, as Display Text Message shows a
     * text with forced display) and {@code isReadOnly()}.
     * <p>
     * The trigger state: {@code isSwitchSet(index)}, {@code setSwitch(index, set)} and {@code toggleSwitch(index)} (switches {@code 0} to
     * {@value #SWITCH_COUNT} minus one, as Set Switch sets, clears and toggles them); {@code getCountdownTimer()},
     * {@code setCountdownTimer(seconds)}, {@code addCountdownTimer(seconds)} and {@code subtractCountdownTimer(seconds)} (Set Countdown Timer,
     * kept from {@code 0} to {@code 359999}), {@code isCountdownTimerPaused()} and {@code setCountdownTimerPaused(paused)} (Pause Timer and
     * Unpause Timer); {@code getElapsedTime()} (the seconds the Elapsed Time condition compares). Countdown and elapsed time are game seconds
     * of the trigger clock, which advances one second every sixteen frames, not frames.
     * <p>
     * {@code isPaused()} (the game is paused, by Pause Game or by the Pause command of the game menu); {@code pause()} and {@code resume()} run
     * Pause Game and Unpause Game without a trigger record at the frame's trigger step ({@link ScrTriggerContext#requestPauseGame()}). They do
     * nothing in a multiplayer session, nor a pause while Pause Game already paused the game, nor a resume while it did not. A game that Pause
     * Game paused runs no frame, but its trigger step, and with it the script's frame entry, keeps running until Unpause Game.
     */
    private void defineGameFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getFrame", 0, call -> (double) this.game.getCurrentFrame());
        namespace.defineFunction("getMapTileWidth", 0, call -> (double) this.game.getMap().getWidth());
        namespace.defineFunction("getMapTileHeight", 0, call -> (double) this.game.getMap().getHeight());
        namespace.defineFunction("getTileset", 0, call -> (double) this.game.getMap().getTileset());
        namespace.defineFunction("getFrameDuration", 0, call -> (double) GameSpeed.FASTEST_DURATION);
        namespace.defineFunction("print", 1, call -> {
            this.checkShared();

            byte[] text = call.getString(0).getBytes(StandardCharsets.UTF_8);

            this.game.getLocalClient().getMessageLines().writeTriggerText(text, true, 0);

            return null;
        });
        namespace.defineFunction("isReadOnly", 0, call -> this.readOnly);

        this.defineTriggerStateFunctions(namespace);
    }

    /**
     * Defines the functions of {@code core.game} over the switches, the countdown timer, the elapsed time and the pause of the trigger state.
     */
    private void defineTriggerStateFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("isSwitchSet", 1, call -> {
            int index = ScriptCoreUtils.requireId("switch", call.getInt(0), SWITCH_COUNT);

            return this.requireTriggerContext().isSwitchSet(index);
        });
        namespace.defineFunction("setSwitch", 2, call -> {
            this.checkWritable();

            int index = ScriptCoreUtils.requireId("switch", call.getInt(0), SWITCH_COUNT);
            boolean set = call.getBoolean(1);

            this.requireTriggerContext().setSwitch(index, set);

            return null;
        });
        namespace.defineFunction("toggleSwitch", 1, call -> {
            this.checkWritable();

            int index = ScriptCoreUtils.requireId("switch", call.getInt(0), SWITCH_COUNT);

            this.requireTriggerContext().toggleSwitch(index);

            return null;
        });

        namespace.defineFunction("getCountdownTimer", 0, call -> (double) this.requireTriggerContext().getCountdownTimer());
        this.defineCountdownWrite(namespace, "setCountdownTimer", TriggerModifiers.SET_TO);
        this.defineCountdownWrite(namespace, "addCountdownTimer", TriggerModifiers.ADD);
        this.defineCountdownWrite(namespace, "subtractCountdownTimer", TriggerModifiers.SUBTRACT);
        namespace.defineFunction("isCountdownTimerPaused", 0, call -> this.requireTriggerContext().isCountdownPaused());
        namespace.defineFunction("setCountdownTimerPaused", 1, call -> {
            this.checkWritable();

            boolean paused = call.getBoolean(0);

            this.requireTriggerContext().setCountdownPaused(paused);

            return null;
        });
        namespace.defineFunction("getElapsedTime", 0, call -> (double) this.requireTriggerContext().getElapsedClockTicks());

        namespace.defineFunction("isPaused", 0, call -> this.requireTriggerContext().getPhaseGate() != 0);
        namespace.defineFunction("pause", 0, call -> {
            this.checkWritable();
            this.requireTriggerContext().requestPauseGame();

            return null;
        });
        namespace.defineFunction("resume", 0, call -> {
            this.checkWritable();
            this.requireTriggerContext().requestUnpauseGame();

            return null;
        });
    }

    /**
     * Defines a write of the countdown timer that runs the Set Countdown Timer routine with a modifier.
     */
    private void defineCountdownWrite(@NotNull ScriptNamespace namespace, @NotNull String name, int modifier) {
        namespace.defineFunction(name, 1, call -> {
            this.checkWritable();

            int seconds = call.getInt(0);

            this.requireTriggerContext().modifyCountdownTimer(modifier, seconds);

            return null;
        });
    }

    /**
     * Writes the state of the game binding into a state snapshot: the waiting and the frame's events, the open, waiting and frame's script
     * commands, the local inputs, the waiting sounds of local code, the queued tile changes, the registered types, the registered texts by map
     * string index, the local switches, the fog level of explored tiles, and the image replacements, terrain replacements and console settings,
     * whose graphics, units and images are written as numbers valid in this process ({@link SnapshotReferences}), and the classic screen pixels.
     * The unit stats and the generations of the unit slots are columns of the unit pool, which the engine writes. The outbox of the local player's
     * outgoing commands, the loaded resources, which keep their handles for the whole game, and the drawn list are not written.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.writeState(writer, this.snapshotReferences);
    }

    /**
     * Reads the state of the game binding back from a state snapshot that {@link #writeSnapshot} wrote in this process, replacing the current
     * one.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds values that do not fit the game binding
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.readState(reader, this.snapshotReferences);
    }

    /**
     * Writes the graphics log of the game's script and the sound files it played for a saved game; a loaded game replays them
     * ({@link #replaySavedGraphics}) before the state that refers to them is read.
     *
     * @param output the output
     * @throws IOException           if the output fails
     * @throws IllegalStateException if a played sound file is no logged resource
     */
    public void writeSavedGraphics(@NotNull DataOutputStream output) throws IOException {
        ScriptGraphicsCore graphics = this.requireGraphicsCore();

        graphics.writeLog(output);
        this.soundCore.writeFiles(output, graphics);
    }

    /**
     * Replays the graphics log and the played sound files of a saved game ({@link #writeSavedGraphics}).
     *
     * @param input the input
     * @throws IOException           if the input ends early or an object is not created again
     * @throws IllegalStateException if the script created graphics or played sound files already
     */
    public void replaySavedGraphics(@NotNull DataInputStream input) throws IOException {
        ScriptGraphicsCore graphics = this.requireGraphicsCore();

        graphics.replayLog(input);
        this.soundCore.replayFiles(input, graphics);
    }

    /**
     * Writes the state of the game binding for a saved game: whether the script may register types, the unit stats and the generations of
     * the unit slots, then the state {@link #writeSnapshot} writes, with the graphics, units and images of the replacements and console settings as
     * references of the saved game ({@link SavedReferences}), which name logged graphics ({@link #writeSavedGraphics}).
     *
     * @param writer the writer of the state
     * @throws IllegalStateException if the replacements refer to an object that cannot be saved
     */
    public void writeSaveForm(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.typeRegistration);

        this.unitStats.writeSaveForm(writer);
        this.unitGenerations.writeSaveForm(writer);
        this.writeState(writer, new SavedReferences(this.game, this.requireGraphicsCore()));
    }

    /**
     * Reads the state of the game binding back from a saved game ({@link #writeSaveForm}), after its graphics were replayed
     * ({@link #replaySavedGraphics}), replacing the current one.
     *
     * @param reader the reader of the state
     * @throws IOException if the state ends early or holds values or references that do not fit the game binding
     */
    public void readSaveForm(@NotNull StateSnapshotReader reader) throws IOException {
        this.typeRegistration = reader.readBoolean();

        this.unitStats.readSaveForm(reader);
        this.unitGenerations.readSaveForm(reader);
        this.readState(reader, new SavedReferences(this.game, this.requireGraphicsCore()));
    }

    private @NotNull ScriptGraphicsCore requireGraphicsCore() {
        ScriptGraphicsCore graphics = this.graphicsCore;

        if (graphics == null) {
            throw Exceptions.newIllegalStateException("The game binding has no graphics functions.");
        }

        return graphics;
    }

    /**
     * Writes the state of the game binding with the replacements' objects as references of a kind.
     */
    private void writeState(@NotNull StateSnapshotWriter writer, @NotNull ReplacementReferences references) {
        this.eventCore.writeSnapshot(writer);
        this.commandCore.writeSnapshot(writer);
        this.localCore.writeSnapshot(writer);
        this.soundCore.writeSnapshot(writer);
        this.terrainChanges.writeSnapshot(writer);

        ScriptContentCore content = this.contentCore;

        if (writer.writePresence(content)) {
            content.writeSnapshot(writer);
        }

        List<Map.Entry<String, Integer>> texts = new ArrayList<>(this.registeredTexts.entrySet());

        texts.sort(Map.Entry.comparingByValue());
        writer.writeInt(texts.size());

        for (Map.Entry<String, Integer> text : texts) {
            writer.writeBytes(text.getKey().getBytes(StandardCharsets.UTF_8));
            writer.writeInt(text.getValue());
        }

        for (ScrCameraInput input : ScrCameraInput.values()) {
            writer.writeBoolean(this.blockedCameraInputs.contains(input));
        }

        writer.writeBoolean(this.keyInputWhilePaused);
        writer.writeBoolean(this.pointerRecentredAtResume);

        writer.writeInt(this.exploredFogLevel);

        this.imageReplacements.writeSnapshot(writer, references);
        this.terrainReplacements.writeSnapshot(writer, references);
        this.consoleSettings.writeSnapshot(writer, references);
        this.screenPixels.writeSnapshot(writer);
    }

    /**
     * Reads the state of the game binding with the replacements' objects as references of a kind.
     */
    private void readState(@NotNull StateSnapshotReader reader, @NotNull ReplacementReferences references) throws IOException {
        this.eventCore.readSnapshot(reader);
        this.commandCore.readSnapshot(reader);
        this.localCore.readSnapshot(reader);
        this.soundCore.readSnapshot(reader);
        this.terrainChanges.readSnapshot(reader);

        ScriptContentCore content = this.contentCore;

        if (reader.readPresence(content, "script type registration")) {
            content.readSnapshot(reader);
        }

        this.registeredTexts.clear();

        int textCount = reader.readCount(Integer.BYTES);

        for (int index = 0; index < textCount; index++) {
            String text = new String(reader.readByteArray(), StandardCharsets.UTF_8);

            this.registeredTexts.put(text, reader.readInt());
        }

        this.blockedCameraInputs.clear();

        for (ScrCameraInput input : ScrCameraInput.values()) {
            if (reader.readBoolean()) {
                this.blockedCameraInputs.add(input);
            }
        }

        this.keyInputWhilePaused      = reader.readBoolean();
        this.pointerRecentredAtResume = reader.readBoolean();

        this.exploredFogLevel = reader.readInt();

        this.imageReplacements.readSnapshot(reader, references);
        this.terrainReplacements.readSnapshot(reader, references);
        this.consoleSettings.readSnapshot(reader, references);
        this.screenPixels.readSnapshot(reader);
    }

    /**
     * Mixes the shared state of the game binding that the game's own state hash does not cover into a state hash: the waiting and the frame's
     * events, the open, waiting and frame's script commands and the number of registered types. Local code changes none of it.
     *
     * @param hash the hash being computed
     */
    public void contributeStateHash(@NotNull StateHash hash) {
        this.eventCore.contributeStateHash(hash);
        this.commandCore.contributeStateHash(hash);

        ScriptContentCore content = this.contentCore;

        if (content != null) {
            content.contributeStateHash(hash);
        }
    }

    /**
     * Removes the waiting events, script commands and local inputs.
     */
    public void clear() {
        this.eventCore.clear();
        this.commandCore.clear();
        this.localCore.clear();
    }
}
