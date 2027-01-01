package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.Nullable;

/**
 * Gives a sprite sheet that is prepared off the drawing thread: the sheet of an anim in game memory or in a byte range ({@link EmbeddedAnim}) or
 * the sheet of frames of a picture ({@link PreparedPictureSheet}).
 */
interface PreparedSheet {
    /**
     * Finds the sprite sheet drawn at an asset scale: that of the source of that scale, else that of the other scale. A sheet that is not prepared
     * yet starts its preparation and is not returned until it is ready; meanwhile the source of the drawn scale gives the sheet it prepared last,
     * and the source of the other scale is asked only when the drawn scale has no source or its source prepares nothing.
     *
     * @param scale     the asset scale drawn: {@value EmbeddedAnim#HD_SCALE} for HD, {@value EmbeddedAnim#HD2_SCALE} for HD2
     * @param hdSource  the source of the HD sheet, or {@code null} for none
     * @param hd2Source the source of the HD2 sheet, or {@code null} for none
     * @return the sprite sheet, or {@code null} if no sheet is ready
     */
    static @Nullable SpriteSheet findSheet(int scale, @Nullable PreparedSheet hdSource, @Nullable PreparedSheet hd2Source) {
        PreparedSheet first = scale == EmbeddedAnim.HD2_SCALE ? hd2Source : hdSource;
        PreparedSheet second = scale == EmbeddedAnim.HD2_SCALE ? hdSource : hd2Source;
        SpriteSheet sheet = first == null ? null : first.findSheet();

        if (sheet != null || first != null && first.isPreparing() || second == null) {
            return sheet;
        }

        return second.findSheet();
    }


    /**
     * Finds the sprite sheet prepared last, starting the preparation first if there is none or its source changed.
     *
     * @return the sprite sheet, or {@code null} until one is ready or when the source gives none
     * @throws IllegalStateException if the preparation starts and its work scope is closed
     */
    @Nullable SpriteSheet findSheet();

    /**
     * @return {@code true} if a preparation of the sheet runs, {@code false} otherwise
     */
    boolean isPreparing();
}
