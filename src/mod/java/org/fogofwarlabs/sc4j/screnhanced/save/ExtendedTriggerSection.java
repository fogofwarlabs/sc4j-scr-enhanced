package org.fogofwarlabs.sc4j.screnhanced.save;

import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.save.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerRecordCodec;
import org.jetbrains.annotations.NotNull;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Writes and restores running trigger records and unit properties with DWORD record counts.
 * <p>
 * A section holds the initially-active bytes of players {@code 0}..{@code 7} and their DWORD running record counts. The running records of each
 * player follow in player and evaluation order as their classic bytes ({@link ScrTriggerContext#getPlayerRecord}), in sections of at most
 * {@code 4096} records; a {@code 0x500}-byte section of the map's unit property records follows.
 */
public final class ExtendedTriggerSection implements SaveSection {
    /**
     * The most running records one section holds.
     */
    private static final int SECTION_RECORD_COUNT = 0x1000;
    /**
     * The size of the first section: the initially-active bytes and the DWORD record counts.
     */
    private static final int HEADER_SIZE = PlayerTable.PLAYABLE_PLAYER_SLOTS + PlayerTable.PLAYABLE_PLAYER_SLOTS * Integer.BYTES;

    /**
     * Writes the part of a trigger context.
     *
     * @param triggers the trigger context
     * @param output   the file output
     * @throws IllegalStateException if the classic players of the trigger context have not been bound
     */
    static void writeRecords(@NotNull ScrTriggerContext triggers, @NotNull SaveFileWriter output) {
        ByteBuffer header = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        header.put(triggers.getSavedInitiallyActive());

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            header.putInt(triggers.getPlayerRecordCount(player));
        }

        output.writeSection(header.array());

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            int count = triggers.getPlayerRecordCount(player);

            for (int start = 0; start < count; start += SECTION_RECORD_COUNT) {
                int end = Math.min(count, start + SECTION_RECORD_COUNT);
                ByteBuffer records = ByteBuffer.allocate((end - start) * TriggerRecordCodec.RECORD_SIZE);

                for (int index = start; index < end; index++) {
                    records.put(triggers.getPlayerRecord(player, index));
                }

                output.writeSection(records.array());
            }
        }

        output.writeSection(triggers.getSavedUnitProperties());
    }

    /**
     * Reads the part into a trigger context.
     *
     * @param triggers the trigger context
     * @param input    the file input
     * @throws UncheckedIOException  if a record count is negative or a section is malformed or not of its size
     * @throws IllegalStateException if the classic players of the trigger context have not been bound
     */
    static void readRecords(@NotNull ScrTriggerContext triggers, @NotNull SaveFileReader input) {
        ByteBuffer header = ByteBuffer.wrap(readSection(input, HEADER_SIZE)).order(ByteOrder.LITTLE_ENDIAN);
        byte[] initiallyActive = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        header.get(initiallyActive);

        triggers.restoreSavedInitiallyActive(initiallyActive);

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            int count = header.getInt();

            if (count < 0) {
                throw SaveFileReader.createFailure("The saved game has {0} running trigger records of player {1}.",
                                                   Integer.toUnsignedString(count), player);
            }

            triggers.clearPlayerRecords(player);

            for (int start = 0; start < count; start += SECTION_RECORD_COUNT) {
                int end = Math.min(count, start + SECTION_RECORD_COUNT);

                triggers.appendSavedPlayerRecords(player, readSection(input, (end - start) * TriggerRecordCodec.RECORD_SIZE));
            }
        }

        triggers.restoreSavedUnitProperties(readSection(input, ScrTriggerContext.UNIT_PROPERTIES_SIZE));
    }

    /**
     * Reads one section that decodes to exactly its size.
     *
     * @param input the file input
     * @param size  the decoded size of the section
     * @return the decoded section
     * @throws UncheckedIOException if the section is malformed or not of its size
     */
    private static byte @NotNull [] readSection(@NotNull SaveFileReader input, int size) {
        int position = input.getPosition();
        byte[] section = input.readSection(size);

        if (section.length != size) {
            throw SaveFileReader.createFailure("The saved section at {0} holds {1} bytes, not {2}.", position, section.length, size);
        }

        return section;
    }


    /**
     * Creates an {@link ExtendedTriggerSection} instance.
     */
    public ExtendedTriggerSection() {
    }

    /**
     * Writes the part from the saved game.
     *
     * @param context the saved game
     * @param output  the file output
     * @throws IllegalStateException if the game has no trigger context or its classic players have not been bound
     */
    @Override
    public void write(@NotNull SaveGameContext context, @NotNull SaveFileWriter output) {
        writeRecords(SaveGameUtils.require(context.getGame().getTriggerContext(), "trigger context"), output);
    }

    /**
     * Reads the part into the restored game.
     *
     * @param context the restored game
     * @param input   the file input
     * @throws UncheckedIOException  if a record count is negative or a section is malformed or not of its size
     * @throws IllegalStateException if the game has no trigger context or its classic players have not been bound
     */
    @Override
    public void read(@NotNull SaveGameContext context, @NotNull SaveFileReader input) {
        readRecords(SaveGameUtils.require(context.getGame().getTriggerContext(), "trigger context"), input);
    }
}
