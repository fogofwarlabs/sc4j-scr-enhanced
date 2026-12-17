package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileReader;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileWriter;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerRecordCodec;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Checks that the extended trigger part restores more running trigger records of one player than a WORD counts and refuses a negative count.
 */
final class ExtendedTriggerSectionTest {
    /**
     * The largest record count a WORD holds.
     */
    private static final int WORD_RECORD_COUNT = 0xFFFF;
    /**
     * The running records of player 0, two more than a WORD counts.
     */
    private static final int RECORD_COUNT = WORD_RECORD_COUNT + 2;
    /**
     * The running records of player 1.
     */
    private static final int OTHER_RECORD_COUNT = 3;
    /**
     * The running records player 1 has before the read.
     */
    private static final int REPLACED_RECORD_COUNT = 1;

    /**
     * The amount DWORD of the first condition of a {@code TRIG} record, which holds the record's index.
     */
    private static final int CONDITION_AMOUNT_OFFSET = 8;
    /**
     * The size of the first section of the part: the initially-active bytes and the DWORD record counts.
     */
    private static final int HEADER_SIZE = PlayerTable.PLAYABLE_PLAYER_SLOTS + PlayerTable.PLAYABLE_PLAYER_SLOTS * Integer.BYTES;

    /**
     * The initially-active bytes of the saved context.
     */
    private static final byte @NotNull [] INITIALLY_ACTIVE = {1, 0, 1, 0, 1, 0, 1, 0x7E};

    private static @NotNull ScrTriggerContext createContext() {
        Player[] players = new Player[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        ScrTriggerContext context = new ScrTriggerContext();

        for (int index = 0; index < players.length; index++) {
            players[index] = new Player(index, index, PlayerTypes.HUMAN, 0, 0);
        }

        context.initializeClassicPlayerRecords(players);

        return context;
    }

    private static byte @NotNull [] createRecords(int count) {
        ByteBuffer records = ByteBuffer.allocate(count * TriggerRecordCodec.RECORD_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        for (int index = 0; index < count; index++) {
            records.putInt(index * TriggerRecordCodec.RECORD_SIZE + CONDITION_AMOUNT_OFFSET, index);
        }

        return records.array();
    }


    @Test
    void read_records_should_restore_more_running_records_than_a_word_counts() {
        ScrTriggerContext saved = createContext();
        ScrTriggerContext restored = createContext();
        SaveFileWriter output = new SaveFileWriter();

        saved.restoreSavedInitiallyActive(INITIALLY_ACTIVE);
        saved.appendSavedPlayerRecords(0, createRecords(RECORD_COUNT));
        saved.appendSavedPlayerRecords(1, createRecords(OTHER_RECORD_COUNT));
        restored.appendSavedPlayerRecords(1, createRecords(REPLACED_RECORD_COUNT));

        ExtendedTriggerSection.writeRecords(saved, output);
        ExtendedTriggerSection.readRecords(restored, new SaveFileReader(output.toByteArray(), 0));

        Assertions.assertArrayEquals(INITIALLY_ACTIVE, restored.getSavedInitiallyActive());
        Assertions.assertEquals(RECORD_COUNT, restored.getPlayerRecordCount(0));
        Assertions.assertEquals(OTHER_RECORD_COUNT, restored.getPlayerRecordCount(1), "The saved records replace the player's records.");
        Assertions.assertEquals(RECORD_COUNT + OTHER_RECORD_COUNT, restored.getSavedRecordCount());

        for (int index : new int[]{0, WORD_RECORD_COUNT, RECORD_COUNT - 1}) {
            Assertions.assertArrayEquals(saved.getPlayerRecord(0, index), restored.getPlayerRecord(0, index));
        }

        for (int index = 0; index < OTHER_RECORD_COUNT; index++) {
            Assertions.assertArrayEquals(saved.getPlayerRecord(1, index), restored.getPlayerRecord(1, index));
        }
    }

    @Test
    void read_records_should_refuse_a_negative_record_count() {
        ByteBuffer header = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        SaveFileWriter output = new SaveFileWriter();

        header.putInt(PlayerTable.PLAYABLE_PLAYER_SLOTS, -1);

        output.writeSection(header.array());

        Assertions.assertThrows(UncheckedIOException.class,
                                () -> ExtendedTriggerSection.readRecords(createContext(), new SaveFileReader(output.toByteArray(), 0)));
    }
}
