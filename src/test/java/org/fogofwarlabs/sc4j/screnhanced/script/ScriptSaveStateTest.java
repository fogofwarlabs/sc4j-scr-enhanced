package org.fogofwarlabs.sc4j.screnhanced.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.PlayerResultEvent;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Tests the saved state of a script game: a state part of another format, version or build, or one that ends early, is refused before anything
 * is restored, a script that did not start cannot be saved, and a plugin that waits for its saved state ignores the game until it reads it.
 */
final class ScriptSaveStateTest {
    private static final @NotNull String MAIN_NAME = "main.js";
    private static final @NotNull String MANIFEST = "{\"name\": \"Test\", \"main\": \"" + MAIN_NAME + "\", \"api\": \"1\"}";

    private static final int MAP_TILE_SIZE = 4;
    private static final int MAP_TILESET = 0;

    private static final @NotNull String OTHER_MOD_VERSION = "0.0.1-other";

    /**
     * The player slot and team of the result event and the mod command the waiting plugin ignores, and the size of the command.
     */
    private static final int PLAYER_SLOT = 0;
    private static final int PLAYER_TEAM = 0;
    private static final int MOD_COMMAND_SIZE = 4;

    /**
     * Writes the leading fields of a state part: the format, the mod and engine versions and the save identity.
     */
    private static byte @NotNull [] writeLeading(int format, @NotNull String modVersion, @NotNull String engineVersion, byte @NotNull [] identity) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(format);
            output.writeUTF(modVersion);
            output.writeUTF(engineVersion);
            output.write(identity);
        }

        return bytes.toByteArray();
    }

    private static @NotNull ScriptPackage createPackage() throws IOException {
        return ScriptPackage.create(ScriptManifest.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)),
                                    Map.of(MAIN_NAME, "var frames = 0;".getBytes(StandardCharsets.UTF_8)), Map.of());
    }

    private static @NotNull ScriptSimulationPlugin createPlugin(@NotNull Game game) throws IOException {
        return new ScriptSimulationPlugin(TestScriptHostUtils.getHost(), game, createPackage(), ScriptResources.EMPTY, new byte[0]);
    }

    private static long computeHash(@NotNull ScriptSimulationPlugin plugin) {
        StateHash hash = new StateHash();

        plugin.contributeStateHash(hash, StateScope.SHARED);

        return hash.getValue();
    }

    private static @NotNull Game createGame() {
        return Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, MAP_TILESET, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);
    }


    @Test
    void a_state_part_of_another_format_version_build_or_length_is_refused() throws IOException {
        Game game = createGame();
        ScriptSimulationPlugin plugin = createPlugin(game);

        try {
            ScriptSaveState state = new ScriptSaveState(plugin, game);
            ScriptHost host = plugin.getRuntime().getHost();
            String modVersion = host.getModVersion();
            String engineVersion = host.getEngineVersion();
            byte[] identity = plugin.getRuntime().computeSaveIdentity();
            byte[] otherIdentity = identity.clone();

            otherIdentity[0]++;

            byte[] otherFormat = writeLeading(ScriptSaveState.FORMAT + 1, modVersion, engineVersion, identity);
            byte[] otherVersion = writeLeading(ScriptSaveState.FORMAT, OTHER_MOD_VERSION, engineVersion, identity);
            byte[] otherBuild = writeLeading(ScriptSaveState.FORMAT, modVersion, engineVersion, otherIdentity);
            byte[] early = writeLeading(ScriptSaveState.FORMAT, modVersion, engineVersion, new byte[identity.length - 1]);

            String otherFormatMessage = Exceptions.format("The saved game's script state has the format {0}; this is {1}.",
                                                          ScriptSaveState.FORMAT + 1, ScriptSaveState.FORMAT);
            String otherVersionMessage = Exceptions.format("The saved game's script was saved by SC:R Enhanced {0} on SC4J {1}; this is {2} on {3}.",
                                                           OTHER_MOD_VERSION, engineVersion, modVersion, engineVersion);

            Assertions.assertEquals(otherFormatMessage,
                                    Assertions.assertThrows(IOException.class, () -> state.readLeading(otherFormat)).getMessage());
            Assertions.assertEquals(otherFormatMessage,
                                    Assertions.assertThrows(IOException.class, () -> ScriptSaveState.checkSaver(otherFormat, host)).getMessage());
            Assertions.assertEquals(otherVersionMessage,
                                    Assertions.assertThrows(IOException.class, () -> state.readLeading(otherVersion)).getMessage());
            Assertions.assertEquals(otherVersionMessage,
                                    Assertions.assertThrows(IOException.class, () -> ScriptSaveState.checkSaver(otherVersion, host)).getMessage());
            Assertions.assertDoesNotThrow(() -> ScriptSaveState.checkSaver(otherBuild, host), "the versions are checked before the build");
            Assertions.assertEquals(Exceptions.format("The saved game's script was saved by another build of SC:R Enhanced {0}.", modVersion),
                                    Assertions.assertThrows(IOException.class, () -> state.readLeading(otherBuild)).getMessage());
            Assertions.assertEquals("The saved game's script state ends early.",
                                    Assertions.assertThrows(IOException.class, () -> state.readLeading(early)).getMessage());
        } finally {
            plugin.close();
        }
    }

    @Test
    void a_plugin_that_waits_for_its_saved_state_ignores_the_game() throws IOException {
        Game game = createGame();
        ScriptSimulationPlugin waiting = ScriptSimulationPlugin.createLoaded(TestScriptHostUtils.getHost(), game,
                                                                             createPackage(), ScriptResources.EMPTY, new byte[0]);

        try {
            ScriptSimulationPlugin unstarted = createPlugin(game);

            try {
                Player player = new Player(PLAYER_SLOT, PLAYER_SLOT, PlayerTypes.HUMAN, ScrRaceIds.TERRAN, PLAYER_TEAM);

                game.getPlayerTable().setPlayer(PLAYER_SLOT, player);

                long waitingHash = computeHash(waiting);
                long unstartedHash = computeHash(unstarted);

                Assertions.assertTrue(waiting.allowsSave(), "a game that loads the saved script reads the saved game");

                waiting.onFrameStarted();
                waiting.onEvent(new PlayerResultEvent(PLAYER_SLOT, Player.VICTORY_STATE_VICTORY));
                waiting.onModCommand(player, new byte[MOD_COMMAND_SIZE]);
                unstarted.onEvent(new PlayerResultEvent(PLAYER_SLOT, Player.VICTORY_STATE_VICTORY));

                Assertions.assertEquals(waitingHash, computeHash(waiting), "the waiting plugin neither starts the script nor queues the event");
                Assertions.assertTrue(waiting.allowsSave());
                Assertions.assertNotEquals(unstartedHash, computeHash(unstarted), "a plugin that does not wait queues the event");
            } finally {
                unstarted.close();
            }
        } finally {
            waiting.close();
        }
    }

    @Test
    void a_script_that_did_not_start_cannot_be_saved() throws IOException {
        ScriptSimulationPlugin plugin = createPlugin(createGame());

        try {
            Assertions.assertFalse(plugin.allowsSave());
        } finally {
            plugin.close();
        }
    }
}
