package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PictureCodecs;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PngCodec;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Reads the pictures a map script draws: a PNG file ({@link PngCodec}) or a DDS file ({@link DdsCodec}). The picture has straight-alpha
 * colours; a picture without alpha is opaque.
 */
public final class PictureFileUtils {
    private static final @NotNull PictureCodecs CODECS = new PictureCodecs(List.of(new PngCodec(), new DdsCodec()));

    /**
     * Reads a picture file.
     *
     * @param content the bytes of a PNG or DDS file
     * @param name    the name of the file for messages
     * @return the created {@link Picture} instance
     * @throws IOException if the bytes are neither PNG nor DDS, or cannot be decoded; the message names the file
     */
    public static @NotNull Picture read(byte @NotNull [] content, @NotNull String name) throws IOException {
        try {
            return new Picture(CODECS.read(content));
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "The picture {0} cannot be read: {1}", name, exception.getMessage());
        }
    }

    private PictureFileUtils() {
    }
}
