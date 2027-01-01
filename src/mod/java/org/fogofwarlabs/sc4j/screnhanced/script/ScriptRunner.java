package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.engine.mod.RuntimeStarter;
import org.fogofwarlabs.sc4j.engine.mod.StartedRuntime;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Packs a script folder into a copy of a map and starts a new run of SC:R Enhanced on it ({@link RuntimeStarter}) with the arguments
 * {@code --ums <packed map> --skip-briefing}: the game starts without the briefing of the map.
 * <p>
 * A melee run has the arguments {@code --melee <packed map> --computer random} instead: one computer player of a random race against the
 * human of the client's default race, name and slot. A LAN run adds {@code --lan}: the client hosts the map as a LAN game and starts it
 * from the lobby with the rules of a network game. A run with the DevTools console adds {@code --inspect <port>}. The packed map is
 * {@value #RUN_FOLDER}{@code /<map file name>} in the mod's storage, outside the map folder the client lists; the source map stays as it
 * is.
 * <p>
 * {@link #repackIfChanged()} packs again when a file that the package holds ({@value ScriptManifest#FILE_NAME}, a script or a resource) was
 * added, removed or changed in size or modification time since the last pack; a running game keeps the scripts it loaded.
 */
public final class ScriptRunner {
    /**
     * The mod id of SC:R Enhanced, which names its jar and its storage folder.
     */
    public static final @NotNull String MOD_ID = "scr-enhanced";
    /**
     * The folder of the packed maps in the mod's storage.
     */
    public static final @NotNull String RUN_FOLDER = "script-run";
    /**
     * The port of a run without the DevTools console.
     */
    public static final int NO_INSPECT_PORT = -1;

    private static final @NotNull String MAP_SETTINGS_OPTION = "--ums";
    private static final @NotNull String SKIP_BRIEFING_OPTION = "--skip-briefing";
    private static final @NotNull String MELEE_OPTION = "--melee";
    private static final @NotNull String COMPUTER_OPTION = "--computer";
    private static final @NotNull String MELEE_COMPUTER_RACES = "random";
    private static final @NotNull String LAN_OPTION = "--lan";
    private static final @NotNull String INSPECT_OPTION = "--inspect";
    private static final @NotNull String RESOURCE_PREFIX = ScriptPackage.RESOURCE_FOLDER + "/";

    /**
     * Lists the folders of the mod's storage that hold maps: the map folder, downloads included, and the folder of the packed maps
     * ({@value #RUN_FOLDER}).
     *
     * @param files the files of the mod
     * @return the folders in search order
     */
    public static @NotNull List<LocalFolder> getMapFolders(@NotNull ModFiles files) {
        return List.of(files.getMapsFolder(), files.getFolder(RUN_FOLDER));
    }


    private final @NotNull RuntimeStarter starter;
    private final @NotNull LocalFile map;
    private final @NotNull LocalFolder scriptFolder;

    private final boolean melee;
    private final boolean lan;
    private final int inspectPort;

    private final @NotNull LocalFile packedMap;
    private @Nullable Map<String, String> packedFiles;

    /**
     * Creates a {@link ScriptRunner} instance that has not packed.
     *
     * @param context      the run of the tool
     * @param map          the map to pack the scripts into
     * @param scriptFolder the script folder
     * @param melee        whether the packed map starts as a melee game instead of a Use Map Settings game
     * @param lan          whether the client hosts the game as a LAN game instead of starting it directly
     * @param inspectPort  the port of the DevTools console, or {@link #NO_INSPECT_PORT} for none
     */
    public ScriptRunner(@NotNull ModContext context, @NotNull LocalFile map, @NotNull LocalFolder scriptFolder, boolean melee, boolean lan,
                        int inspectPort) {
        this.starter      = context.getRuntimeStarter();
        this.map          = map;
        this.scriptFolder = scriptFolder;

        this.melee       = melee;
        this.lan         = lan;
        this.inspectPort = inspectPort;

        this.packedMap   = context.getFiles().getFolder(RUN_FOLDER).getFile(map.getName());
        this.packedFiles = null;
    }

    /**
     * @return the packed map: {@value #RUN_FOLDER}{@code /<map file name>} in the mod's storage
     */
    public @NotNull LocalFile getPackedMap() {
        return this.packedMap;
    }

    /**
     * Packs the script folder into a copy of the map ({@link #getPackedMap()}), which replaces the previous one only when the packing
     * succeeded.
     *
     * @return the packed script package
     * @throws IOException if the map or the script folder cannot be read, the package is not valid or the packed map cannot be written
     */
    public @NotNull ScriptPackage pack() throws IOException {
        Map<String, String> files = this.readPackedFiles();
        ScriptPackage scriptPackage = ScriptPackage.readFolder(this.scriptFolder);

        this.packedMap.write(ScriptStorageUtils.writePackage(this.map.readAllBytes(), this.map.getLocation(), scriptPackage));

        this.packedFiles = files;

        return scriptPackage;
    }

    /**
     * Packs again when a file of the package changed since the last pack ({@link #pack()}).
     *
     * @return {@code true} if it packed, {@code false} if no file changed
     * @throws IOException if the script folder cannot be read or the packing fails; the next call tries again
     */
    public boolean repackIfChanged() throws IOException {
        if (this.readPackedFiles().equals(this.packedFiles)) {
            return false;
        }

        this.pack();

        return true;
    }

    /**
     * Reads the state of the files the package holds, with the source map files of the scripts: the size and modification time by file name.
     */
    private @NotNull Map<String, String> readPackedFiles() throws IOException {
        Map<String, String> files = new TreeMap<>();

        for (LocalFile file : this.scriptFolder.getAllFiles()) {
            String name = this.scriptFolder.findRelativePath(file);

            if (name == null || ScriptPackage.isHidden(name)) {
                continue;
            }

            if (name.equals(ScriptManifest.FILE_NAME) || name.startsWith(RESOURCE_PREFIX) || name.endsWith(ScriptPackage.SCRIPT_EXTENSION) ||
                name.endsWith(ScriptPackage.SCRIPT_EXTENSION + ScriptCompiledMapUtils.SOURCE_MAP_EXTENSION)) {
                files.put(name, file.getSize() + "@" + file.getModifiedTime().toEpochMilli());
            }
        }

        return files;
    }

    /**
     * Starts SC:R Enhanced on the packed map, as a melee or a Use Map Settings game, hosted as a LAN game for a LAN run. The new run has the
     * permissions of this one.
     *
     * @return the started run
     * @throws IOException if the run cannot start
     */
    public @NotNull StartedRuntime start() throws IOException {
        List<String> arguments = new ArrayList<>();

        if (this.melee) {
            arguments.addAll(List.of(MELEE_OPTION, this.packedMap.getLocation(), COMPUTER_OPTION, MELEE_COMPUTER_RACES));
        } else {
            arguments.addAll(List.of(MAP_SETTINGS_OPTION, this.packedMap.getLocation(), SKIP_BRIEFING_OPTION));
        }

        if (this.lan) {
            arguments.add(LAN_OPTION);
        }

        if (this.inspectPort != NO_INSPECT_PORT) {
            arguments.addAll(List.of(INSPECT_OPTION, Integer.toString(this.inspectPort)));
        }

        return this.starter.start(arguments);
    }
}
