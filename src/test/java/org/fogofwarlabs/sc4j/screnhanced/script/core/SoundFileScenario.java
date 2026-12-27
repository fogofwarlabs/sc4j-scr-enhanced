package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Creates the small sound files of the sound tests.
 */
final class SoundFileScenario {
    /**
     * The format of {@link #createWave()}: a RIFF WAVE of 8-bit mono PCM at 11025 Hz.
     */
    private static final int SAMPLE_RATE = 11025;
    private static final int SAMPLE_COUNT = 16;
    private static final int SILENT_SAMPLE = 0x80;
    private static final int WAVE_HEADER_SIZE = 44;
    private static final int FORMAT_CHUNK_SIZE = 16;
    private static final short PCM_FORMAT = 1;
    private static final short MONO = 1;
    private static final short SAMPLE_BITS = 8;
    /**
     * The bytes of the RIFF size field and of the RIFF chunk header before the WAVE form.
     */
    private static final int RIFF_HEADER_SIZE = 8;
    /**
     * The one page of {@link #createOggVorbis()}: its flag of the first page of a stream, its serial number and the Vorbis identification header
     * it holds, whose last byte ends the header.
     */
    private static final byte OGG_FIRST_PAGE = 2;
    private static final int OGG_SERIAL_NUMBER = 1;
    private static final int OGG_PAGE_HEADER_SIZE = 28;
    private static final byte IDENTIFICATION_HEADER_SIZE = 30;
    private static final byte IDENTIFICATION_PACKET = 1;
    private static final byte BLOCK_SIZES = (byte) 0xB8;
    private static final byte FRAMING_BIT = 1;

    /**
     * Creates a RIFF WAVE of silent 8-bit mono PCM samples.
     *
     * @return the file bytes
     */
    static byte @NotNull [] createWave() {
        ByteBuffer wave = ByteBuffer.allocate(WAVE_HEADER_SIZE + SAMPLE_COUNT).order(ByteOrder.LITTLE_ENDIAN);

        wave.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(WAVE_HEADER_SIZE - RIFF_HEADER_SIZE + SAMPLE_COUNT)
            .put("WAVE".getBytes(StandardCharsets.US_ASCII));
        wave.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(FORMAT_CHUNK_SIZE).putShort(PCM_FORMAT).putShort(MONO).putInt(SAMPLE_RATE)
            .putInt(SAMPLE_RATE * MONO * SAMPLE_BITS / Byte.SIZE).putShort((short) (MONO * SAMPLE_BITS / Byte.SIZE)).putShort(SAMPLE_BITS);
        wave.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(SAMPLE_COUNT);

        while (wave.hasRemaining()) {
            wave.put((byte) SILENT_SAMPLE);
        }

        return wave.array();
    }

    /**
     * Creates the first page of a mono Ogg Vorbis file, which holds the Vorbis identification header.
     *
     * @return the file bytes
     */
    static byte @NotNull [] createOggVorbis() {
        ByteBuffer ogg = ByteBuffer.allocate(OGG_PAGE_HEADER_SIZE + IDENTIFICATION_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        // The page header: the version, the flags, the granule position, the serial and sequence numbers, the checksum and one segment.
        ogg.put("OggS".getBytes(StandardCharsets.US_ASCII)).put((byte) 0).put(OGG_FIRST_PAGE).putLong(0).putInt(OGG_SERIAL_NUMBER).putInt(0).putInt(0)
           .put((byte) 1).put(IDENTIFICATION_HEADER_SIZE);
        // The identification header: the version, the channels, the sample rate, three bit rates, the block sizes and the framing bit.
        ogg.put(IDENTIFICATION_PACKET).put("vorbis".getBytes(StandardCharsets.US_ASCII)).putInt(0).put((byte) MONO).putInt(SAMPLE_RATE)
           .putInt(0).putInt(0).putInt(0).put(BLOCK_SIZES).put(FRAMING_BIT);

        return ogg.array();
    }


    private SoundFileScenario() {
    }
}
