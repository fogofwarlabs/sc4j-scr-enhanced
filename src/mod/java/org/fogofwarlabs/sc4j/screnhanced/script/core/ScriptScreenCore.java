package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.TilesetGraphicsUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrDrawList;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.screnhanced.graphics.ScreenPixels;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Defines {@code core.screen}, {@code core.world}, {@code core.ground} and {@code core.minimap}: what a map script draws over the game in the
 * local hook {@code onRender}, and the classic screen pixels.
 * <p>
 * The four namespaces draw into one draw list ({@link ScrDrawList}) in their spaces: {@code core.screen} in interface units over the console,
 * {@code core.world} in map pixels above the units, {@code core.ground} in map pixels above the terrain and below the units,
 * {@code core.minimap} in map pixels on the minimap. Each has {@code fillRectangle(x, y, width, height, argb)},
 * {@code drawRectangle(x, y, width, height, argb, thickness)}, {@code fillCircle(x, y, radius, argb)},
 * {@code drawCircle(x, y, radius, argb, thickness)}, {@code drawLine(x1, y1, x2, y2, argb, thickness)}, {@code drawPoint(x, y, argb)},
 * {@code drawText(x, y, text, fontId, argb, alignId)}, {@code drawImage(imageId, x, y, width, height, opacity)},
 * {@code drawImageRegion(imageId, sourceX, sourceY, sourceWidth, sourceHeight, x, y, width, height, opacity)} (a rectangle of the image in its
 * pixels, inside the image, as a frame of a sprite sheet) and {@code measureText(text, fontId)} (the width of the widest line in interface
 * units in the client's fonts, {@code 0} before the client drew a frame). Coordinates are numbers with fractions; colours are packed
 * {@code 0xAARRGGBB}; the fonts are the four of {@link ScrDrawList.Font} in order, the alignments those of {@link ScrDrawList.Align}. The
 * drawing functions throw a {@code TypeError} outside {@code onRender}.
 * <p>
 * {@code core.screen} also has the local machine's screen, readable only in local code: {@code getWidth()} and {@code getHeight()} (interface
 * units), {@code getScale()} (real pixels per interface unit) and {@code getGraphics()} ({@code 0} SD, {@code 1} HD, {@code 2} HD2). The
 * classic screen pixels ({@link ScreenPixels}), which the classic screen shows over those EUD memory gives, are written from any code:
 * {@code setPixel(x, y, paletteIndex)} and {@code fillPixels(x, y, width, height, paletteIndex)} show palette pixels of the {@code 640} by
 * {@code 480} screen from then on; shared code shows them on every machine, local code only on the local one.
 * {@code getPaletteColor(index)} returns the colour of a palette index of the map's tileset palette.
 * <p>
 * A render call builds a new list; the list of the last completed call is the one drawn ({@link #findDrawList()}), until the next call ends. A
 * call that ends dropped ({@link #endRender(boolean)}) draws nothing.
 */
final class ScriptScreenCore {
    private static final @NotNull ScrDrawList.Font @NotNull [] FONTS = ScrDrawList.Font.values();
    private static final @NotNull ScrDrawList.Align @NotNull [] ALIGNS = ScrDrawList.Align.values();

    /**
     * The values of {@code getGraphics()}: SD, HD and HD2.
     */
    private static final int CLASSIC_GRAPHICS = 0;
    private static final int HD_GRAPHICS = 1;
    private static final int HD2_GRAPHICS = 2;

    /**
     * Reads a packed {@code 0xAARRGGBB} colour argument.
     *
     * @throws ScriptException        if the argument is not a number
     * @throws ScriptRefusalException if the argument is not an integer from {@code 0} to {@code 0xFFFFFFFF}
     */
    private static int readColor(@NotNull ScriptCall call, int index) throws ScriptException {
        long color = ScriptCoreUtils.readLong(call, index);

        if (color < 0) {
            throw ScriptRefusalException.newRangeError("The color {0} is not from 0 to 0xFFFFFFFF.", color);
        }

        return (int) color;
    }

    /**
     * Reads a size or line thickness argument.
     *
     * @throws ScriptException        if the argument is not a number
     * @throws ScriptRefusalException if the argument is not finite or is negative
     */
    private static float readSize(@NotNull ScriptCall call, int index) throws ScriptException {
        float size = ScriptCoreUtils.readNumber(call, index);

        if (size < 0) {
            throw ScriptRefusalException.newRangeError("Argument {0} is negative.", index + 1);
        }

        return size;
    }

    private static ScrDrawList.@NotNull Font readFont(@NotNull ScriptCall call, int index) throws ScriptException {
        return FONTS[ScriptCoreUtils.requireId("font", call.getInt(index), FONTS.length)];
    }


    private final @NotNull ScriptGame scriptGame;
    private final @NotNull ScreenPixels screenPixels;
    private final @NotNull ScriptGraphicsCore graphicsCore;

    private @NotNull ScrDrawList building;
    private @NotNull ScrDrawList shown;
    private boolean rendering;

    private @Nullable Palette palette;

    /**
     * Creates a {@link ScriptScreenCore} instance with empty draw lists, not rendering.
     *
     * @param scriptGame   the game binding
     * @param screenPixels the classic screen pixels the functions change
     * @param graphicsCore the resource functions, which read image handles
     */
    ScriptScreenCore(@NotNull ScriptGame scriptGame, @NotNull ScreenPixels screenPixels, @NotNull ScriptGraphicsCore graphicsCore) {
        this.scriptGame   = scriptGame;
        this.screenPixels = screenPixels;
        this.graphicsCore = graphicsCore;

        this.building  = new ScrDrawList();
        this.shown     = new ScrDrawList();
        this.rendering = false;

        this.palette = null;
    }

    /**
     * @return the list of the last completed render call, or {@code null} if it drew nothing
     */
    @Nullable ScrDrawList findDrawList() {
        return this.shown.isEmpty() ? null : this.shown;
    }

    /**
     * Starts a render call: the drawing functions add to a new list from now on.
     */
    void beginRender() {
        this.building.clear();

        this.rendering = true;
    }

    /**
     * Ends a render call: the drawing functions throw again, and the call's list becomes the drawn one, or is dropped and nothing is drawn.
     *
     * @param completed {@code true} to draw the call's list, {@code false} to drop it
     */
    void endRender(boolean completed) {
        this.rendering = false;

        if (completed) {
            ScrDrawList list = this.shown;

            this.shown    = this.building;
            this.building = list;
        } else {
            this.shown.clear();
        }

        this.building.clear();
    }

    /**
     * Checks that a render call runs.
     *
     * @throws ScriptRefusalException if no render call runs
     */
    private void checkRendering() {
        if (!this.rendering) {
            throw ScriptRefusalException.newTypeError("Drawing works only in onRender.");
        }
    }

    /**
     * Defines the drawing functions of a namespace in a space.
     *
     * @param namespace the namespace
     * @param space     the space of the namespace
     */
    void defineDrawing(@NotNull ScriptNamespace namespace, ScrDrawList.@NotNull Space space) {
        namespace.defineFunction("fillRectangle", 5, call -> {
            this.checkRendering();

            this.building.fillRectangle(space, ScriptCoreUtils.readNumber(call, 0), ScriptCoreUtils.readNumber(call, 1),
                                        readSize(call, 2), readSize(call, 3), readColor(call, 4));

            return null;
        });
        namespace.defineFunction("drawRectangle", 6, call -> {
            this.checkRendering();

            this.building.drawRectangle(space, ScriptCoreUtils.readNumber(call, 0), ScriptCoreUtils.readNumber(call, 1),
                                        readSize(call, 2), readSize(call, 3), readSize(call, 5), readColor(call, 4));

            return null;
        });
        namespace.defineFunction("fillCircle", 4, call -> {
            this.checkRendering();

            this.building.fillCircle(space, ScriptCoreUtils.readNumber(call, 0), ScriptCoreUtils.readNumber(call, 1),
                                     readSize(call, 2), readColor(call, 3));

            return null;
        });
        namespace.defineFunction("drawCircle", 5, call -> {
            this.checkRendering();

            this.building.drawCircle(space, ScriptCoreUtils.readNumber(call, 0), ScriptCoreUtils.readNumber(call, 1),
                                     readSize(call, 2), readSize(call, 4), readColor(call, 3));

            return null;
        });
        namespace.defineFunction("drawLine", 6, call -> {
            this.checkRendering();

            this.building.drawLine(space, ScriptCoreUtils.readNumber(call, 0), ScriptCoreUtils.readNumber(call, 1),
                                   ScriptCoreUtils.readNumber(call, 2), ScriptCoreUtils.readNumber(call, 3),
                                   readSize(call, 5), readColor(call, 4));

            return null;
        });
        namespace.defineFunction("drawPoint", 3, call -> {
            this.checkRendering();

            this.building.drawPoint(space, ScriptCoreUtils.readNumber(call, 0), ScriptCoreUtils.readNumber(call, 1), readColor(call, 2));

            return null;
        });
        namespace.defineFunction("drawText", 6, call -> {
            this.checkRendering();

            int align = ScriptCoreUtils.requireId("alignment", call.getInt(5), ALIGNS.length);

            this.building.drawText(space, call.getString(2), ScriptCoreUtils.readNumber(call, 0), ScriptCoreUtils.readNumber(call, 1),
                                   readFont(call, 3), ALIGNS[align], readColor(call, 4));

            return null;
        });
        namespace.defineFunction("drawImage", 6, call -> {
            this.checkRendering();

            float opacity = Math.clamp(ScriptCoreUtils.readNumber(call, 5), 0, 1);

            this.building.drawPicture(space, this.graphicsCore.readPicture(call, 0),
                                      ScriptCoreUtils.readNumber(call, 1), ScriptCoreUtils.readNumber(call, 2),
                                      readSize(call, 3), readSize(call, 4), opacity);

            return null;
        });
        namespace.defineFunction("drawImageRegion", 10, call -> {
            this.checkRendering();

            Picture picture = this.graphicsCore.readPicture(call, 0);
            float sourceX = ScriptCoreUtils.readNumber(call, 1);
            float sourceY = ScriptCoreUtils.readNumber(call, 2);
            float sourceWidth = readSize(call, 3);
            float sourceHeight = readSize(call, 4);
            float opacity = Math.clamp(ScriptCoreUtils.readNumber(call, 9), 0, 1);

            if (sourceX < 0 || sourceY < 0 || sourceX + sourceWidth > picture.getWidth() || sourceY + sourceHeight > picture.getHeight()) {
                throw ScriptRefusalException.newRangeError("The source rectangle {0}, {1}, {2} by {3} is not inside the {4} by {5} image.",
                                                           sourceX, sourceY, sourceWidth, sourceHeight, picture.getWidth(), picture.getHeight());
            }

            this.building.drawPicture(space, picture, sourceX, sourceY, sourceWidth, sourceHeight,
                                      ScriptCoreUtils.readNumber(call, 5), ScriptCoreUtils.readNumber(call, 6),
                                      readSize(call, 7), readSize(call, 8), opacity);

            return null;
        });
        namespace.defineFunction("measureText", 2, call -> {
            this.scriptGame.checkLocal();

            String text = call.getString(0);

            return (double) this.getLocalDisplay().measureText(text, readFont(call, 1));
        });
    }

    /**
     * Defines the functions of {@code core.screen} beyond the drawing functions: the local screen, the classic screen pixels and the palette.
     *
     * @param namespace the namespace
     */
    void defineScreen(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getWidth", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.getLocalDisplay().getInterfaceWidth();
        });
        namespace.defineFunction("getHeight", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.getLocalDisplay().getInterfaceHeight();
        });
        namespace.defineFunction("getScale", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) this.getLocalDisplay().getScale();
        });
        namespace.defineFunction("getGraphics", 0, call -> {
            this.scriptGame.checkLocal();

            return (double) switch (this.getLocalDisplay().getGraphics()) {
                case SD -> CLASSIC_GRAPHICS;
                case HD -> HD_GRAPHICS;
                case HD2 -> HD2_GRAPHICS;
            };
        });
        namespace.defineFunction("setPixel", 3, call -> {
            this.screenPixels.fill(call.getInt(0), call.getInt(1), 1, 1, ScriptCoreUtils.readPaletteIndex(call, 2));

            return null;
        });
        namespace.defineFunction("fillPixels", 5, call -> {
            this.screenPixels.fill(call.getInt(0), call.getInt(1), call.getInt(2), call.getInt(3), ScriptCoreUtils.readPaletteIndex(call, 4));

            return null;
        });
        namespace.defineFunction("getPaletteColor", 1, call -> {
            int index = ScriptCoreUtils.readPaletteIndex(call, 0);

            return (double) Integer.toUnsignedLong(this.getPalette().getColor(index));
        });
    }

    private @NotNull LocalDisplay getLocalDisplay() {
        return this.scriptGame.getGame().getLocalClient().getLocalDisplay();
    }

    /**
     * Reads the map's tileset palette once.
     *
     * @return the palette, its colours opaque
     * @throws ScriptRefusalException if the game has no game data or the palette cannot be read
     */
    private @NotNull Palette getPalette() {
        Palette current = this.palette;

        if (current != null) {
            return current;
        }

        GameData gameData = this.scriptGame.getGame().getGameData();

        if (gameData == null) {
            throw ScriptRefusalException.newTypeError("The game has no palette.");
        }

        String palettePath = ScrResourceKeys.getTilesetPalettePath(this.scriptGame.getGame().getMap().getTileset());

        try {
            current = TilesetGraphicsUtils.createPalette(gameData.readInstalledFile(palettePath));
        } catch (IOException exception) {
            throw ScriptRefusalException.newTypeError("The palette cannot be read: {0}", exception.getMessage());
        }

        this.palette = current;

        return current;
    }
}
