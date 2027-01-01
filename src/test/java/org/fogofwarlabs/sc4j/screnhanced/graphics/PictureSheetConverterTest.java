package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.AnimTextureUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrFrameProperties;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that {@link PictureSheetConverter} converts the frames of a sheet in a given order to GRPs and sprite sheets, and quantizes terrain
 * pictures.
 */
final class PictureSheetConverterTest {
    private static final int FRAME_SIZE = 4;
    private static final int TILE_SIZE = 32;
    private static final int BYTE_MASK = 0xFF;
    private static final int OPAQUE_RED = 0xFFFF0000;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int TEAM_STRENGTH = 0xFF000000;
    private static final int OPAQUE_BLACK = 0xFF000000;
    private static final int RED_SHIFT = 16;
    private static final int ALPHA_SHIFT = 24;

    /**
     * Creates a palette whose entry {@code n} is red {@code n} and black otherwise.
     */
    private static @NotNull Palette createPalette() {
        int[] colors = new int[Palette.MAXIMUM_SIZE];

        for (int index = 0; index < colors.length; index++) {
            colors[index] = OPAQUE_BLACK | index << RED_SHIFT;
        }

        return new Palette(colors);
    }

    /**
     * Creates a sheet of two frames side by side: frame {@code 0} red in its left half and transparent in its right half, frame {@code 1} white
     * with full team colour strength.
     */
    private static @NotNull PictureSheet createSheet(int scale) {
        int side = FRAME_SIZE * scale;
        int[] colors = new int[side * 2 * side];
        int[] team = new int[colors.length];

        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side * 2; x++) {
                int offset = y * side * 2 + x;

                if (x < side / 2) {
                    colors[offset] = OPAQUE_RED;
                } else if (x >= side) {
                    colors[offset] = OPAQUE_WHITE;
                    team[offset]   = TEAM_STRENGTH;
                }
            }
        }

        Picture picture = new Picture(PixelStorage.ofRgba(side * 2, side, colors));
        Picture teamColor = new Picture(PixelStorage.ofRgba(side * 2, side, team));
        SheetLayout layout = SheetLayout.create(side * 2, side, side, side, SheetLayout.ALL_FRAMES, 1, scale, SheetLayout.NO_ANCHOR,
                                                SheetLayout.NO_ANCHOR);

        return PictureSheet.create("sheet.png", picture, layout, teamColor, null, null);
    }

    /**
     * Reads a texel of the top row of a frame of a layer.
     */
    private static int readPixel(@NotNull SpriteSheet sheet, @NotNull LayerRole role, int frameIndex, int column) throws IOException {
        SpriteFrame frame = sheet.getLayout().getFrame(frameIndex);
        int unitsPerTexel = ImageFileScenario.getUnitsPerTexel(sheet);
        int[] pixel = new int[1];

        sheet.getLayer(role).getStorage().readArgb(0, frame.getAtlasX() / unitsPerTexel + column, frame.getAtlasY() / unitsPerTexel, 1, 1, pixel, 0);

        return pixel[0];
    }


    @Test
    void create_grp_should_quantize_each_frame_onto_the_canvas() throws IOException {
        PictureSheetConverter converter = new PictureSheetConverter(createPalette());
        GrpFile grp = GrpFile.parse(converter.createGrp(createSheet(2), new int[]{0, 1, 1}));
        byte[] first = grp.decodeFrame(0).getPixels();
        byte[] second = grp.decodeFrame(1).getPixels();

        Assertions.assertEquals(3, grp.getFrameCount());
        Assertions.assertEquals(FRAME_SIZE, grp.getWidth());
        Assertions.assertEquals(FRAME_SIZE, grp.getHeight());
        Assertions.assertEquals(PictureSheetConverter.LAST_COLOR_INDEX, first[0] & BYTE_MASK, "red is the nearest entry outside the reserved ones");
        Assertions.assertEquals(0, first[FRAME_SIZE - 1], "a transparent pixel is index 0");
        Assertions.assertEquals(PictureSheetConverter.FIRST_TEAM_INDEX, second[0], "a bright team color pixel is the first team index");
        Assertions.assertEquals(FRAME_SIZE / 2, grp.getFrameWidth(0), "the frame rectangle covers the opaque pixels");
    }

    @Test
    void create_sheet_should_hold_one_frame_per_given_frame_with_the_team_color_layer() throws IOException {
        SpriteSheet hd = PictureSheetConverter.createSheet(createSheet(4), new int[]{1, 0, 1, 1}, false);
        SpriteLayout layout = hd.getLayout();

        Assertions.assertEquals(1, ImageFileScenario.getUnitsPerTexel(hd));
        Assertions.assertEquals(4, layout.getFrameCount());
        Assertions.assertEquals(layout.getFrame(0).getAtlasX(), layout.getFrame(2).getAtlasX(), "equal frames share their atlas cell");
        Assertions.assertNotEquals(layout.getFrame(0).getAtlasX(), layout.getFrame(1).getAtlasX());
        Assertions.assertTrue(ScrFrameProperties.isCanvasPlaced(layout.getValues(ScrFrameProperties.FLAGS).get(3)));
        Assertions.assertEquals(OPAQUE_WHITE, readPixel(hd, LayerRoles.COLOR, 0, 0));
        Assertions.assertEquals(OPAQUE_WHITE, readPixel(hd, LayerRoles.TEAM_MASK, 0, 0), "the strength is in every channel");
        Assertions.assertEquals(OPAQUE_RED, readPixel(hd, LayerRoles.COLOR, 1, 0));
        Assertions.assertEquals(0, readPixel(hd, LayerRoles.COLOR, 1, FRAME_SIZE * 4 - 1) >>> ALPHA_SHIFT);
        Assertions.assertEquals(0, readPixel(hd, LayerRoles.TEAM_MASK, 1, 0));
    }

    @Test
    void create_sheet_should_make_an_hd2_sheet_of_scale_1_and_2() throws IOException {
        for (int scale = 1; scale <= 2; scale++) {
            SpriteSheet hd2 = PictureSheetConverter.createSheet(createSheet(scale), new int[]{0, 1}, false);
            SpriteLayout layout = hd2.getLayout();

            Assertions.assertEquals(2, ImageFileScenario.getUnitsPerTexel(hd2));
            Assertions.assertEquals(FRAME_SIZE * AnimTextureUtils.UNIT_SCALE, layout.getBoxWidth(), "the canvas is in layout units");
            Assertions.assertEquals(FRAME_SIZE * AnimTextureUtils.UNIT_SCALE, layout.getFrame(1).getWidth());
            Assertions.assertEquals(OPAQUE_RED, readPixel(hd2, LayerRoles.COLOR, 0, FRAME_SIZE - 1));
            Assertions.assertEquals(OPAQUE_WHITE, readPixel(hd2, LayerRoles.COLOR, 1, FRAME_SIZE * 2 - 1));
        }
    }

    @Test
    void create_sheet_should_place_the_frame_on_the_canvas_of_its_anchor() {
        int side = FRAME_SIZE * 4;
        Picture picture = new Picture(PixelStorage.ofRgba(side, side, new int[side * side]));
        PictureSheet sheet = PictureSheet.create("anchored.png", picture,
                                                 SheetLayout.create(side, side, side, side, 1, 1, 4, 0, SheetLayout.NO_ANCHOR),
                                                 null, picture, null);
        SpriteSheet shadow = PictureSheetConverter.createSheet(sheet, new int[]{0}, true);
        SpriteLayout layout = shadow.getLayout();

        Assertions.assertEquals(side * 2, layout.getBoxWidth());
        Assertions.assertEquals(layout.getAnchorX(), layout.getFrame(0).getX(), "the left edge lies on the anchor");
        Assertions.assertFalse(shadow.hasLayer(LayerRoles.TEAM_MASK));
    }

    @Test
    void create_sheet_should_reject_no_frames_and_a_frame_outside_the_sheet() {
        PictureSheet sheet = createSheet(4);

        Assertions.assertThrows(IllegalArgumentException.class, () -> PictureSheetConverter.createSheet(sheet, new int[0], false));
        Assertions.assertThrows(IllegalArgumentException.class, () -> PictureSheetConverter.createSheet(sheet, new int[]{0, 2}, false));
    }

    @Test
    void count_sheet_bytes_should_count_one_byte_per_texel_and_layer_of_each_distinct_frame() {
        SheetLayout layout = SheetLayout.create(64, 64, 32, 32, SheetLayout.ALL_FRAMES, 1, 2, SheetLayout.NO_ANCHOR, SheetLayout.NO_ANCHOR);

        Assertions.assertEquals(4L * 32 * 32, PictureSheetConverter.countSheetBytes(layout, new int[]{0, 1, 2, 3}, false, false));
        Assertions.assertEquals(4L * 32 * 32 * 3, PictureSheetConverter.countSheetBytes(layout, new int[]{0, 1, 2, 3}, true, true));
        Assertions.assertEquals(2L * 32 * 32, PictureSheetConverter.countSheetBytes(layout, new int[]{0, 1, 1, 0, 1}, false, false),
                                "repeated frames share their atlas cell");
    }

    @Test
    void quantize_tile_should_draw_the_opaque_blocks_in_the_nearest_palette_entry() {
        PictureSheetConverter converter = new PictureSheetConverter(createPalette());
        int side = TILE_SIZE * 2;
        int[] colors = new int[side * side];

        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side / 2; x++) {
                colors[y * side + x] = OPAQUE_RED;
            }
        }

        byte[] coverage = new byte[TILE_SIZE * TILE_SIZE];
        byte[] pixels = converter.quantizeTile(new Picture(PixelStorage.ofRgba(side, side, colors)), coverage);

        Assertions.assertEquals(PictureSheetConverter.LAST_COLOR_INDEX, pixels[0] & BYTE_MASK);
        Assertions.assertEquals(1, coverage[TILE_SIZE / 2 - 1]);
        Assertions.assertEquals(0, coverage[TILE_SIZE / 2]);
        Assertions.assertEquals(0, pixels[TILE_SIZE - 1]);

        Picture uneven = new Picture(PixelStorage.ofRgba(TILE_SIZE + 1, TILE_SIZE, new int[(TILE_SIZE + 1) * TILE_SIZE]));

        Assertions.assertThrows(IllegalArgumentException.class, () -> converter.quantizeTile(uneven, new byte[TILE_SIZE * TILE_SIZE]));
    }

    @Test
    void create_grp_should_refuse_a_frame_outside_the_sheet() {
        PictureSheetConverter converter = new PictureSheetConverter(createPalette());

        Assertions.assertThrows(IllegalArgumentException.class, () -> converter.createGrp(createSheet(1), new int[]{2}));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PictureSheetConverter(new Palette(new int[3])));
    }
}
