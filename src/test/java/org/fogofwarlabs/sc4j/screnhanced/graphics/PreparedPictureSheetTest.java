package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Checks that {@link PreparedPictureSheet} converts the frames of a picture sheet once, and gives no sprite sheet and one warning for frames it
 * cannot convert.
 */
final class PreparedPictureSheetTest {
    private static final @NotNull String NAME = "square.png";
    private static final int SIDE = 4;
    private static final @NotNull Duration TIMEOUT = Duration.ofSeconds(10);

    /**
     * Creates the source of one frame of a named sheet of one frame.
     */
    private static @NotNull PreparedPictureSheet createSource(@NotNull String name, int frame) {
        Picture picture = new Picture(PixelStorage.ofRgba(SIDE, SIDE, new int[SIDE * SIDE]));
        SheetLayout layout = SheetLayout.create(SIDE, SIDE, SIDE, SIDE, 1, 1, 1, SheetLayout.NO_ANCHOR, SheetLayout.NO_ANCHOR);
        PictureSheet sheet = PictureSheet.create(name, picture, layout, null, null, null);
        WorkLane worker = EmbeddedAnim.createParser(TestWorkUtils.getScope());

        return new PreparedPictureSheet(sheet, new int[]{frame}, false, worker);
    }

    /**
     * Starts the conversion of a source and waits for its end.
     */
    private static @Nullable SpriteSheet awaitSheet(@NotNull PreparedPictureSheet source) {
        return Assertions.assertTimeoutPreemptively(TIMEOUT, () -> {
            SpriteSheet sheet = source.findSheet();

            while (source.isPreparing()) {
                Thread.onSpinWait();
                sheet = source.findSheet();
            }

            return sheet;
        });
    }


    @Test
    void find_sheet_should_convert_the_frames_once() {
        PreparedPictureSheet source = createSource(NAME, 0);
        SpriteSheet sheet = awaitSheet(source);

        Assertions.assertNotNull(sheet);
        Assertions.assertSame(sheet, source.findSheet());
        Assertions.assertFalse(source.isPreparing());
    }

    @Test
    void find_sheet_should_give_the_sheet_of_the_other_scale_when_the_frames_cannot_be_converted() {
        PreparedPictureSheet failed = createSource(NAME, 1);
        PreparedPictureSheet other = createSource(NAME, 0);
        SpriteSheet sheet = awaitSheet(other);

        Assertions.assertNull(awaitSheet(failed));
        Assertions.assertNull(failed.findSheet());
        Assertions.assertFalse(failed.isPreparing(), "the conversion is not started again");
        Assertions.assertSame(sheet, PreparedSheet.findSheet(EmbeddedAnim.HD_SCALE, failed, other));
    }

    @Test
    void find_sheet_should_warn_once_with_the_sheet_name_when_the_frames_cannot_be_converted() {
        String name = "failing.png";
        PreparedPictureSheet failed = createSource(name, 1);
        List<String> warnings = Collections.synchronizedList(new ArrayList<>());
        LogSink sink = (level, line) -> {
            if (level == LogLevel.WARNING && line.contains(name)) {
                warnings.add(line);
            }
        };

        Logging.addSink(sink);

        try {
            Assertions.assertNull(awaitSheet(failed));
            Assertions.assertNull(failed.findSheet());
        } finally {
            Logging.removeSink(sink);
        }

        Assertions.assertEquals(1, warnings.size(), warnings::toString);
    }
}
