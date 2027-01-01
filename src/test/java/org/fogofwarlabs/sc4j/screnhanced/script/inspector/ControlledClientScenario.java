package org.fogofwarlabs.sc4j.screnhanced.script.inspector;

import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.JarModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrMod;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.screnhanced.RuntimeTestUtils;
import org.fogofwarlabs.sc4j.screnhanced.ScrEnhancedTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Runs the client of the built mod jar on the engine's offscreen scene client, in a test install with the installed game data. The client has a
 * control port, so each loaded game is held before its first tick. The client time advances by {@value #FRAME_MILLISECONDS} ms a client frame.
 */
final class ControlledClientScenario implements AutoCloseable {
    private static final int FRAME_WIDTH = 1280;
    private static final int FRAME_HEIGHT = 720;
    private static final long FRAME_MILLISECONDS = 16L;

    /**
     * The maximum number of client frames of a wait.
     */
    private static final int FRAME_LIMIT = 1500;

    private static @NotNull ModHost openHost(@NotNull JarModSource source, @NotNull Path directory, @NotNull List<@NotNull String> arguments) throws IOException, SettingValuesException, ModException {
        ModManifest manifest = source.getManifest();
        InstallLayout install = InstallLayout.of(directory.toAbsolutePath().normalize());
        PermissionStore permissions = new PermissionStore(install.getModLayout(manifest.getId()).getStorageDirectory(),
                                                          install.createProtectedPlaces(), CompletableFuture::completedFuture, Runnable::run);
        SettingValues settings = SettingValues.resolve(manifest.getRunSettings(),
                                                       Map.of(ScrMod.GAME_FOLDER_SETTING, ExternalInput.INSTALLATION.getPath().toString()));

        return ModHost.open(source, new ModHostOptions.Builder(install)
                .setPermissions(permissions)
                .setSettings(settings)
                .setLocale(Locale.ENGLISH)
                .setArguments(arguments)
                .setArgumentsTyped(true)
                .setParentClassLoader(RuntimeTestUtils.getRuntimeClassLoader())
                .setClientPlatform(new HeadlessPlatform())
                .build());
    }


    private final @NotNull JarModSource source;
    private final @NotNull ModHost host;
    private final @NotNull SceneClient client;

    private long time;

    /**
     * Creates a {@link ControlledClientScenario} instance whose client is started.
     *
     * @param directory the folder of the test install
     * @param arguments the launch options as the user types them
     * @throws IOException            if the client cannot be started
     * @throws SettingValuesException if the settings are not valid
     * @throws ModException           if the mod cannot be started
     */
    ControlledClientScenario(@NotNull Path directory, @NotNull String @NotNull ... arguments) throws IOException, SettingValuesException,
                                                                                                     ModException {
        this.source = JarModSource.read(ScrEnhancedTestResources.getModJar());
        this.host   = openHost(this.source, directory, List.of(arguments));

        LaunchRequest request = new LaunchRequest.Builder().setOptions(this.host.readLaunchOptions()).setControlPort(0).build();

        this.client = new SceneClient(this.host.getRun(), request, new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT),
                                      new AudioMixer(new SilentAudioDevice(() -> 0)));

        this.time = 0L;

        this.client.start(Objects.requireNonNull(this.host.findClient()));
    }

    /**
     * @return the control of the client's games
     */
    @NotNull SimulationControl getControl() {
        return Objects.requireNonNull(this.client.findControl()).getSimulationControl();
    }

    /**
     * @return the stage of the client's games
     */
    @NotNull GameStage getStage() {
        return this.client.getStage();
    }


    /**
     * Runs client frames until a loaded game is held.
     *
     * @throws IOException if a frame fails
     */
    void runToHeldGame() throws IOException {
        this.runFrames(() -> this.getControl().getState() == SimulationControl.State.HELD);
    }

    /**
     * Advances the held game and runs client frames until the advance is done.
     *
     * @param advance the advance
     * @throws IOException if a frame fails
     */
    void advance(@NotNull SimulationAdvance advance) throws IOException {
        this.getControl().advance(advance);
        this.runFrames(advance::isDone);
    }

    private void runFrames(@NotNull BooleanSupplier condition) throws IOException {
        for (int frame = 0; frame < FRAME_LIMIT; frame++) {
            this.time += FRAME_MILLISECONDS;

            this.client.runFrame(this.time, FRAME_WIDTH, FRAME_HEIGHT);

            if (condition.getAsBoolean()) {
                return;
            }
        }

        Assertions.fail("The condition did not hold within " + FRAME_LIMIT + " frames.");
    }

    @Override
    public void close() throws IOException, ModException {
        try (this.source; this.host) {
            this.client.close();
        }
    }
}
