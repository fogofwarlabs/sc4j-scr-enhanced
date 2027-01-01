package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.Future;

/**
 * Gives the sprite sheet of frames of a {@link PictureSheet} or of its shadow picture ({@link PictureSheetConverter#createSheet}). The sheet is
 * created once, on a work lane, when it is first asked for, and kept as long as this source. Frames that cannot be converted give no sheet
 * and one warning with the name of the picture sheet.
 */
final class PreparedPictureSheet implements PreparedSheet {
    private static final @NotNull Logger LOGGER = Logger.of(PreparedPictureSheet.class);
    private static final @NotNull String TASK_NAME = "picture-sheet-converter";

    private final @NotNull PictureSheet picture;
    private final int @NotNull [] frames;
    private final boolean shadow;

    private final @NotNull WorkLane worker;

    private boolean started;
    /**
     * The running conversion, or {@code null} while none runs.
     */
    private @Nullable Future<SpriteSheet> conversion;
    private @Nullable SpriteSheet sheet;

    /**
     * Creates a {@link PreparedPictureSheet} instance.
     *
     * @param picture the sheet
     * @param frames  the sheet frame of each sprite frame, copied
     * @param shadow  {@code true} for the sprite sheet of the shadow picture, {@code false} for that of the picture
     * @param worker  the lane that converts the frames
     */
    PreparedPictureSheet(@NotNull PictureSheet picture, int @NotNull [] frames, boolean shadow, @NotNull WorkLane worker) {
        this.picture = picture;
        this.frames  = frames.clone();
        this.shadow  = shadow;

        this.worker = worker;

        this.started    = false;
        this.conversion = null;
        this.sheet      = null;
    }

    /**
     * Finds the sprite sheet prepared last, starting the preparation first if there is none or its source changed.
     *
     * @return the sprite sheet, or {@code null} until one is ready or when the source gives none
     * @throws IllegalStateException if the preparation starts and its work scope is closed
     */
    @Override
    public @Nullable SpriteSheet findSheet() {
        Future<SpriteSheet> current = this.conversion;

        if (current != null && current.isDone()) {
            this.conversion = null;
            this.sheet      = current.state() == Future.State.SUCCESS ? current.resultNow() : null;

            if (current.state() == Future.State.FAILED) {
                String cause = current.exceptionNow().getMessage();

                LOGGER.warning("PICTURE SHEET: the frames of {0} cannot be converted: {1}", this.picture.getName(), cause);
            }
        }

        if (!this.started) {
            this.conversion = this.worker.submit(TASK_NAME, () -> PictureSheetConverter.createSheet(this.picture, this.frames, this.shadow));
            this.started    = true;
        }

        return this.sheet;
    }

    /**
     * @return {@code true} if a preparation of the sheet runs, {@code false} otherwise
     */
    @Override
    public boolean isPreparing() {
        return this.conversion != null;
    }
}
