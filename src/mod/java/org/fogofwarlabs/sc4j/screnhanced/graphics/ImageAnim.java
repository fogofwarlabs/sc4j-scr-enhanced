package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.jetbrains.annotations.NotNull;

/**
 * The frames that an image draws in the HD and HD2 graphics instead of its installed anim ({@link ImageGraphics}), of asset scale {@code 4} (HD) or
 * {@code 2} (HD2). Their sprite sheet is prepared off the drawing thread when it is first drawn:
 * <ul>
 *     <li>A single-entry anim with a canvas and a block-compressed {@code diffuse} layer, in a byte range that is not copied and never changes,
 *     is parsed as {@link EmbeddedAnim} parses an anim in game memory and kept within the anim budget of its game
 *     ({@link ImageReplacements#readAnim}).</li>
 *     <li>Frames of a {@link PictureSheet} are converted once and kept ({@link ImageReplacements#createSheetGraphics}).</li>
 * </ul>
 */
public final class ImageAnim {
    private final @NotNull String name;
    private final int scale;
    private final @NotNull PreparedSheet source;

    /**
     * Creates an {@link ImageAnim} instance.
     *
     * @param name   the name of the anim or of the picture sheet
     * @param scale  the asset scale of the sprite sheet
     * @param source gives the sprite sheet
     */
    ImageAnim(@NotNull String name, int scale, @NotNull PreparedSheet source) {
        this.name   = name;
        this.scale  = scale;
        this.source = source;
    }

    /**
     * @return the name of the anim or of the picture sheet
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the asset scale of the sprite sheet: {@code 4} for HD, {@code 2} for HD2
     */
    public int getScale() {
        return this.scale;
    }

    /**
     * @return {@code true} if the sprite sheet is of the HD scale, {@code false} if it is of the HD2 scale
     */
    public boolean isHd() {
        return this.scale == EmbeddedAnim.HD_SCALE;
    }

    /**
     * @return the source of the sprite sheet
     */
    @NotNull PreparedSheet getSource() {
        return this.source;
    }
}
