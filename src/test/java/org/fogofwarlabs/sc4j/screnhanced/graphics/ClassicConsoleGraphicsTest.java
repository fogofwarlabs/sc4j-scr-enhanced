package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsoleArt;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrScreenOverlay;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicConsoleAreaStructure;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicDialogStructure;
import org.fogofwarlabs.sc4j.screnhanced.memory.ClassicMemory;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Checks that {@link ClassicConsoleGraphics} places, hides, covers, masks and pictures the console dialogs, controls, readouts and resource icons
 * from EUD memory and map script settings, and restores the placement of a capture.
 */
final class ClassicConsoleGraphicsTest {
    private static final int WIDTH = ClassicMemory.SCREEN_WIDTH;
    /**
     * The first dialog and picture buffer addresses of the tests, and the distance between two dialogs.
     */
    private static final int DIALOGS = 0x0F100000;
    private static final int PICTURES = 0x0F200000;
    private static final int DIALOG_STRIDE = 0x2000;
    /**
     * The index of the menu button, the selection panel, the command card and the text box in {@link ClassicDialogStructure#DIALOGS}.
     */
    private static final int MENU = 5;
    private static final int SELECTION = 1;
    private static final int COMMAND_CARD = 0;
    private static final int TEXT_BOX = 6;
    private static final int MENU_LEFT = 550;
    private static final int MENU_TOP = 458;
    private static final int PICTURE_LEFT = 11;
    private static final int PICTURE_TOP = 412;
    private static final int PICTURE_WIDTH = 4;
    private static final int PICTURE_HEIGHT = 2;
    /**
     * The command card's first button: its ID, its index and its place in the dialog after the move.
     */
    private static final int BUTTON = 1;
    private static final int BUTTON_INDEX = 0;
    private static final int BUTTON_LEFT = 30;
    private static final int BUTTON_TOP = -40;
    /**
     * The command card's second button, its index, and the command card's place.
     */
    private static final int SECOND_BUTTON = 2;
    private static final int SECOND_BUTTON_INDEX = 1;
    private static final int COMMAND_CARD_LEFT = 496;
    private static final int COMMAND_CARD_TOP = 354;
    private static final int TEXT_BOX_LEFT = 186;
    private static final int TEXT_BOX_TOP = 381;
    private static final int WORD_MASK = 0xFFFF;
    private static final long DWORD_MASK = 0xFFFFFFFFL;
    /**
     * The picture's first row: three palette indices and a transparent {@code 0}.
     */
    private static final int PICTURE_ROW = 0x00030201;
    /**
     * A transparency row that skips the whole screen row: pairs (255, 0), (255, 0), (130, 0) and the end pair.
     */
    private static final int SKIPPED_ROW_START = 0x00FF00FF;
    private static final int SKIPPED_ROW_END = 0x00000082;
    private static final int SKIPPED_ROW_SIZE = 2 * Integer.BYTES;
    /**
     * The resource icons buffer of the tests and a GRP of one frame: the frame count and width, the height and the frame's left and top, its
     * width, height and pixel offset, and its six pixels.
     */
    private static final int ICONS = 0x0F300000;
    private static final int @NotNull [] ICON_GRP = {0x00080001, 0x02010008, 0x00100203, 0, 0x04030201, 0x00000605};
    private static final int ICON_LEFT = 1;
    private static final int ICON_TOP = 2;
    private static final int ICON_WIDTH = 3;
    private static final int ICON_HEIGHT = 2;
    /**
     * A GRP of three frames: its canvas, the left, top, width, height and pixel offset of each frame, and its pixels, which count up from
     * {@code 1}. The last frame has the pixels of the first.
     */
    private static final int ICONS_WIDTH = 8;
    private static final int ICONS_HEIGHT = 8;
    private static final int ICONS_PIXELS = 30;
    private static final int ICONS_SIZE = 44;
    private static final int @NotNull [] @NotNull [] ICON_FRAMES = {{1, 2, 3, 2, 30}, {4, 1, 2, 4, 36}, {0, 5, 3, 2, 30}};
    /**
     * The Terran console area table of the tests, the owner of its first area and the owner's picture buffer.
     */
    private static final int CONSOLE_AREAS = 0x515300;
    private static final int CONSOLE_AREAS_SIZE = 0x48;
    private static final int AREA_OWNER = 0x0F400000;
    private static final int AREA_PICTURE = 0x0F410000;
    /**
     * A place and a colour that a map script sets.
     */
    private static final int SCRIPT_LEFT = 20;
    private static final int SCRIPT_TOP = 30;
    private static final int SCRIPT_COLOR = 0xFF102030;

    private static @NotNull ClassicAddressSpace createSpace() {
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicStorageRegion(ClassicMemory.CONSOLE_TRANSPARENCY_DATA, ClassicMemory.TRANSPARENCY_DATA_SIZE));

        for (int index = 0; index < ClassicDialogStructure.DIALOGS.size(); index++) {
            ClassicDialogStructure structure = ClassicDialogStructure.DIALOGS.get(index);
            int dialog = getDialog(index);
            int picture = PICTURES + index * ClassicConsoleGraphics.PICTURE_BUFFER_SIZE;

            space.add(new ClassicStorageRegion(structure.getPointer(), Integer.BYTES));
            space.add(new ClassicStorageRegion(dialog, structure.createImage(dialog, 0, picture)));
            space.add(new ClassicStorageRegion(picture, ClassicConsoleGraphics.PICTURE_BUFFER_SIZE));
            space.writeDword(structure.getPointer(), dialog);
        }

        space.add(new ClassicStorageRegion(ClassicMemory.RESOURCE_ICONS, Integer.BYTES));
        space.add(new ClassicStorageRegion(ICONS, ClassicMemory.RESOURCE_ICONS_SIZE));
        space.writeDword(ClassicMemory.RESOURCE_ICONS, ICONS);

        space.add(new ClassicStorageRegion(CONSOLE_AREAS, CONSOLE_AREAS_SIZE));
        space.add(new ClassicStorageRegion(AREA_OWNER, ClassicDialogStructure.ENTRY_SIZE + Short.BYTES));
        space.add(new ClassicStorageRegion(AREA_PICTURE, ClassicConsoleGraphics.PICTURE_BUFFER_SIZE));
        space.writeDword(CONSOLE_AREAS + ClassicConsoleAreaStructure.OWNER_OFFSET, AREA_OWNER);
        space.writeDword(AREA_OWNER + ClassicDialogStructure.PICTURE_OFFSET, AREA_PICTURE);

        return space;
    }

    private static @NotNull ClassicConsoleGraphics observe(@NotNull ClassicAddressSpace space) {
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> null);

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));

        return graphics;
    }

    private static int getDialog(int index) {
        return DIALOGS + index * DIALOG_STRIDE;
    }

    /**
     * Writes the DWORD at an address that need not be aligned, keeping the bytes around it.
     */
    private static void writeUnaligned(@NotNull ClassicAddressSpace space, int address, int value) {
        int aligned = address & -Integer.BYTES;
        int shift = (address - aligned) * Byte.SIZE;
        long both = space.readDword(aligned) & DWORD_MASK | (long) space.readDword(aligned + Integer.BYTES) << Integer.SIZE;
        long replaced = both & ~(DWORD_MASK << shift) | (value & DWORD_MASK) << shift;

        space.writeDword(aligned, (int) replaced);
        space.writeDword(aligned + Integer.BYTES, (int) (replaced >>> Integer.SIZE));
    }

    private static void writePicture(@NotNull ClassicAddressSpace space) {
        int dialog = getDialog(SELECTION);
        int picture = PICTURES + SELECTION * ClassicConsoleGraphics.PICTURE_BUFFER_SIZE;

        space.writeDword(dialog + ClassicDialogStructure.RECTANGLE_OFFSET, PICTURE_TOP << Short.SIZE | PICTURE_LEFT);
        space.writeDword(dialog + ClassicDialogStructure.PICTURE_SIZE_OFFSET, PICTURE_HEIGHT << Short.SIZE | PICTURE_WIDTH);
        space.writeDword(picture, PICTURE_ROW);
    }


    @Test
    void the_installed_console_stays_until_a_map_writes_it() {
        ClassicConsoleGraphics graphics = observe(createSpace());

        Assertions.assertNull(graphics.findConsolePlacement());
    }

    @Test
    void a_written_rectangle_moves_its_dialog() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);

        space.writeDword(getDialog(MENU) + ClassicDialogStructure.RECTANGLE_OFFSET, MENU_TOP << Short.SIZE | MENU_LEFT);
        space.writeDword(getDialog(TEXT_BOX) + ClassicDialogStructure.RECTANGLE_OFFSET, TEXT_BOX_TOP << Short.SIZE | TEXT_BOX_LEFT);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isDialogMoved(ScrConsolePlacement.Dialog.MENU));
        Assertions.assertEquals(MENU_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.MENU));
        Assertions.assertEquals(MENU_TOP, placement.getDialogTop(ScrConsolePlacement.Dialog.MENU));
        Assertions.assertEquals(TEXT_BOX_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.TEXT_BOX));
        Assertions.assertEquals(TEXT_BOX_TOP, placement.getDialogTop(ScrConsolePlacement.Dialog.TEXT_BOX));
        Assertions.assertFalse(placement.isDialogMoved(ScrConsolePlacement.Dialog.COMMAND_CARD));
        Assertions.assertEquals(0, placement.getPlacedControls(ScrConsolePlacement.Dialog.MENU).length);
        Assertions.assertFalse(placement.isMasked());
    }

    @Test
    void a_written_control_rectangle_moves_the_control_in_its_dialog() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);
        int button = getDialog(COMMAND_CARD) + ClassicDialogStructure.getControlOffset(BUTTON_INDEX);

        writeUnaligned(space, button + ClassicDialogStructure.RECTANGLE_OFFSET, BUTTON_TOP << Short.SIZE | BUTTON_LEFT & WORD_MASK);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertFalse(placement.isDialogMoved(ScrConsolePlacement.Dialog.COMMAND_CARD));
        Assertions.assertTrue(placement.isControlMoved(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON));
        Assertions.assertEquals(COMMAND_CARD_LEFT + BUTTON_LEFT, placement.getControlLeft(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON));
        Assertions.assertEquals(COMMAND_CARD_TOP + BUTTON_TOP, placement.getControlTop(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON));
        Assertions.assertFalse(placement.isControlMoved(ScrConsolePlacement.Dialog.COMMAND_CARD, SECOND_BUTTON));

        space.writeDword(getDialog(COMMAND_CARD) + ClassicDialogStructure.RECTANGLE_OFFSET, MENU_TOP << Short.SIZE | MENU_LEFT);

        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertEquals(MENU_LEFT + BUTTON_LEFT, placement.getControlLeft(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON),
                                "a moved control keeps its place in its moved dialog");
    }

    @Test
    void a_cleared_visible_flag_hides_the_control() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);
        int button = getDialog(COMMAND_CARD) + ClassicDialogStructure.getControlOffset(SECOND_BUTTON_INDEX);

        writeUnaligned(space, button + ClassicDialogStructure.FLAGS_OFFSET, 0);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isControlHidden(ScrConsolePlacement.Dialog.COMMAND_CARD, SECOND_BUTTON));
        Assertions.assertFalse(placement.isControlHidden(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON));

        writeUnaligned(space, button + ClassicDialogStructure.FLAGS_OFFSET, ClassicDialogStructure.VISIBLE_FLAG);

        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertFalse(placement.isControlHidden(ScrConsolePlacement.Dialog.COMMAND_CARD, SECOND_BUTTON));
    }

    @Test
    void a_written_picture_covers_its_dialog_and_shows_at_its_rectangle() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);

        writePicture(space);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isDialogCovered(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertFalse(placement.isDialogHidden(ScrConsolePlacement.Dialog.SELECTION), "a covered dialog keeps its input");
        Assertions.assertEquals(PICTURE_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertEquals(PICTURE_TOP, placement.getDialogTop(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertFalse(placement.isDialogCovered(ScrConsolePlacement.Dialog.COMMAND_CARD));

        ScrScreenOverlay surfaces = placement.getSurfaces();
        int first = PICTURE_TOP * WIDTH + PICTURE_LEFT;

        Assertions.assertEquals(3, surfaces.getShownCount());
        Assertions.assertEquals(1, surfaces.getPixel(first));
        Assertions.assertEquals(3, surfaces.getPixel(first + 2));
        Assertions.assertFalse(surfaces.isShown(first + 3), "a 0 pixel is transparent");
    }

    @Test
    void a_covered_dialog_stays_at_its_picture_until_the_script_sets_its_visibility() {
        ClassicAddressSpace space = createSpace();
        ConsoleSettings settings = new ConsoleSettings();
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));
        writePicture(space);
        settings.setDialogPosition(ScrConsolePlacement.Dialog.SELECTION, SCRIPT_LEFT, SCRIPT_TOP);
        settings.setDialogAnchor(ScrConsolePlacement.Dialog.SELECTION, ScrConsolePlacement.Anchor.RIGHT);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isDialogCovered(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertEquals(PICTURE_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.SELECTION), "the dialog is hit at its picture");
        Assertions.assertEquals(PICTURE_TOP, placement.getDialogTop(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertEquals(ScrConsolePlacement.Anchor.CENTER, placement.getDialogAnchor(ScrConsolePlacement.Dialog.SELECTION),
                                "the dialog stays with the centered surfaces");

        settings.setDialogVisible(ScrConsolePlacement.Dialog.SELECTION, true);

        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertFalse(placement.isDialogCovered(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertEquals(SCRIPT_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertEquals(SCRIPT_TOP, placement.getDialogTop(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertEquals(ScrConsolePlacement.Anchor.RIGHT, placement.getDialogAnchor(ScrConsolePlacement.Dialog.SELECTION));
    }

    @Test
    void a_written_picture_moves_its_dialog_to_its_loaded_rectangle() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);
        int dialog = getDialog(TEXT_BOX);
        int rectangle = space.readDword(dialog + ClassicDialogStructure.RECTANGLE_OFFSET);

        space.writeDword(dialog + ClassicDialogStructure.PICTURE_SIZE_OFFSET, PICTURE_HEIGHT << Short.SIZE | PICTURE_WIDTH);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isDialogCovered(ScrConsolePlacement.Dialog.TEXT_BOX));
        Assertions.assertFalse(placement.isDialogHidden(ScrConsolePlacement.Dialog.TEXT_BOX), "a covered text box keeps its input");
        Assertions.assertTrue(placement.isDialogMoved(ScrConsolePlacement.Dialog.TEXT_BOX), "the text box is hit at its picture");
        Assertions.assertEquals((short) rectangle, placement.getDialogLeft(ScrConsolePlacement.Dialog.TEXT_BOX));
        Assertions.assertEquals((short) (rectangle >> Short.SIZE), placement.getDialogTop(ScrConsolePlacement.Dialog.TEXT_BOX));
        Assertions.assertEquals(ScrConsolePlacement.Anchor.CENTER, placement.getDialogAnchor(ScrConsolePlacement.Dialog.TEXT_BOX));
    }

    @Test
    void a_written_transparency_masks_the_console_and_the_pictures() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);

        writePicture(space);

        // Rows above the picture skip 255, 255 and 130 pixels and end; the picture's first row skips 12 pixels, shows 2 and ends.
        for (int row = 0; row < PICTURE_TOP; row++) {
            space.writeDword(ClassicMemory.CONSOLE_TRANSPARENCY_DATA + row * SKIPPED_ROW_SIZE, SKIPPED_ROW_START);
            space.writeDword(ClassicMemory.CONSOLE_TRANSPARENCY_DATA + row * SKIPPED_ROW_SIZE + Integer.BYTES, SKIPPED_ROW_END);
        }

        space.writeDword(ClassicMemory.CONSOLE_TRANSPARENCY_DATA + PICTURE_TOP * SKIPPED_ROW_SIZE, 2 << Byte.SIZE | PICTURE_LEFT + 1);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isMasked());
        Assertions.assertFalse(placement.isShown(0, 0));
        Assertions.assertFalse(placement.isShown(PICTURE_LEFT, PICTURE_TOP));
        Assertions.assertTrue(placement.isShown(PICTURE_LEFT + 1, PICTURE_TOP));
        Assertions.assertTrue(placement.isShown(PICTURE_LEFT + 2, PICTURE_TOP));
        Assertions.assertFalse(placement.isShown(PICTURE_LEFT + 3, PICTURE_TOP));
        Assertions.assertFalse(placement.isShown(PICTURE_LEFT + 1, PICTURE_TOP + 1));

        ScrScreenOverlay surfaces = placement.getSurfaces();
        int first = PICTURE_TOP * WIDTH + PICTURE_LEFT;

        Assertions.assertEquals(2, surfaces.getShownCount());
        Assertions.assertFalse(surfaces.isShown(first));
        Assertions.assertEquals(2, surfaces.getPixel(first + 1));
    }

    @Test
    void written_resource_icons_replace_the_installed_ones() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);

        Assertions.assertNull(graphics.findResourceIcons());

        for (int index = 0; index < ICON_GRP.length; index++) {
            space.writeDword(ICONS + index * Integer.BYTES, ICON_GRP[index]);
        }

        SpriteSheet icons = graphics.findResourceIcons();

        Assertions.assertNotNull(icons);
        Assertions.assertSame(icons, graphics.findResourceIcons(), "the same sheet while the icons are unchanged");
        Assertions.assertEquals(1, icons.getLayout().getFrameCount());

        SpriteFrame frame = icons.getLayout().getFrame(0);

        Assertions.assertEquals(ICON_LEFT, frame.getX());
        Assertions.assertEquals(ICON_TOP, frame.getY());
        Assertions.assertEquals(ICON_WIDTH, frame.getWidth());
        Assertions.assertEquals(ICON_HEIGHT, frame.getHeight());

        int[] values = new int[ICON_WIDTH * ICON_HEIGHT];

        Assertions.assertInstanceOf(PixelStorage.class, icons.getLayer(LayerRoles.COLOR).getStorage())
                  .copyValues(frame.getAtlasX(), frame.getAtlasY(), ICON_WIDTH, ICON_HEIGHT, values, 0);

        for (int pixel = 0; pixel < values.length; pixel++) {
            Assertions.assertEquals(pixel + 1, values[pixel]);
        }

        space.writeDword(ICONS, 0);

        Assertions.assertNull(graphics.findResourceIcons(), "no frame is not a GRP");
    }

    @Test
    void every_frame_of_the_written_resource_icons_keeps_its_place_and_pixels() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);
        ByteBuffer grp = ByteBuffer.allocate(ICONS_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        grp.putShort((short) ICON_FRAMES.length).putShort((short) ICONS_WIDTH).putShort((short) ICONS_HEIGHT);

        for (int[] frame : ICON_FRAMES) {
            grp.put((byte) frame[0]).put((byte) frame[1]).put((byte) frame[2]).put((byte) frame[3]).putInt(frame[4]);
        }

        for (int pixel = 1; grp.hasRemaining(); pixel++) {
            grp.put((byte) pixel);
        }

        for (int offset = 0; offset < ICONS_SIZE; offset += Integer.BYTES) {
            space.writeDword(ICONS + offset, grp.getInt(offset));
        }

        SpriteSheet icons = graphics.findResourceIcons();

        Assertions.assertNotNull(icons);

        SpriteLayout layout = icons.getLayout();
        PixelStorage pixels = Assertions.assertInstanceOf(PixelStorage.class, icons.getLayer(LayerRoles.COLOR).getStorage());

        Assertions.assertEquals(ICONS_WIDTH, layout.getBoxWidth());
        Assertions.assertEquals(ICONS_HEIGHT, layout.getBoxHeight());
        Assertions.assertEquals(ICON_FRAMES.length, layout.getFrameCount());
        Assertions.assertTrue(layout.getFrame(0).hasSamePixels(layout.getFrame(2)), "frames of the same pixels share their atlas place");

        for (int index = 0; index < ICON_FRAMES.length; index++) {
            int[] values = ICON_FRAMES[index];
            SpriteFrame frame = layout.getFrame(index);
            int[] shown = new int[values[2] * values[3]];

            Assertions.assertEquals(values[0], frame.getX());
            Assertions.assertEquals(values[1], frame.getY());
            Assertions.assertEquals(values[2], frame.getWidth());
            Assertions.assertEquals(values[3], frame.getHeight());

            pixels.copyValues(frame.getAtlasX(), frame.getAtlasY(), frame.getWidth(), frame.getHeight(), shown, 0);

            for (int pixel = 0; pixel < shown.length; pixel++) {
                Assertions.assertEquals(values[4] - ICONS_PIXELS + pixel + 1, shown[pixel], "pixel " + pixel + " of frame " + index);
            }
        }
    }

    @Test
    void a_console_area_owner_shows_its_written_picture_and_leaves_the_dialogs() {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);

        space.writeDword(AREA_OWNER + ClassicDialogStructure.RECTANGLE_OFFSET, PICTURE_TOP << Short.SIZE | PICTURE_LEFT);
        space.writeDword(AREA_OWNER + ClassicDialogStructure.PICTURE_SIZE_OFFSET, PICTURE_HEIGHT << Short.SIZE | PICTURE_WIDTH);
        space.writeDword(AREA_PICTURE, PICTURE_ROW);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);

        for (ScrConsolePlacement.Dialog dialog : ScrConsolePlacement.Dialog.values()) {
            Assertions.assertFalse(placement.isDialogHidden(dialog) || placement.isDialogCovered(dialog) || placement.isDialogMoved(dialog),
                                   dialog.name());
        }

        ScrScreenOverlay surfaces = placement.getSurfaces();
        int first = PICTURE_TOP * WIDTH + PICTURE_LEFT;

        Assertions.assertEquals(3, surfaces.getShownCount());
        Assertions.assertEquals(1, surfaces.getPixel(first));
    }

    @Test
    void script_settings_win_over_eud_memory_item_by_item() {
        ClassicAddressSpace space = createSpace();
        ConsoleSettings settings = new ConsoleSettings();
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);
        Picture art = new Picture(PixelStorage.ofRgba(2, 1, new int[]{SCRIPT_COLOR, 0}));
        Picture icon = new Picture(PixelStorage.ofRgba(1, 1, new int[]{SCRIPT_COLOR}));

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));

        Assertions.assertNull(graphics.findConsolePlacement(), "nothing set yet");

        settings.setDialogPosition(ScrConsolePlacement.Dialog.PORTRAIT, SCRIPT_LEFT, SCRIPT_TOP);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement, "a script setting places the console without EUD writes");
        Assertions.assertEquals(SCRIPT_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.PORTRAIT));

        space.writeDword(getDialog(MENU) + ClassicDialogStructure.RECTANGLE_OFFSET, MENU_TOP << Short.SIZE | MENU_LEFT);
        space.writeDword(getDialog(TEXT_BOX) + ClassicDialogStructure.RECTANGLE_OFFSET, TEXT_BOX_TOP << Short.SIZE | TEXT_BOX_LEFT);
        writePicture(space);
        settings.setDialogPosition(ScrConsolePlacement.Dialog.MENU, SCRIPT_LEFT, SCRIPT_TOP);
        settings.setDialogVisible(ScrConsolePlacement.Dialog.SELECTION, true);
        settings.setDialogVisible(ScrConsolePlacement.Dialog.COMMAND_CARD, false);

        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertEquals(SCRIPT_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.MENU), "the script position wins");
        Assertions.assertEquals(SCRIPT_TOP, placement.getDialogTop(ScrConsolePlacement.Dialog.MENU));
        Assertions.assertEquals(TEXT_BOX_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.TEXT_BOX), "EUD drives the unset items");
        Assertions.assertFalse(placement.isDialogHidden(ScrConsolePlacement.Dialog.SELECTION), "the script visibility wins over the picture");
        Assertions.assertFalse(placement.isDialogCovered(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertEquals(PICTURE_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertTrue(placement.isDialogHidden(ScrConsolePlacement.Dialog.COMMAND_CARD));
        Assertions.assertEquals(3, placement.getSurfaces().getShownCount(), "the EUD picture stays");

        settings.setDialogVisible(ScrConsolePlacement.Dialog.COMMAND_CARD, true);

        Assertions.assertFalse(graphics.findConsolePlacement().isDialogHidden(ScrConsolePlacement.Dialog.COMMAND_CARD));
        Assertions.assertFalse(graphics.findConsolePlacement().isDialogMoved(ScrConsolePlacement.Dialog.COMMAND_CARD));

        for (int index = 0; index < ICON_GRP.length; index++) {
            space.writeDword(ICONS + index * Integer.BYTES, ICON_GRP[index]);
        }

        settings.setResourceIcon(0, icon);
        settings.setArt(ScrConsoleArt.CONSOLE_RIGHT, art);

        Assertions.assertFalse(graphics.isConsoleHidden());
        Assertions.assertSame(icon, graphics.findResourceIconPicture(0));
        Assertions.assertNull(graphics.findResourceIconPicture(1), "EUD memory drives the other icons");
        Assertions.assertNotNull(graphics.findResourceIcons());
        Assertions.assertSame(art, graphics.findConsoleArt(ScrConsoleArt.CONSOLE_RIGHT));
        Assertions.assertNull(graphics.findConsoleArt(ScrConsoleArt.CONSOLE_LEFT), "each art file on its own");

        settings.setConsoleVisible(false);

        Assertions.assertTrue(graphics.isConsoleHidden());
    }

    @Test
    void minimap_only_hides_the_art_and_every_part_but_the_minimap_the_text_box_and_the_messages() {
        ConsoleSettings settings = new ConsoleSettings();
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);
        Picture art = new Picture(PixelStorage.ofRgba(2, 1, new int[]{SCRIPT_COLOR, 0}));

        graphics.onAddressSpaceCreated(new ClassicMemoryView(createSpace()));
        settings.setMinimapOnly(true);
        settings.setArt(ScrConsoleArt.CONSOLE_LEFT, art);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isArtHidden());
        Assertions.assertTrue(settings.isMinimapOnly());
        Assertions.assertFalse(graphics.isConsoleHidden(), "the minimap is still drawn");
        Assertions.assertNull(graphics.findConsoleArt(ScrConsoleArt.CONSOLE), "the client hides the art, the plugin draws no stand-in");
        Assertions.assertSame(art, graphics.findConsoleArt(ScrConsoleArt.CONSOLE_LEFT), "a picture the script set stays");

        for (ScrConsolePlacement.Dialog dialog : ScrConsolePlacement.Dialog.values()) {
            boolean shown = dialog == ScrConsolePlacement.Dialog.MINIMAP || dialog == ScrConsolePlacement.Dialog.TEXT_BOX;

            Assertions.assertEquals(!shown, placement.isDialogHidden(dialog), dialog.name());
        }

        for (ScrConsolePlacement.Readout readout : ScrConsolePlacement.Readout.values()) {
            Assertions.assertEquals(readout != ScrConsolePlacement.Readout.MESSAGES, placement.isReadoutHidden(readout), readout.name());
        }

        settings.setDialogVisible(ScrConsolePlacement.Dialog.MENU, true);

        Assertions.assertFalse(settings.isMinimapOnly(), "a shown menu breaks the pattern");

        settings.setMinimapOnly(false);
        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertFalse(placement.isArtHidden());
        Assertions.assertFalse(placement.isDialogHidden(ScrConsolePlacement.Dialog.COMMAND_CARD));
        Assertions.assertFalse(placement.isReadoutHidden(ScrConsolePlacement.Readout.GAME_TIMER));
        Assertions.assertFalse(settings.isMinimapOnly());
    }

    @Test
    void readout_and_art_settings_reach_the_placement_on_their_own() {
        ConsoleSettings settings = new ConsoleSettings();
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);

        Assertions.assertNull(graphics.findConsolePlacement(), "nothing set, the installed console");

        settings.setReadoutVisible(ScrConsolePlacement.Readout.APM, false);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement, "a hidden readout alone places the console");
        Assertions.assertTrue(placement.isReadoutHidden(ScrConsolePlacement.Readout.APM));
        Assertions.assertFalse(placement.isReadoutHidden(ScrConsolePlacement.Readout.GAME_TIMER));
        Assertions.assertFalse(placement.isReadoutHidden(ScrConsolePlacement.Readout.MESSAGES));
        Assertions.assertFalse(placement.isDialogHidden(ScrConsolePlacement.Dialog.RESOURCES), "a hidden readout hides no dialog");
        Assertions.assertFalse(placement.isArtHidden());

        settings.setReadoutVisible(ScrConsolePlacement.Readout.APM, true);
        settings.setArtVisible(false);
        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement, "a hidden art alone places the console");
        Assertions.assertTrue(placement.isArtHidden());
        Assertions.assertFalse(placement.isReadoutHidden(ScrConsolePlacement.Readout.APM));
        Assertions.assertFalse(placement.isDialogHidden(ScrConsolePlacement.Dialog.RESOURCES), "a hidden art hides no dialog");
        Assertions.assertFalse(graphics.isConsoleHidden(), "hiding the art keeps the console");

        settings.setArtVisible(true);
        settings.setReadoutVisible(ScrConsolePlacement.Readout.MESSAGES, false);
        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertFalse(placement.isArtHidden());
        Assertions.assertTrue(placement.isReadoutHidden(ScrConsolePlacement.Readout.MESSAGES));
        Assertions.assertFalse(graphics.isConsoleHidden(), "hiding a readout keeps the console");
    }

    @Test
    void console_visibility_writes_every_part_and_follows_any_shown_part() {
        ConsoleSettings settings = new ConsoleSettings();
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);

        settings.setConsoleVisible(false);

        Assertions.assertFalse(settings.isConsoleVisible());
        Assertions.assertTrue(graphics.isConsoleHidden());
        Assertions.assertFalse(settings.isArtVisible());

        for (ScrConsolePlacement.Dialog dialog : ScrConsolePlacement.Dialog.values()) {
            Assertions.assertFalse(settings.isDialogVisible(dialog), dialog.name());
        }

        for (ScrConsolePlacement.Readout readout : ScrConsolePlacement.Readout.values()) {
            Assertions.assertFalse(settings.isReadoutVisible(readout), readout.name());
        }

        settings.setReadoutVisible(ScrConsolePlacement.Readout.MESSAGES, true);

        Assertions.assertTrue(settings.isConsoleVisible(), "one shown part shows the console");
        Assertions.assertFalse(graphics.isConsoleHidden());

        settings.setConsoleVisible(true);

        Assertions.assertTrue(settings.isArtVisible());
        Assertions.assertTrue(settings.isDialogVisible(ScrConsolePlacement.Dialog.TEXT_BOX), "showing again shows every part");
        Assertions.assertTrue(settings.isReadoutVisible(ScrConsolePlacement.Readout.APM));
    }

    @Test
    void is_play_view_full_height_should_follow_the_hidden_art() {
        ConsoleSettings settings = new ConsoleSettings();
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);

        Assertions.assertFalse(new ClassicConsoleGraphics(() -> null).isPlayViewFullHeight(), "a game without a map script keeps the play view");
        Assertions.assertFalse(graphics.isPlayViewFullHeight(), "the installed console covers the rows below the play view");

        settings.setDialogVisible(ScrConsolePlacement.Dialog.COMMAND_CARD, false);

        Assertions.assertFalse(graphics.isPlayViewFullHeight(), "hidden parts under the shown art keep the console line");

        settings.setArtVisible(false);

        Assertions.assertTrue(graphics.isPlayViewFullHeight(), "a hidden art covers no rows");
        Assertions.assertFalse(graphics.isConsoleHidden(), "the other parts are still drawn");

        settings.setArtVisible(true);
        settings.setConsoleVisible(false);

        Assertions.assertTrue(graphics.isPlayViewFullHeight());

        settings.setConsoleVisible(true);

        Assertions.assertFalse(graphics.isPlayViewFullHeight());
    }

    @Test
    void script_control_settings_win_over_eud_memory_until_restored() {
        ClassicAddressSpace space = createSpace();
        ConsoleSettings settings = new ConsoleSettings();
        ClassicConsoleGraphics graphics = new ClassicConsoleGraphics(() -> settings);
        int secondButton = getDialog(COMMAND_CARD) + ClassicDialogStructure.getControlOffset(SECOND_BUTTON_INDEX);

        graphics.onAddressSpaceCreated(new ClassicMemoryView(space));
        settings.setControlPosition(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON, SCRIPT_LEFT, SCRIPT_TOP);
        settings.setControlVisible(ScrConsolePlacement.Dialog.MENU, BUTTON, false);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement, "a script control setting places the console without EUD writes");
        Assertions.assertEquals(SCRIPT_LEFT, placement.getControlLeft(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON));
        Assertions.assertEquals(SCRIPT_TOP, placement.getControlTop(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON));
        Assertions.assertTrue(placement.isControlHidden(ScrConsolePlacement.Dialog.MENU, BUTTON));
        Assertions.assertFalse(placement.isDialogMoved(ScrConsolePlacement.Dialog.COMMAND_CARD));

        writeUnaligned(space, secondButton + ClassicDialogStructure.FLAGS_OFFSET, 0);
        settings.setControlVisible(ScrConsolePlacement.Dialog.COMMAND_CARD, SECOND_BUTTON, true);

        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertFalse(placement.isControlHidden(ScrConsolePlacement.Dialog.COMMAND_CARD, SECOND_BUTTON), "the script visibility wins");
        Assertions.assertEquals(SCRIPT_LEFT, placement.getControlLeft(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON));

        settings.restoreControl(ScrConsolePlacement.Dialog.COMMAND_CARD, SECOND_BUTTON);
        settings.restoreControl(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON);
        settings.restoreControl(ScrConsolePlacement.Dialog.MENU, BUTTON);

        placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isControlHidden(ScrConsolePlacement.Dialog.COMMAND_CARD, SECOND_BUTTON), "EUD memory drives it again");
        Assertions.assertFalse(placement.isControlMoved(ScrConsolePlacement.Dialog.COMMAND_CARD, BUTTON), "a restored control keeps its place");
        Assertions.assertEquals(0, placement.getPlacedControls(ScrConsolePlacement.Dialog.MENU).length);
    }

    @Test
    void a_restore_places_the_console_as_at_the_capture() throws IOException {
        ClassicAddressSpace space = createSpace();
        ClassicConsoleGraphics graphics = observe(space);

        space.writeDword(getDialog(MENU) + ClassicDialogStructure.RECTANGLE_OFFSET, MENU_TOP << Short.SIZE | MENU_LEFT);

        byte[] captured = SystemSnapshotScenario.captureSnapshot(graphics);

        space.writeDword(getDialog(MENU) + ClassicDialogStructure.RECTANGLE_OFFSET, TEXT_BOX_TOP << Short.SIZE | TEXT_BOX_LEFT);
        space.writeDword(ClassicMemory.CONSOLE_TRANSPARENCY_DATA, SKIPPED_ROW_START);
        writePicture(space);

        ScrConsolePlacement placement = graphics.findConsolePlacement();

        Assertions.assertNotNull(placement);
        Assertions.assertTrue(placement.isMasked());
        Assertions.assertTrue(placement.isDialogCovered(ScrConsolePlacement.Dialog.SELECTION));

        SystemSnapshotScenario.restoreSnapshot(captured, graphics);

        Assertions.assertSame(placement, graphics.findConsolePlacement(), "the client keeps the placement it holds");
        Assertions.assertEquals(MENU_LEFT, placement.getDialogLeft(ScrConsolePlacement.Dialog.MENU));
        Assertions.assertEquals(MENU_TOP, placement.getDialogTop(ScrConsolePlacement.Dialog.MENU));
        Assertions.assertFalse(placement.isDialogCovered(ScrConsolePlacement.Dialog.SELECTION));
        Assertions.assertFalse(placement.isMasked());
        Assertions.assertEquals(0, placement.getSurfaces().getShownCount());
        Assertions.assertArrayEquals(captured, SystemSnapshotScenario.captureSnapshot(graphics));

        SystemSnapshotScenario.restoreSnapshot(SystemSnapshotScenario.captureSnapshot(new ClassicConsoleGraphics(() -> null)), graphics);

        Assertions.assertNull(graphics.findConsolePlacement(), "a capture without an address space places no console");
    }
}
