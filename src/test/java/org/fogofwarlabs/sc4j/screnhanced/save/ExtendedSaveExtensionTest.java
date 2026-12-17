package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerRecordCodec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

/**
 * Checks the saved-game layouts the registered {@link ExtendedSaveExtension} gives a running game and a file's format mark.
 */
final class ExtendedSaveExtensionTest {
    private static final int MAP_TILE_SIZE = 1;
    private static final int MAP_TILESET = 0;

    /**
     * The running records of each player that make {@code 65536} records in all.
     */
    private static final int PLAYER_RECORD_COUNT = 0x2000;

    @Test
    void create_save_layout_should_create_the_extended_layout_only_above_65535_running_records() {
        Game game = Game.create(null, new GameMap(MAP_TILE_SIZE, MAP_TILE_SIZE, MAP_TILESET, new int[MAP_TILE_SIZE * MAP_TILE_SIZE]), 0);
        Player[] players = new Player[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        ScrTriggerContext triggers = new ScrTriggerContext();
        byte[] records = new byte[PLAYER_RECORD_COUNT * TriggerRecordCodec.RECORD_SIZE];
        int last = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1;

        for (int index = 0; index < players.length; index++) {
            players[index] = new Player(index, index, PlayerTypes.HUMAN, 0, 0);
        }

        triggers.initializeClassicPlayerRecords(players);

        game.setTriggerContext(triggers);

        Assertions.assertInstanceOf(NativeSaveLayout.class, ScrSimulationExtensionUtils.createSaveLayout(game), "No running records.");

        for (int player = 0; player < last; player++) {
            triggers.appendSavedPlayerRecords(player, records);
        }

        triggers.appendSavedPlayerRecords(last, Arrays.copyOf(records, records.length - TriggerRecordCodec.RECORD_SIZE));

        Assertions.assertInstanceOf(NativeSaveLayout.class, ScrSimulationExtensionUtils.createSaveLayout(game), "65535 running records.");

        triggers.appendSavedPlayerRecords(last, new byte[TriggerRecordCodec.RECORD_SIZE]);

        Assertions.assertInstanceOf(ExtendedSaveLayout.class, ScrSimulationExtensionUtils.createSaveLayout(game), "65536 running records.");
    }

    @Test
    void find_save_layout_should_find_the_extended_layout_by_its_format_mark() {
        Assertions.assertInstanceOf(ExtendedSaveLayout.class, ScrSimulationExtensionUtils.findSaveLayout(ExtendedSaveLayout.FORMAT_MARK));
        Assertions.assertInstanceOf(NativeSaveLayout.class, ScrSimulationExtensionUtils.findSaveLayout(SaveGameFile.FORMAT_MARK));
    }
}
