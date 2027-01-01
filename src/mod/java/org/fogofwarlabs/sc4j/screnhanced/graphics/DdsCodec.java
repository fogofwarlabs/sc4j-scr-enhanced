package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PictureCodec;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PictureCodecs;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import java.util.List;

/**
 * Decodes the first level of DDS files in the formats of the game's DDS reader ({@link DdsFile}). A file without alpha gives an opaque picture.
 */
public final class DdsCodec implements PictureCodec {
    private static final @NotNull String NAME = "DDS";
    private static final byte @NotNull [] SIGNATURE = {'D', 'D', 'S', ' '};

    /**
     * Creates a {@link DdsCodec} instance.
     */
    public DdsCodec() {
    }

    /**
     * @return {@code DDS}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Tests whether contents start like a file of the format; the contents may still be damaged.
     *
     * @param contents the contents of the file
     * @return {@code true} if the contents start with the DDS signature, {@code false} otherwise
     */
    @Override
    public boolean matches(byte @NotNull [] contents) {
        return contents.length >= SIGNATURE.length && Arrays.equals(contents, 0, SIGNATURE.length, SIGNATURE, 0, SIGNATURE.length);
    }

    /**
     * Decodes a picture.
     *
     * @param contents the contents of the file
     * @return the pixels as straight-alpha colours
     * @throws IOException if the contents cannot be decoded or the picture is larger than {@link PictureCodecs#MAXIMUM_EXTENT} pixels a side
     */
    @Override
    public @NotNull PixelStorage read(byte @NotNull [] contents) throws IOException {
        DdsFile file = DdsFile.parse(contents);

        try {
            ByteContent pixels = ByteContent.wrap(MemorySegment.ofArray(file.decodeRgba()));

            return PixelStorage.of(PixelFormat.RGBA_8888, file.getWidth(), file.getHeight(), List.of(pixels));
        } catch (RuntimeException exception) {
            throw Exceptions.newIOException(exception, "The DDS cannot be decoded: {0}", exception.getMessage());
        }
    }
}
