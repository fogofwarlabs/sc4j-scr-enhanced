package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatModifier;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.SavedGameStart;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.screnhanced.save.ExtendedSaveLayout;
import org.fogofwarlabs.sc4j.screnhanced.script.core.ScriptGame;
import org.fogofwarlabs.sc4j.screnhanced.script.inspector.ScriptGameInspector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Runs the script package of a map's script trailer ({@link ScriptStorageUtils}) in the games of SC:R Enhanced: a game whose map has a script
 * trailer gets a {@link ScriptSimulationPlugin}, any other game none.
 * <p>
 * A live game started from a map file reads the trailer from the map file and stores it as the replay section
 * {@value ScriptStorageUtils#REPLAY_SECTION}, with the resources as references by name, size and SHA-256 digest. A replay played back reads the
 * manifest and the scripts from that section and the resources from a map file that holds every referenced resource: the first one found in
 * the map folders of the mod ({@link ScriptRunner#getMapFolders}). A game loaded from a saved game reads the manifest and the scripts from
 * the saved game's source part ({@link ExtendedSaveLayout#SOURCE_PART}) and the resources from the map file the saved game names, else from
 * the map folders as a replay does; its plugin waits for the saved state ({@link ScriptSimulationPlugin#createLoaded}). A state part of another
 * format or saved by another version is refused before the resources are searched. A trailer, section or part that cannot be read, or a game
 * whose resources no map holds, fails the game with the reason.
 * <p>
 * Each run of the mod has one script host ({@link ScriptHost}), which the extension opens with the run and closes with it: the plugins of
 * the run's games create their script machines with it and share its DevTools console, which opens when the client of the run starts with
 * the launch option {@code --inspect} ({@link #INSPECT}).
 */
public final class ScriptSimulationExtension implements ScrSimulationExtension {
    /**
     * The launch option {@code --inspect <port>}: the port of the DevTools console on this computer.
     */
    public static final @NotNull IntegerSetting INSPECT = new IntegerSetting("inspect", LocalizedText.of(Map.of("en", "DevTools console port")),
                                                                             null, false, null, null, 1, ScriptGameInspector.LARGEST_PORT);

    private static final @NotNull Logger LOGGER = Logger.of(ScriptSimulationExtension.class);
    private static final @NotNull String MAP_DESCRIPTION = "the game's map";

    /**
     * The trailer of a map file and the file state it was read at.
     */
    private static final class LoadedMap {
        private final @NotNull LocalFile file;
        private final long size;
        private final @NotNull Instant modified;

        private final @NotNull ScriptTrailer trailer;

        private LoadedMap(@NotNull LocalFile file, long size, @NotNull Instant modified, @NotNull ScriptTrailer trailer) {
            this.file     = file;
            this.size     = size;
            this.modified = modified;

            this.trailer = trailer;
        }
    }


    /**
     * The script host of the open run, {@code null} while no run is open.
     */
    private volatile @Nullable ScriptHost host;
    /**
     * The files of the open run, {@code null} while no run is open.
     */
    private volatile @Nullable ModFiles files;

    /**
     * The map file whose resources a replay read last, kept for the next game of the same replay.
     */
    private @Nullable LoadedMap lastMap;

    /**
     * Creates a {@link ScriptSimulationExtension} instance without an open run that has read no map file.
     */
    public ScriptSimulationExtension() {
        this.host  = null;
        this.files = null;

        this.lastMap = null;
    }

    /**
     * Declares launch options of the mod behind the client's own. The method is called when the mod registers its client and when the client
     * reads the options, before the run opens as well, and returns the same options each time. The values reach every listener when the client
     * starts ({@link #onClientStarted}).
     *
     * @return {@link #INSPECT}
     */
    @Override
    public @NotNull List<@NotNull SettingDefinition<?>> getLaunchOptions() {
        return List.of(INSPECT);
    }

    /**
     * Extends the engine definition of the games of the mod, after the SC:R simulation and the content of the installed data are registered in it
     * ({@link Game#register}, {@link GameData#registerContent}). Called once for each definition, when the mod loads, before the run opens
     * ({@link #onRunOpened}). A test or a tool that opens the installed data without a run creates a definition of its own, and so does a game
     * without game data, whose definition has no unit, weapon or graphics types.
     * <p>
     * An extension keeps a value for each unit in a column of the unit pool ({@link GameDefinition.Builder#addColumn}). The engine writes the
     * column to the state hash and to the game snapshot. The unit pool resets a column of {@link ColumnReset#ON_ALLOCATE} when it commits the
     * slot of a new unit, after the unit is initialized. While a unit is initialized its slot is not allocated and the column holds the values of
     * the previous unit in the slot, so the extension reads the column only of an allocated slot and of a retired one, which is the slot of a dying
     * unit. A saved game in the native layout does not hold the column; a layout of the extension writes and reads it ({@link #createSaveLayout}).
     * <p>
     * The systems, tick phases and pools of the SC:R simulation stay as registered; the extension adds its own. Two games of the same definition
     * run the same simulation, so what the extension adds is the same in every run of the mod.
     * <p>
     * An extension changes a value of the units with a stat modifier ({@link ContentRegistry#addModifier}, {@link StatModifier}), which runs after
     * the native rules of the value. The SC:R simulation evaluates these stats:
     * <ul>
     *     <li>{@link Stat#HIT_POINTS}: the maximum hit points in {@code 1/256} points, wherever the game reads the maximum of a unit.</li>
     *     <li>{@link Stat#TOP_SPEED}: a speed in {@code 1/256} pixels per frame after the speed upgrades, Stim Packs and Ensnare. It is the
     *     {@code flingy.dat} top speed when the movement fields of the unit are recalculated, and the speed each iscript {@code move} instruction
     *     gives a unit that its iscript moves, which also makes the top speed sampled from its Walking animation.</li>
     *     <li>{@link Stat#ACCELERATION}: the {@code flingy.dat} acceleration after the same effects, a WORD, when the movement fields of the unit are
     *     recalculated.</li>
     *     <li>{@link Stat#WEAPON_RANGE}: the maximum range in pixels after the bonuses of the Bunker, the heroes and the range upgrades, compared
     *     unsigned.</li>
     *     <li>{@link Stat#ARMOR} and {@link ScrStats#SHIELD_ARMOR} in {@code 1/256} points, {@link Stat#SIGHT_RANGE} and
     *     {@link Stat#TARGET_ACQUISITION_RANGE} in tiles, {@link ScrStats#MAXIMUM_ENERGY} in {@code 1/256} points except for a hero, and
     *     {@link ScrStats#HANGAR_CAPACITY} for a type with a hangar.</li>
     *     <li>{@link ScrStats#SPEED_UPGRADE} and {@link ScrStats#COOLDOWN_UPGRADE}: a result above {@code 0} gives the unit the native speed or
     *     cooldown upgrade. They are evaluated for the unit types that have a speed upgrade or always move at their upgraded speed.</li>
     *     <li>{@link Stat#WEAPON_DAMAGE}: the damage of a weapon for its owner, in whole points. The query names no unit and no unit type.</li>
     * </ul>
     * A modifier of any other engine stat, such as {@link Stat#WEAPON_COOLDOWN}, has no effect.
     * <p>
     * The query names the unit ({@link StatQuery#findUnit()}), except for the weapon damage. For a unit whose type or weapon the engine content does
     * not have, or whose owner is no player of the game, which EUD triggers can write, the query names no unit type, a unit stat also no subject,
     * and for such an owner the neutral player. A modifier runs several times a frame, and the interface also reads the maximum hit points for its
     * display: it changes no state, allocates nothing and asks for no other stat.
     * <p>
     * Adds the unit stats, with their stat modifiers, and the generations of the unit slots of the script ({@link ScriptGame#extendDefinition}) to
     * every game of the mod.
     *
     * @param definition the open definition builder
     */
    @Override
    public void extendDefinition(GameDefinition.@NotNull Builder definition) {
        ScriptGame.extendDefinition(definition);
    }

    /**
     * Called once when a run of the mod opens, before the run creates a game. The tasks and threads that the extension and its plugins start
     * for the run belong in the run's work scope, which closes after the run.
     * <p>
     * Opens the script host of the run.
     *
     * @param context the run: its work scope, files, permissions and arguments
     */
    @Override
    public void onRunOpened(@NotNull ModContext context) {
        this.host  = new ScriptHost(context.getWork(), context.getManifest().getVersion().toString());
        this.files = context.getFiles();
    }

    /**
     * Called once when the client of the run starts, before it creates a game. A task starts no client.
     * <p>
     * Opens the DevTools console of the run's games on the port of the launch option {@code --inspect}. A port that cannot be used is logged,
     * and the run has no console.
     *
     * @param run           the run, with its services
     * @param launchOptions the values of the launch options, those of the listeners included ({@link #getLaunchOptions()})
     */
    @Override
    public void onClientStarted(@NotNull ModRun run, @NotNull SettingValues launchOptions) {
        ScriptHost opened = this.host;
        Integer port = launchOptions.find(INSPECT.getKey());

        if (opened == null || port == null) {
            return;
        }

        ScriptInspector inspector = new ScriptInspector(run.getContext().getManifest().getId(), opened.getWork());

        try {
            inspector.start(port);
        } catch (IOException exception) {
            LOGGER.warning("DEVTOOLS CONSOLE: port {0} cannot be used: {1}", Integer.toString(port), exception.getMessage());

            return;
        }

        opened.getInspector().setInspector(inspector);
    }

    /**
     * Called once when the run of the mod closes, after its games and before its work scope closes.
     * <p>
     * Closes the script host of the run.
     */
    @Override
    public void onRunClosed() {
        ScriptHost opened = this.host;

        if (opened != null) {
            this.host  = null;
            this.files = null;

            opened.close();
        }
    }


    /**
     * Creates the extension's simulation plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new
     * game, live, replay or loaded save, starts with a new plugin.
     * <p>
     * At this point the game offers its creation inputs ({@link Game#getSetup()}): the game data, the map, the players, the game options and the
     * scenario the map was built from ({@link GameSetup#getScenario()}; for a loaded save, the scenario built from the save; {@code null} for a
     * game without one), so an extension can return {@code null} for maps it does not handle. A live game started from a map file also offers the
     * map's MPQ archive ({@link GameSetup#getMapArchive()}), a replay played back offers the mod sections a game of the mod stored in it
     * ({@link GameSetup#readReplaySection}, {@link Game#setReplaySection}), and a game loaded from a saved game offers the saved game
     * ({@link GameSetup#getSavedGameStart()}). The map objects and units are not created, the trigger locations are not loaded and the map model
     * is not set yet.
     * <p>
     * Only a game whose map has a script trailer gets a plugin, which gets the package and the map's resources: a game loaded from a saved game
     * from the saved game's source part and the map file it names or a map file of the map folders, a live game from the map's MPQ archive, and a
     * replay from its replay section and a map file of the map folders. A game loaded from a saved game first checks the format of the saved
     * state part and the versions that saved it ({@link ScriptSaveState#checkSaver}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created {@link ScriptSimulationPlugin} instance, or {@code null} if the game's map has no script trailer
     * @throws IllegalStateException if no run is open, the script or its saved state cannot be read or is of another version, or no map holds the resources
     */
    @Override
    public @Nullable ScriptSimulationPlugin createPlugin(@NotNull Game game) {
        GameSetup setup = game.getSetup();
        MpqArchive archive = setup.getMapArchive();

        try {
            SavedGameStart saved = setup.getSavedGameStart();

            if (saved != null) {
                byte[] source = saved.readModSection(ExtendedSaveLayout.SOURCE_PART);

                if (source == null) {
                    return null;
                }

                ScriptHost opened = this.requireHost();
                byte[] state = saved.readModSection(ExtendedSaveLayout.STATE_PART);

                if (state != null) {
                    ScriptSaveState.checkSaver(state, opened);
                }

                ScriptTrailer stored = ScriptStorageUtils.readReplaySection(source);
                ScriptResources resources = this.findSavedResources(stored.getResources(), saved.getMapPath());

                return ScriptSimulationPlugin.createLoaded(opened, game, stored.getScripts(), resources, source);
            }

            if (archive != null) {
                ScriptTrailer trailer = ScriptStorageUtils.readTrailer(archive, MAP_DESCRIPTION);

                if (trailer == null) {
                    return null;
                }

                byte[] section = ScriptStorageUtils.createReplaySection(trailer);

                game.setReplaySection(ScriptStorageUtils.REPLAY_SECTION, section);

                return new ScriptSimulationPlugin(this.requireHost(), game, trailer.getScripts(), trailer.getResources(), section);
            }

            byte[] section = setup.readReplaySection(ScriptStorageUtils.REPLAY_SECTION);

            if (section == null) {
                return null;
            }

            ScriptTrailer recorded = ScriptStorageUtils.readReplaySection(section);

            return new ScriptSimulationPlugin(this.requireHost(), game,
                                              recorded.getScripts(), this.findMapResources(recorded.getResources()), section);
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The map script of the game cannot be loaded: {0}", exception.getMessage());
        }
    }

    /**
     * Returns the script host of the open run.
     *
     * @return the script host
     * @throws IllegalStateException if no run of the mod is open
     */
    private @NotNull ScriptHost requireHost() {
        ScriptHost opened = this.host;

        if (opened == null) {
            throw Exceptions.newIllegalStateException("The map script of the game needs an open run of the mod.");
        }

        return opened;
    }

    /**
     * Finds the resources a saved game references: in the map file the saved game names when it holds every referenced resource, else in the
     * map folders of the mod ({@link #findMapResources}).
     *
     * @param references the referenced resources
     * @param mapPath    the map file the saved game names, or {@code null} for none
     * @return the resources of the references with the stored bytes of the map file that holds them
     * @throws IOException if no map file holds every referenced resource, or the found file cannot be read again
     */
    private @NotNull ScriptResources findSavedResources(@NotNull ScriptResources references, @Nullable String mapPath) throws IOException {
        if (references.isEmpty()) {
            return ScriptResources.EMPTY;
        }

        LocalFile savedMap = this.findSavedMap(mapPath);

        if (savedMap != null) {
            ScriptResources index = ScriptStorageUtils.readResourceIndex(savedMap);
            ScriptResources resources = index != null && index.select(references.getEntries()) != null
                                        ? this.readMap(savedMap).getResources().select(references.getEntries())
                                        : null;

            if (resources != null) {
                return resources;
            }
        }

        return this.findMapResources(references);
    }

    /**
     * Finds the map file a saved game names. A map outside the mod's storage needs the permission of the user.
     *
     * @param mapPath the path, or {@code null} for none
     * @return the map file, or {@code null} if the path names no file that may be read
     */
    private @Nullable LocalFile findSavedMap(@Nullable String mapPath) {
        ModFiles files = this.files;

        if (mapPath == null || files == null) {
            return null;
        }

        try {
            LocalFile file = files.getFile(mapPath);

            return file.exists() ? file : null;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /**
     * Finds the resources a replay or a saved game references in the map folders of the mod.
     *
     * @param references the referenced resources
     * @return the resources of the references with the stored bytes of the first map file that holds each of them
     * @throws IOException if no map file holds every referenced resource, or the found file cannot be read again
     */
    private @NotNull ScriptResources findMapResources(@NotNull ScriptResources references) throws IOException {
        if (references.isEmpty()) {
            return ScriptResources.EMPTY;
        }

        ModFiles files = this.files;
        List<LocalFolder> folders = files == null ? List.of() : ScriptRunner.getMapFolders(files);
        LocalFile mapFile = new MapFolders(folders, null).findFile(file -> {
            ScriptResources index = ScriptStorageUtils.readResourceIndex(file);

            return index != null && index.select(references.getEntries()) != null;
        });

        if (mapFile == null) {
            throw Exceptions.newIOException("The script uses {0} resources of its map, and no map in {1} holds them.",
                                            references.getEntries().size(), folders);
        }

        ScriptResources resources = this.readMap(mapFile).getResources().select(references.getEntries());

        if (resources == null) {
            throw Exceptions.newIOException("The map {0} changed while the script read its resources.", mapFile);
        }

        LOGGER.info("SCRIPT MAP RESOURCES: {0} resources from {1}", references.getEntries().size(), mapFile);

        return resources;
    }

    /**
     * Reads the trailer of a map file, or takes the one read last when the file did not change since.
     *
     * @param mapFile the map file
     * @return the trailer
     * @throws IOException if the file cannot be read or has no valid trailer
     */
    private synchronized @NotNull ScriptTrailer readMap(@NotNull LocalFile mapFile) throws IOException {
        long size = mapFile.getSize();
        Instant modified = mapFile.getModifiedTime();
        LoadedMap loaded = this.lastMap;

        if (loaded != null && loaded.file.equals(mapFile) && loaded.size == size && loaded.modified.equals(modified)) {
            return loaded.trailer;
        }

        ScriptTrailer trailer = ScriptStorageUtils.readTrailer(mapFile.readAllBytes(), mapFile.toString());

        if (trailer == null) {
            throw Exceptions.newIOException("The map {0} has no script trailer.", mapFile);
        }

        this.lastMap = new LoadedMap(mapFile, size, modified, trailer);

        return trailer;
    }
}
