package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.TilesetGraphicsUtils;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicDatRegion;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.screnhanced.graphics.*;
import org.fogofwarlabs.sc4j.screnhanced.script.ScriptResources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;

/**
 * Defines {@code core.resources} and {@code core.graphics}: the GRPs, anims, images and sounds of the map's resources, and the graphics they
 * replace.
 * <p>
 * {@code core.resources}: {@code has(name)}, {@code getGrp(name)}, {@code getAnim(name)}, {@code getImage(name)} and {@code getSound(name)},
 * and {@code getImageWidth(id)} and {@code getImageHeight(id)} (the pixel size of an image handle). A resource name is relative to the resource
 * folder with {@code /} separators. {@code getGrp}, {@code getAnim}, {@code getImage} and {@code getSound} return the id of a resource handle,
 * the same id for the same name, after checking the resource once: a GRP header with a readable frame table whose frames decode, a
 * single-entry anim of asset scale {@code 4} (HD) or {@code 2} (HD2) with a canvas and a {@code diffuse} layer, a PNG or DDS picture that
 * decodes ({@link PictureFileUtils}), or a sound file ({@link EncodedSound#of}: a RIFF WAVE of 8-bit, 16-bit or 24-bit PCM, mono or stereo, or
 * an Ogg Vorbis file, whose header alone is checked), which {@code core.sound.playResourceAt} plays ({@link ScriptSoundCore}). A missing or
 * invalid resource throws an {@code Error}.
 * <p>
 * {@code getSheet(name, frameWidth, frameHeight, frameCount, directions, scale, anchorX, anchorY, teamColor, shadow, sd)} reads a PNG or DDS
 * picture as a sheet of frames ({@link PictureSheet}, {@link SheetLayout}): {@code frameCount}, {@code anchorX} and {@code anchorY} are
 * {@code -1} for every whole frame and the frame center, {@code teamColor} and {@code shadow} the names of pictures of the same size or
 * {@code null}, {@code sd} a GRP handle of SD frames of the sheet's frame count and canvas or {@code -1}. It returns a sheet handle, the same for
 * the same name and arguments; a layout that does not fit throws a {@code RangeError}. Graphics made of a sheet take one byte per texel and
 * layer of each distinct sheet frame they show, frames no graphics shows nothing; a call whose graphics would take the sheets of a game past
 * {@value #SHEET_BUDGET_MEBIBYTES} MiB throws a {@code RangeError}. {@code getSheetFrameCount(id)}, {@code getSheetDirections(id)},
 * {@code getSheetWidth(id)} and {@code getSheetHeight(id)} read a sheet handle: its frames, the frames of its frame sets and its canvas in map
 * pixels. {@code getSheetFrames(sheet, frameSets)} returns the handle of a sheet's graphics in the order of frame sets, the sheet's frame set for
 * each frame set an iscript plays (the same handle for the same sheet and frame sets), which every graphics argument takes in place of a sheet
 * handle. {@code readText(name)} returns any resource as text: its bytes decoded as UTF-8, a leading byte order mark left out; bytes that are no
 * UTF-8 throw an {@code Error}. The resources are read from the map's script trailer, inflated and checked, when they are first asked for; an
 * image is decoded once and drawn from the same picture afterwards, a text decoded once.
 * <p>
 * {@code core.graphics}: {@code replaceImage(imageType, grp, hdAnim, hd2Anim)} replaces the graphics of every image of an image type,
 * {@code replaceUnitImage(unit, imageType, grp, hdAnim, hd2Anim)} those of one live unit's images of the type, while the unit lives;
 * {@code restoreImage(imageType)} and {@code restoreUnitImage(unit, imageType)} take a replacement back. A handle argument is {@code -1} for
 * none; at least one is given, the HD anim has asset scale {@code 4} and the HD2 anim {@code 2}. The replacements change only what is drawn
 * ({@link ImageReplacements}): SD draws the GRP, else the installed GRP; HD draws the HD anim, else the HD2 anim; HD2 draws the
 * HD2 anim, else the HD anim at half size; graphics without an anim draw the GRP in HD too. A unit's replacement wins over that of the image
 * type, and a replacement wins over the GRP and anim pointers that EUD writes give the image. A sheet handle in place of the GRP, with both
 * anims {@code -1}, replaces with the sheet's frames: its GRP quantized to the map's tileset palette and an HD or HD2 sprite
 * sheet created when first drawn.
 * <p>
 * {@code replaceImageShadow(imageType, grp, hdAnim, hd2Anim)} and {@code replaceImageRemains(imageType, grp, hdAnim, hd2Anim)} give graphics to
 * the shadow and the remains of the sprites whose main image is of the type, {@code replaceUnitShadow(unit, grp, hdAnim, hd2Anim)} and
 * {@code replaceUnitRemains(unit, grp, hdAnim, hd2Anim)} to those of one live unit, winning over those of the image type; all three handles
 * {@code -1} draw nothing. {@code restoreImageShadow(imageType)}, {@code restoreImageRemains(imageType)}, {@code restoreUnitShadow(unit)} and
 * {@code restoreUnitRemains(unit)} take them back ({@link ImageReplacements}).
 * <p>
 * One image of {@code core.image}, while its slot holds it: {@code replaceImageGraphics(image, grp, hdAnim, hd2Anim)} and
 * {@code restoreImageGraphics(image)} (its graphics win over those of its unit and image type); {@code setImageFrame(image, frame)} (an image
 * frame from {@code 0} to {@value #MAXIMUM_FRAME}) and {@code setImageDrawFunction(image, drawFunction)} (from {@code 0} to {@code 17}) draw
 * that frame or draw function until the image's own frame or draw function changes, as an EUD write of the image's entry does;
 * {@code -1} gives back the image's own. {@code holdImageFrame(image, frame)} draws the frame while the image's iscript steps its own frame,
 * until {@code -1} releases it, another frame is set or the image is gone. A frame or draw function a script set wins over an EUD write.
 * {@code playImage(image, frameSets, frameTime, loop, grp, hdAnim, hd2Anim)} shows frame sets one after another, each for {@code frameTime}
 * game frames from the call, of the given graphics or of the image's own when all three are {@code -1}; the image's direction is added to the
 * frame sets of turning graphics. {@code stopPlayingImage(image)} ends a play; a frame set or held frame ends it as well. The
 * {@code core.graphics} functions change no game state and work anywhere: shared code replaces on every machine, local code on the local machine
 * only.
 * <p>
 * The core logs every object it creates for a game in creation order: each resource handle, the graphics of a sheet in its own frame order and
 * the graphics of a registered image type ({@link #registerImageGraphics}). A saved game holds the log ({@link #writeLog}), and the core of the
 * loaded game replays it ({@link #replayLog}), which creates equal objects under the same handle ids; the references of a saved game name the
 * logged objects by their log index ({@link SavedReferences.Log}).
 */
final class ScriptGraphicsCore implements SavedReferences.Log {
    /**
     * The integer layout arguments of {@code getSheet} after the name: frame width, frame height, frame count, directions, scale, anchor x and
     * anchor y.
     */
    private static final int SHEET_LAYOUT_ARGUMENTS = 7;
    private static final int SHEET_SCALE = 4;
    private static final int SHEET_ANCHOR_X = 5;
    private static final int SHEET_ANCHOR_Y = 6;
    private static final int SHEET_TEAM_COLOR_ARGUMENT = 8;
    private static final int SHEET_SHADOW_ARGUMENT = 9;
    private static final int SHEET_SD_ARGUMENT = 10;

    /**
     * The largest image frame, a WORD.
     */
    private static final int MAXIMUM_FRAME = 0xFFFF;
    /**
     * The byte order mark a text resource may start with, which {@code readText} leaves out.
     */
    private static final char BYTE_ORDER_MARK = '\uFEFF';

    /**
     * The most block-compressed bytes the sheet graphics of a game take, in mebibytes.
     */
    private static final int SHEET_BUDGET_MEBIBYTES = 256;
    private static final int MEBIBYTE_SHIFT = 20;
    private static final long SHEET_BUDGET = (long) SHEET_BUDGET_MEBIBYTES << MEBIBYTE_SHIFT;

    /**
     * The tags of the entries of a saved graphics log: the resource handles of each kind, sheets, the graphics of sheets in the order of frame
     * sets and in their own order, and the graphics of registered image types.
     */
    private static final int GRP_TAG = 0;
    private static final int ANIM_TAG = 1;
    private static final int IMAGE_TAG = 2;
    private static final int SOUND_TAG = 3;
    private static final int SHEET_TAG = 4;
    private static final int SHEET_FRAMES_TAG = 5;
    private static final int SHEET_GRAPHICS_TAG = 6;
    private static final int REGISTERED_IMAGE_TAG = 7;

    /**
     * Reads one resource.
     */
    @FunctionalInterface
    private interface ResourceReader {
        @NotNull Object read() throws IOException;
    }

    /**
     * Reads one resource by its name.
     */
    @FunctionalInterface
    private interface NamedResourceReader {
        @NotNull Object read(@NotNull String name) throws IOException;
    }

    /**
     * An entry of the graphics log: an object the core created and the recipe that a replay of a saved log follows to create it again.
     */
    private abstract static class LogEntry {
        private final @NotNull Object object;

        private LogEntry(@NotNull Object object) {
            this.object = object;
        }

        /**
         * @return the object the entry created
         */
        final @NotNull Object getObject() {
            return this.object;
        }


        /**
         * Writes the tag and the recipe of the entry; the logged objects the recipe uses are written as their log indices.
         *
         * @param output the output
         * @param core   the core whose log holds the entry
         * @throws IOException if the output fails
         */
        abstract void write(@NotNull DataOutputStream output, @NotNull ScriptGraphicsCore core) throws IOException;
    }

    /**
     * A resource handle: the resource name, read again through the handles of its kind.
     */
    private static final class ResourceEntry extends LogEntry {
        private final @NotNull ResourceHandles handles;
        private final @NotNull String name;

        private ResourceEntry(@NotNull Object handle, @NotNull ResourceHandles handles, @NotNull String name) {
            super(handle);

            this.handles = handles;
            this.name    = name;
        }

        /**
         * Writes the tag and the recipe of the entry; the logged objects the recipe uses are written as their log indices.
         *
         * @param output the output
         * @param core   the core whose log holds the entry
         * @throws IOException if the output fails
         */
        @Override
        void write(@NotNull DataOutputStream output, @NotNull ScriptGraphicsCore core) throws IOException {
            output.writeByte(this.handles.tag);
            output.writeUTF(this.name);
        }
    }

    /**
     * A sheet handle: the resource name, the layout arguments, the team colour and shadow pictures and the GRP handle of the SD frames.
     */
    private static final class SheetEntry extends LogEntry {
        /**
         * Reads the recipe of a sheet handle ({@link #write}) and finds the handle again.
         *
         * @throws IOException if the recipe ends early or does not fit the log
         */
        private static void replay(@NotNull DataInputStream input, @NotNull ScriptGraphicsCore core) throws IOException {
            String name = input.readUTF();
            int[] layout = readValues(input);

            if (layout.length != SHEET_LAYOUT_ARGUMENTS) {
                throw Exceptions.newIOException("The saved sheet {0} has {1} layout arguments.", name, layout.length);
            }

            String teamColor = readOptionalText(input);
            String shadow = readOptionalText(input);
            int sdLogIndex = input.readInt();
            ImageGrp sd = sdLogIndex == ScriptCoreUtils.NO_ID ? null : core.requireLogged(sdLogIndex, ImageGrp.class);

            core.findSheet(name, layout, teamColor, shadow, sd);
        }


        private final @NotNull String name;
        private final int @NotNull [] layout;
        private final @Nullable String teamColor;
        private final @Nullable String shadow;
        private final @Nullable ImageGrp sd;

        private SheetEntry(@NotNull Object sheet, @NotNull String name, int @NotNull [] layout,
                           @Nullable String teamColor, @Nullable String shadow, @Nullable ImageGrp sd) {
            super(sheet);

            this.name      = name;
            this.layout    = layout.clone();
            this.teamColor = teamColor;
            this.shadow    = shadow;
            this.sd        = sd;
        }

        /**
         * Writes the tag and the recipe of the entry; the logged objects the recipe uses are written as their log indices.
         *
         * @param output the output
         * @param core   the core whose log holds the entry
         * @throws IOException if the output fails
         */
        @Override
        void write(@NotNull DataOutputStream output, @NotNull ScriptGraphicsCore core) throws IOException {
            output.writeByte(SHEET_TAG);
            output.writeUTF(this.name);
            writeValues(output, this.layout);
            writeOptionalText(output, this.teamColor);
            writeOptionalText(output, this.shadow);
            output.writeInt(this.sd == null ? ScriptCoreUtils.NO_ID : core.requireLogIndex(this.sd));
        }
    }

    /**
     * The graphics of a sheet in the order of frame sets: the sheet and the sheet frame of each frame.
     */
    private static final class SheetFramesEntry extends LogEntry {
        /**
         * Reads the recipe of graphics of a sheet in the order of frame sets ({@link #write}) and finds the graphics again.
         *
         * @throws IOException if the recipe ends early or does not fit the log
         */
        private static void replay(@NotNull DataInputStream input, @NotNull ScriptGraphicsCore core) throws IOException {
            PictureSheet sheet = core.requireLogged(input.readInt(), PictureSheet.class);

            core.findSheetFrames(sheet, readValues(input));
        }


        private final @NotNull PictureSheet sheet;
        private final int @NotNull [] frames;

        private SheetFramesEntry(@NotNull ImageGraphics graphics, @NotNull PictureSheet sheet, int @NotNull [] frames) {
            super(graphics);

            this.sheet  = sheet;
            this.frames = frames.clone();
        }

        /**
         * Writes the tag and the recipe of the entry; the logged objects the recipe uses are written as their log indices.
         *
         * @param output the output
         * @param core   the core whose log holds the entry
         * @throws IOException if the output fails
         */
        @Override
        void write(@NotNull DataOutputStream output, @NotNull ScriptGraphicsCore core) throws IOException {
            output.writeByte(SHEET_FRAMES_TAG);
            output.writeInt(core.requireLogIndex(this.sheet));
            writeValues(output, this.frames);
        }
    }

    /**
     * The graphics of a sheet in its own frame order.
     */
    private static final class SheetGraphicsEntry extends LogEntry {
        /**
         * Reads the recipe of the graphics of a sheet in its own frame order ({@link #write}) and finds the graphics again.
         *
         * @throws IOException if the recipe ends early or does not fit the log
         */
        private static void replay(@NotNull DataInputStream input, @NotNull ScriptGraphicsCore core) throws IOException {
            core.findSheetGraphics(core.requireLogged(input.readInt(), PictureSheet.class));
        }


        private final @NotNull PictureSheet sheet;

        private SheetGraphicsEntry(@NotNull ImageGraphics graphics, @NotNull PictureSheet sheet) {
            super(graphics);

            this.sheet = sheet;
        }

        /**
         * Writes the tag and the recipe of the entry; the logged objects the recipe uses are written as their log indices.
         *
         * @param output the output
         * @param core   the core whose log holds the entry
         * @throws IOException if the output fails
         */
        @Override
        void write(@NotNull DataOutputStream output, @NotNull ScriptGraphicsCore core) throws IOException {
            output.writeByte(SHEET_GRAPHICS_TAG);
            output.writeInt(core.requireLogIndex(this.sheet));
        }
    }

    /**
     * The graphics of a registered image type: the frames path of the type, the sheet, the sheet frame of each frame and the SHA-256 digest of
     * the GRP of the frames.
     */
    private static final class RegisteredImageEntry extends LogEntry {
        /**
         * Reads the recipe of the graphics of a registered image type ({@link #write}), checks the digest of the GRP the sheet gives now and
         * registers the graphics again.
         *
         * @throws IOException if the recipe ends early, does not fit the log or the sheet gives other frames
         */
        private static void replay(@NotNull DataInputStream input, @NotNull ScriptGraphicsCore core) throws IOException {
            String framesPath = input.readUTF();
            PictureSheet sheet = core.requireLogged(input.readInt(), PictureSheet.class);
            int[] frames = readValues(input);
            byte[] digest = new byte[readCount(input, Byte.BYTES)];

            input.readFully(digest);

            byte[] grp = core.createGrp(sheet, frames);

            if (!Arrays.equals(digest, ScriptResources.digest(grp))) {
                throw Exceptions.newIOException("The saved image type of the frames {0} has other frames than its sheet gives now.", framesPath);
            }

            core.registerImageGraphics(framesPath, sheet, frames, grp);
        }


        private final @NotNull String framesPath;
        private final @NotNull PictureSheet sheet;
        private final int @NotNull [] frames;
        private final byte @NotNull [] digest;

        private RegisteredImageEntry(@NotNull ImageGraphics graphics, @NotNull String framesPath,
                                     @NotNull PictureSheet sheet, int @NotNull [] frames, byte @NotNull [] digest) {
            super(graphics);

            this.framesPath = framesPath;
            this.sheet      = sheet;
            this.frames     = frames.clone();
            this.digest     = digest;
        }

        /**
         * Writes the tag and the recipe of the entry; the logged objects the recipe uses are written as their log indices.
         *
         * @param output the output
         * @param core   the core whose log holds the entry
         * @throws IOException if the output fails
         */
        @Override
        void write(@NotNull DataOutputStream output, @NotNull ScriptGraphicsCore core) throws IOException {
            output.writeByte(REGISTERED_IMAGE_TAG);
            output.writeUTF(this.framesPath);
            output.writeInt(core.requireLogIndex(this.sheet));
            writeValues(output, this.frames);
            output.writeInt(this.digest.length);
            output.write(this.digest);
        }
    }

    /**
     * The resource handles of one kind: the handle id of each resource name, the reader of the resources and the tag of their log entries.
     */
    private final class ResourceHandles {
        private final int tag;
        private final @NotNull String kindName;
        private final @NotNull NamedResourceReader reader;

        private final @NotNull Map<String, Integer> ids;

        private ResourceHandles(int tag, @NotNull String kindName, @NotNull NamedResourceReader reader) {
            this.tag      = tag;
            this.kindName = kindName;
            this.reader   = reader;

            this.ids = new HashMap<>();
        }

        /**
         * Finds the handle of a resource, reading the resource on its first use.
         *
         * @return the handle id
         * @throws ScriptRefusalException if the resource is missing or cannot be read as the kind
         */
        private int find(@NotNull String name) {
            return ScriptGraphicsCore.this.findHandle(this.ids, name, this.kindName, () -> this.reader.read(name),
                                                      handle -> new ResourceEntry(handle, this, name));
        }
    }


    /**
     * Reads a count of a saved graphics log and checks it against the bytes left in the input.
     *
     * @param input       the input
     * @param elementSize the smallest number of bytes each counted element takes in the input
     * @return the count
     * @throws IOException if the input ends early, or the count is negative or larger than the elements the rest of the input can hold
     */
    private static int readCount(@NotNull DataInputStream input, int elementSize) throws IOException {
        int count = input.readInt();

        if (count < 0 || count > input.available() / elementSize) {
            throw Exceptions.newIOException("The saved graphics log holds the count {0}.", count);
        }

        return count;
    }

    /**
     * Reads the integers of a saved graphics log entry: the count, then each value.
     *
     * @throws IOException if the input ends early, or the count is negative or larger than the rest of the input holds
     */
    private static int @NotNull [] readValues(@NotNull DataInputStream input) throws IOException {
        int[] values = new int[readCount(input, Integer.BYTES)];

        for (int index = 0; index < values.length; index++) {
            values[index] = input.readInt();
        }

        return values;
    }

    private static void writeValues(@NotNull DataOutputStream output, int @NotNull [] values) throws IOException {
        output.writeInt(values.length);

        for (int value : values) {
            output.writeInt(value);
        }
    }

    private static @Nullable String readOptionalText(@NotNull DataInputStream input) throws IOException {
        return input.readBoolean() ? input.readUTF() : null;
    }

    private static void writeOptionalText(@NotNull DataOutputStream output, @Nullable String text) throws IOException {
        output.writeBoolean(text != null);

        if (text != null) {
            output.writeUTF(text);
        }
    }

    /**
     * Creates the key of a sheet handle by its name and arguments.
     */
    private static @NotNull String createSheetKey(@NotNull String name, int @NotNull [] layout,
                                                  @Nullable String teamColor, @Nullable String shadow, @Nullable ImageGrp sd) {
        return name + '|' + Arrays.toString(layout) + '|' + teamColor + '|' + shadow + '|' + (sd == null ? null : sd.getName());
    }

    /**
     * Expands the frame sets a script plays into the sheet frame of each frame of the graphics.
     *
     * @param layout    the layout of the sheet
     * @param frameSets the sheet's frame set for each frame set the script plays, or {@code null} for the sheet's own order
     * @return the sheet frame of each frame
     * @throws ScriptRefusalException if there is no frame set or a frame set is outside the sheet
     */
    static int @NotNull [] expandFrameSets(@NotNull SheetLayout layout, int @Nullable [] frameSets) {
        int directions = layout.getDirections();
        int setCount = layout.getFrameCount() / directions;
        int[] sets = frameSets;

        if (sets == null) {
            sets = new int[setCount];

            for (int set = 0; set < setCount; set++) {
                sets[set] = set;
            }
        }

        if (sets.length == 0) {
            throw ScriptRefusalException.newRangeError("The frame sets are empty.");
        }

        int[] frames = new int[sets.length * directions];

        for (int index = 0; index < sets.length; index++) {
            ScriptCoreUtils.requireId("frame set", sets[index], setCount);

            for (int direction = 0; direction < directions; direction++) {
                frames[index * directions + direction] = sets[index] * directions + direction;
            }
        }

        return frames;
    }

    /**
     * Reads a value from {@code 0} to a maximum, or {@code -1} for none.
     *
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument is neither {@code -1} nor from {@code 0} to the maximum
     */
    private static int readOptionalValue(@NotNull ScriptCall call, int index, @NotNull String kind, int maximum) throws ScriptException {
        int value = call.getInt(index);

        return value == ScriptCoreUtils.NO_ID ? ScriptCoreUtils.NO_ID : ScriptCoreUtils.requireId(kind, value, maximum + 1);
    }


    private final @NotNull ScriptGame scriptGame;
    private final @NotNull ScriptUnitCore unitCore;
    private final @NotNull ScriptSpriteCore spriteCore;
    private final @NotNull ScriptResources resources;

    /**
     * The resource handles by id.
     */
    private final @NotNull List<Object> handles;
    private final @NotNull ResourceHandles grps;
    private final @NotNull ResourceHandles anims;
    private final @NotNull ResourceHandles images;
    private final @NotNull ResourceHandles sounds;
    private final @NotNull Map<String, Integer> sheetIds;
    /**
     * The handles of the graphics of sheets in the order of frame sets ({@code getSheetFrames}), by sheet and frames.
     */
    private final @NotNull Map<PictureSheet, Map<String, Integer>> sheetFrameIds;

    /**
     * The decoded text resources by name.
     */
    private final @NotNull Map<String, String> texts;

    /**
     * The graphics of each sheet with its own frame order, made on first use.
     */
    private final @NotNull Map<PictureSheet, ImageGraphics> sheetGraphics;
    /**
     * The bytes the sprite sheets of each graphics of sheet frames take ({@link PictureSheetConverter#countSheetBytes}).
     */
    private final @NotNull Map<ImageGraphics, Long> sheetGraphicsBytes;

    /**
     * The graphics of sheet frames shared code was given and the bytes their sprite sheets take, the same on every machine.
     */
    private final @NotNull Set<ImageGraphics> sharedSheetGraphics;
    private long sharedSheetBytes;
    /**
     * The graphics of sheet frames shared or local code was given and the bytes their sprite sheets take.
     */
    private final @NotNull Set<ImageGraphics> countedSheetGraphics;
    private long sheetBytes;

    private @Nullable PictureSheetConverter converter;

    /**
     * The graphics log in creation order and the log index of each logged object.
     */
    private final @NotNull List<LogEntry> log;
    private final @NotNull Map<Object, Integer> logIndices;
    /**
     * Whether a saved log is being replayed, which counts no sheet bytes ({@link #countSheetGraphics}).
     */
    private boolean replaying;

    /**
     * Creates a {@link ScriptGraphicsCore} instance without resource handles.
     *
     * @param scriptGame the game binding
     * @param unitCore   the unit functions, which read unit arguments
     * @param spriteCore the sprite and image functions, which read image arguments
     * @param resources  the resources of the map
     */
    ScriptGraphicsCore(@NotNull ScriptGame scriptGame, @NotNull ScriptUnitCore unitCore, @NotNull ScriptSpriteCore spriteCore,
                       @NotNull ScriptResources resources) {
        this.scriptGame = scriptGame;
        this.unitCore   = unitCore;
        this.spriteCore = spriteCore;
        this.resources  = resources;

        this.handles       = new ArrayList<>();
        this.grps          = new ResourceHandles(GRP_TAG, "GRP", this::readGrp);
        this.anims         = new ResourceHandles(ANIM_TAG, "anim", this::readAnim);
        this.images        = new ResourceHandles(IMAGE_TAG, "image", this::readImage);
        this.sounds        = new ResourceHandles(SOUND_TAG, "sound", this::readSound);
        this.sheetIds      = new HashMap<>();
        this.sheetFrameIds = new IdentityHashMap<>();

        this.texts = new HashMap<>();

        this.sheetGraphics      = new HashMap<>();
        this.sheetGraphicsBytes = new HashMap<>();

        this.sharedSheetGraphics  = new HashSet<>();
        this.sharedSheetBytes     = 0;
        this.countedSheetGraphics = new HashSet<>();
        this.sheetBytes           = 0;

        this.converter = null;

        this.log        = new ArrayList<>();
        this.logIndices = new IdentityHashMap<>();
        this.replaying  = false;
    }

    /**
     * Defines the functions of {@code core.resources}.
     *
     * @param namespace the namespace
     */
    void defineResources(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("has", 1, call -> {
            String name = call.getString(0);

            return this.resources.findEntry(name) != null;
        });
        namespace.defineFunction("getGrp", 1, call -> {
            String name = call.getString(0);

            return (double) this.grps.find(name);
        });
        namespace.defineFunction("getAnim", 1, call -> {
            String name = call.getString(0);

            return (double) this.anims.find(name);
        });
        namespace.defineFunction("getImage", 1, call -> {
            String name = call.getString(0);

            return (double) this.images.find(name);
        });
        namespace.defineFunction("getSound", 1, call -> {
            String name = call.getString(0);

            return (double) this.sounds.find(name);
        });
        namespace.defineFunction("readText", 1, call -> {
            String name = call.getString(0);
            String text = this.texts.get(name);

            if (text != null) {
                return text;
            }

            try {
                byte[] content = this.readContent(name);
                CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                                                               .onUnmappableCharacter(CodingErrorAction.REPORT);

                text = decoder.decode(ByteBuffer.wrap(content)).toString();
            } catch (CharacterCodingException exception) {
                throw ScriptRefusalException.newError("The resource {0} is no UTF-8 text.", name);
            } catch (IOException exception) {
                throw ScriptRefusalException.newError("The resource {0} cannot be read: {1}", name, exception.getMessage());
            }

            if (!text.isEmpty() && text.charAt(0) == BYTE_ORDER_MARK) {
                text = text.substring(1);
            }

            this.texts.put(name, text);

            return text;
        });
        namespace.defineFunction("getSheet", 11, call -> {
            String name = call.getString(0);
            int[] layout = new int[SHEET_LAYOUT_ARGUMENTS];

            for (int index = 0; index < layout.length; index++) {
                layout[index] = call.getInt(index + 1);
            }

            String teamColor = ScriptCoreUtils.readOptionalString(call, SHEET_TEAM_COLOR_ARGUMENT);
            String shadow = ScriptCoreUtils.readOptionalString(call, SHEET_SHADOW_ARGUMENT);
            ImageGrp sd = this.readHandle(call, SHEET_SD_ARGUMENT, ImageGrp.class, "GRP");

            return (double) this.findSheet(name, layout, teamColor, shadow, sd);
        });
        namespace.defineFunction("getSheetFrames", 2, call -> {
            PictureSheet sheet = this.readSheet(call, 0);

            return (double) this.findSheetFrames(sheet, expandFrameSets(sheet.getLayout(), ScriptCoreUtils.readIntegers(call, 1)));
        });
        namespace.defineFunction("getSheetFrameCount", 1, call -> (double) this.readSheet(call, 0).getLayout().getFrameCount());
        namespace.defineFunction("getSheetDirections", 1, call -> (double) this.readSheet(call, 0).getLayout().getDirections());
        namespace.defineFunction("getSheetWidth", 1, call -> (double) this.readSheet(call, 0).getLayout().getCanvasWidth());
        namespace.defineFunction("getSheetHeight", 1, call -> (double) this.readSheet(call, 0).getLayout().getCanvasHeight());
        namespace.defineFunction("getImageWidth", 1, call -> (double) this.readPicture(call, 0).getWidth());
        namespace.defineFunction("getImageHeight", 1, call -> (double) this.readPicture(call, 0).getHeight());
    }

    /**
     * Reads an image handle argument ({@code core.resources.getImage}).
     *
     * @param call  the call
     * @param index the argument index
     * @return the picture of the image
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no image handle
     */
    @NotNull Picture readPicture(@NotNull ScriptCall call, int index) throws ScriptException {
        Picture picture = this.readOptionalPicture(call, index);

        if (picture == null) {
            throw ScriptRefusalException.newRangeError("An image handle is needed, not -1.");
        }

        return picture;
    }

    /**
     * Reads an image handle argument ({@code core.resources.getImage}) or {@code -1} for none.
     *
     * @param call  the call
     * @param index the argument index
     * @return the picture of the image, or {@code null} for {@code -1}
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no image handle
     */
    @Nullable Picture readOptionalPicture(@NotNull ScriptCall call, int index) throws ScriptException {
        return this.readHandle(call, index, Picture.class, "image");
    }

    /**
     * Reads a sheet handle argument ({@code core.resources.getSheet}).
     *
     * @param call  the call
     * @param index the argument index
     * @return the sheet
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no sheet handle
     */
    @NotNull PictureSheet readSheet(@NotNull ScriptCall call, int index) throws ScriptException {
        PictureSheet sheet = this.readHandle(call, index, PictureSheet.class, "sheet");

        if (sheet == null) {
            throw ScriptRefusalException.newRangeError("A sheet handle is needed, not -1.");
        }

        return sheet;
    }

    /**
     * Returns the converter of sheets to the GRPs of the map's tileset palette, made on first use.
     *
     * @return the converter
     * @throws ScriptRefusalException if the game has no game data or the palette cannot be read
     */
    @NotNull PictureSheetConverter getConverter() {
        PictureSheetConverter current = this.converter;

        if (current == null) {
            Game game = this.scriptGame.getGame();
            GameData gameData = game.getGameData();

            if (gameData == null) {
                throw ScriptRefusalException.newTypeError("The game has no game data to convert a sheet with.");
            }

            String palettePath = ScrResourceKeys.getTilesetPalettePath(game.getMap().getTileset());

            try {
                current = new PictureSheetConverter(TilesetGraphicsUtils.createPalette(gameData.readInstalledFile(palettePath)));
            } catch (IOException exception) {
                throw ScriptRefusalException.newError("The tileset palette cannot be read: {0}", exception.getMessage());
            }

            this.converter = current;
        }

        return current;
    }

    /**
     * Creates the graphics of frames of a sheet: its GRP ({@link PictureSheetConverter#createGrp}) and the sprite sheets created when first
     * drawn.
     *
     * @param sheet  the sheet
     * @param frames the sheet frame of each frame of the graphics
     * @param grp    the GRP bytes of the frames
     * @return the graphics
     * @throws ScriptRefusalException if the GRP of the shadow picture cannot be made or a GRP cannot be read
     */
    @NotNull ImageGraphics createSheetGraphics(@NotNull PictureSheet sheet, int @NotNull [] frames, byte @NotNull [] grp) {
        ImageGraphics graphics;

        try {
            byte[] shadowGrp = sheet.hasShadow() ? this.getConverter().createShadowGrp(sheet, frames) : null;

            graphics = this.getReplacements().createSheetGraphics(sheet, frames, grp, shadowGrp);
        } catch (IOException | IllegalArgumentException exception) {
            throw ScriptRefusalException.newError("The sheet {0} cannot be converted: {1}", sheet.getName(), exception.getMessage());
        }

        this.sheetGraphicsBytes.put(graphics,
                                    PictureSheetConverter.countSheetBytes(sheet.getLayout(), frames, sheet.hasTeamColor(), sheet.hasShadow()));
        this.countSheetGraphics(sheet, graphics);

        return graphics;
    }

    /**
     * Creates the GRP of frames of a sheet ({@link PictureSheetConverter#createGrp}).
     *
     * @param sheet  the sheet
     * @param frames the sheet frame of each GRP frame
     * @return the GRP bytes
     * @throws ScriptRefusalException if the SD frames of the sheet cannot be decoded
     */
    byte @NotNull [] createGrp(@NotNull PictureSheet sheet, int @NotNull [] frames) {
        try {
            return this.getConverter().createGrp(sheet, frames);
        } catch (IOException exception) {
            throw ScriptRefusalException.newError("The sheet {0} cannot be converted: {1}", sheet.getName(), exception.getMessage());
        }
    }

    /**
     * Creates the graphics of a registered image type of a sheet's frames: the GRP of the frames, which goes into the game's copy of the game
     * data under the frames path of the type ({@link GameData#putGameFile}), and the graphics of the frames.
     *
     * @param framesPath the path of the frames of the image type
     * @param sheet      the sheet
     * @param frames     the sheet frame of each frame of the graphics
     * @return the graphics
     * @throws ScriptRefusalException if the sheet cannot be converted or the game has no game data
     */
    @NotNull ImageGraphics registerImageGraphics(@NotNull String framesPath, @NotNull PictureSheet sheet, int @NotNull [] frames) {
        return this.registerImageGraphics(framesPath, sheet, frames, this.createGrp(sheet, frames));
    }

    /**
     * Creates the graphics of a registered image type of a sheet's frames from the GRP of the frames, which goes into the game's copy of the
     * game data under the frames path of the type ({@link GameData#putGameFile}).
     *
     * @throws ScriptRefusalException if the shadow GRP cannot be made or the game has no game data
     */
    private @NotNull ImageGraphics registerImageGraphics(@NotNull String framesPath,
                                                         @NotNull PictureSheet sheet, int @NotNull [] frames, byte @NotNull [] grp) {
        GameData gameData = this.scriptGame.getGame().requireGameData();
        ImageGraphics graphics = this.createSheetGraphics(sheet, frames, grp);

        gameData.putGameFile(framesPath, grp);
        this.addLogEntry(new RegisteredImageEntry(graphics, framesPath, sheet, frames, ScriptResources.digest(grp)));

        return graphics;
    }

    /**
     * Finds the log index of an object.
     *
     * @param object the object
     * @return the log index, or {@code -1} if the log does not hold the object
     */
    @Override
    public int findLogIndex(@NotNull Object object) {
        Integer logIndex = this.logIndices.get(object);

        return logIndex == null ? ScriptCoreUtils.NO_ID : logIndex;
    }

    /**
     * Finds the object of a log index.
     *
     * @param logIndex the log index
     * @return the object, or {@code null} if the log has no such index
     */
    @Override
    public @Nullable Object findLogged(int logIndex) {
        return logIndex >= 0 && logIndex < this.log.size() ? this.log.get(logIndex).getObject() : null;
    }

    /**
     * Writes the graphics log for a saved game: the entries in creation order, then the sheet bytes of the graphics of sheet frames that shared code
     * was given and of those that shared or local code was given, then the log indices of both.
     *
     * @param output the output
     * @throws IOException if the output fails
     */
    void writeLog(@NotNull DataOutputStream output) throws IOException {
        output.writeInt(this.log.size());

        for (LogEntry entry : this.log) {
            entry.write(output, this);
        }

        output.writeLong(this.sharedSheetBytes);
        output.writeLong(this.sheetBytes);
        this.writeLogIndices(output, this.sharedSheetGraphics);
        this.writeLogIndices(output, this.countedSheetGraphics);
    }

    /**
     * Replays the graphics log of a saved game ({@link #writeLog}): creates the logged objects in log order under the same handle ids, the GRPs
     * of the registered image types in the game data included, then takes the counted graphics of sheet frames and checks their sheet bytes.
     *
     * @param input the input
     * @throws IOException           if the log ends early, an entry does not create its object again or the sheet bytes differ
     * @throws IllegalStateException if the core created an object already
     */
    void replayLog(@NotNull DataInputStream input) throws IOException {
        if (!this.handles.isEmpty() || !this.log.isEmpty()) {
            throw Exceptions.newIllegalStateException("The graphics of the script were created already.");
        }

        int count = readCount(input, Byte.BYTES);

        this.replaying = true;

        try {
            for (int logIndex = 0; logIndex < count; logIndex++) {
                this.replayEntry(input);

                if (this.log.size() != logIndex + 1) {
                    throw Exceptions.newIOException("The saved graphics log entry {0} creates no object.", logIndex);
                }
            }
        } catch (ScriptRefusalException exception) {
            throw Exceptions.newIOException(exception, "The saved graphics cannot be created again: {0}", exception.getMessage());
        } finally {
            this.replaying = false;
        }

        long sharedBytes = input.readLong();
        long bytes = input.readLong();

        this.readLogIndices(input, this.sharedSheetGraphics);
        this.readLogIndices(input, this.countedSheetGraphics);

        this.sharedSheetBytes = this.sumSheetBytes(this.sharedSheetGraphics);
        this.sheetBytes       = this.sumSheetBytes(this.countedSheetGraphics);

        if (this.sharedSheetBytes != sharedBytes || this.sheetBytes != bytes) {
            throw Exceptions.newIOException("The saved sheet graphics take {0} and {1} bytes; created again they take {2} and {3}.",
                                            sharedBytes, bytes, this.sharedSheetBytes, this.sheetBytes);
        }
    }

    /**
     * Reads the tag of a saved log entry and creates its object again through the path that logged it.
     *
     * @throws IOException if the entry ends early, has an unknown tag or does not fit the log
     */
    private void replayEntry(@NotNull DataInputStream input) throws IOException {
        int tag = input.readUnsignedByte();

        switch (tag) {
            case GRP_TAG -> this.grps.find(input.readUTF());
            case ANIM_TAG -> this.anims.find(input.readUTF());
            case IMAGE_TAG -> this.images.find(input.readUTF());
            case SOUND_TAG -> this.sounds.find(input.readUTF());
            case SHEET_TAG -> SheetEntry.replay(input, this);
            case SHEET_FRAMES_TAG -> SheetFramesEntry.replay(input, this);
            case SHEET_GRAPHICS_TAG -> SheetGraphicsEntry.replay(input, this);
            case REGISTERED_IMAGE_TAG -> RegisteredImageEntry.replay(input, this);
            default -> throw Exceptions.newIOException("The saved graphics log holds the unknown entry tag {0}.", tag);
        }
    }

    /**
     * Finds the handle of a sheet of a resource and its arguments, reading the sheet on its first use.
     *
     * @return the handle id
     * @throws ScriptRefusalException if a picture is missing or the layout does not fit it
     */
    private int findSheet(@NotNull String name, int @NotNull [] layout, @Nullable String teamColor, @Nullable String shadow, @Nullable ImageGrp sd) {
        return this.findHandle(this.sheetIds, createSheetKey(name, layout, teamColor, shadow, sd), "sheet",
                               () -> this.readSheet(name, layout, teamColor, shadow, sd),
                               sheet -> new SheetEntry(sheet, name, layout, teamColor, shadow, sd));
    }

    /**
     * Finds the handle of the graphics of a sheet in the order of frame sets, creating them on their first use.
     *
     * @param sheet  the sheet
     * @param frames the sheet frame of each frame of the graphics
     * @return the handle id
     * @throws ScriptRefusalException if the sheet cannot be converted or the sheets would exceed the budget
     */
    private int findSheetFrames(@NotNull PictureSheet sheet, int @NotNull [] frames) {
        Map<String, Integer> ids = this.sheetFrameIds.computeIfAbsent(sheet, created -> new HashMap<>());
        String key = Arrays.toString(frames);
        Integer id = ids.get(key);

        if (id != null) {
            this.countSheetGraphics(sheet, (ImageGraphics) this.handles.get(id));

            return id;
        }

        int newId = this.handles.size();
        ImageGraphics graphics = this.createSheetGraphics(sheet, frames, this.createGrp(sheet, frames));

        this.handles.add(graphics);
        ids.put(key, newId);
        this.addLogEntry(new SheetFramesEntry(graphics, sheet, frames));

        return newId;
    }

    /**
     * Adds an entry to the graphics log.
     */
    private void addLogEntry(@NotNull LogEntry entry) {
        this.logIndices.put(entry.getObject(), this.log.size());
        this.log.add(entry);
    }

    /**
     * Finds the log index of an object the core created.
     *
     * @throws IllegalStateException if the log does not hold the object
     */
    private int requireLogIndex(@NotNull Object object) {
        int logIndex = this.findLogIndex(object);

        if (logIndex == ScriptCoreUtils.NO_ID) {
            throw Exceptions.newIllegalStateException("The graphics log holds no {0} the script uses.", object.getClass().getSimpleName());
        }

        return logIndex;
    }

    /**
     * Writes the log indices of counted graphics in log order.
     */
    private void writeLogIndices(@NotNull DataOutputStream output, @NotNull Set<ImageGraphics> graphics) throws IOException {
        int[] logIndices = new int[graphics.size()];
        int position = 0;

        for (ImageGraphics counted : graphics) {
            logIndices[position++] = this.requireLogIndex(counted);
        }

        Arrays.sort(logIndices);
        output.writeInt(logIndices.length);

        for (int logIndex : logIndices) {
            output.writeInt(logIndex);
        }
    }

    /**
     * Reads the log indices of counted graphics into a set.
     *
     * @throws IOException if the input ends early or an index names no graphics of sheet frames
     */
    private void readLogIndices(@NotNull DataInputStream input, @NotNull Set<ImageGraphics> graphics) throws IOException {
        int count = readCount(input, Integer.BYTES);

        graphics.clear();

        for (int index = 0; index < count; index++) {
            ImageGraphics counted = this.requireLogged(input.readInt(), ImageGraphics.class);

            if (!this.sheetGraphicsBytes.containsKey(counted)) {
                throw Exceptions.newIOException("The saved counted graphics are no graphics of sheet frames.");
            }

            graphics.add(counted);
        }
    }

    /**
     * Sums the sheet bytes of graphics of sheet frames.
     */
    private long sumSheetBytes(@NotNull Set<ImageGraphics> graphics) {
        long bytes = 0;

        for (ImageGraphics counted : graphics) {
            bytes += this.sheetGraphicsBytes.get(counted);
        }

        return bytes;
    }

    /**
     * Reads a sound handle argument ({@code core.resources.getSound}).
     *
     * @param call  the call
     * @param index the argument index
     * @return the sound file of the handle
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no sound handle
     */
    byte @NotNull [] readSoundFile(@NotNull ScriptCall call, int index) throws ScriptException {
        byte[] file = this.readHandle(call, index, byte[].class, "sound");

        if (file == null) {
            throw ScriptRefusalException.newRangeError("A sound handle is needed, not -1.");
        }

        return file;
    }

    /**
     * Defines the functions of {@code core.graphics}.
     *
     * @param namespace the namespace
     */
    void defineGraphics(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("replaceImage", 4, call -> {
            int imageType = this.readImageType(call, 0);
            ImageGraphics graphics = this.readGraphics(call, 1);

            this.getReplacements().replaceImage(imageType, graphics);

            return null;
        });
        namespace.defineFunction("restoreImage", 1, call -> {
            this.getReplacements().restoreImage(this.readImageType(call, 0));

            return null;
        });
        namespace.defineFunction("replaceUnitImage", 5, call -> {
            Unit unit = this.unitCore.readUnit(call, 0);
            int imageType = this.readImageType(call, 1);
            ImageGraphics graphics = this.readGraphics(call, 2);

            this.getReplacements().replaceUnitImage(unit, imageType, graphics);

            return null;
        });
        namespace.defineFunction("restoreUnitImage", 2, call -> {
            Unit unit = this.unitCore.readUnit(call, 0);

            this.getReplacements().restoreUnitImage(unit, this.readImageType(call, 1));

            return null;
        });
        namespace.defineFunction("replaceImageShadow", 4, call -> {
            int imageType = this.readImageType(call, 0);

            this.getReplacements().setTypeShadow(imageType, this.readPartGraphics(call, 1));

            return null;
        });
        namespace.defineFunction("restoreImageShadow", 1, call -> {
            this.getReplacements().setTypeShadow(this.readImageType(call, 0), null);

            return null;
        });
        namespace.defineFunction("replaceImageRemains", 4, call -> {
            int imageType = this.readImageType(call, 0);

            this.getReplacements().setTypeRemains(imageType, this.readPartGraphics(call, 1));

            return null;
        });
        namespace.defineFunction("restoreImageRemains", 1, call -> {
            this.getReplacements().setTypeRemains(this.readImageType(call, 0), null);

            return null;
        });
        namespace.defineFunction("replaceUnitShadow", 4, call -> {
            Unit unit = this.unitCore.readUnit(call, 0);

            this.getReplacements().setUnitShadow(unit, this.readPartGraphics(call, 1));

            return null;
        });
        namespace.defineFunction("restoreUnitShadow", 1, call -> {
            this.getReplacements().setUnitShadow(this.unitCore.readUnit(call, 0), null);

            return null;
        });
        namespace.defineFunction("replaceUnitRemains", 4, call -> {
            Unit unit = this.unitCore.readUnit(call, 0);

            this.getReplacements().setUnitRemains(unit, this.readPartGraphics(call, 1));

            return null;
        });
        namespace.defineFunction("restoreUnitRemains", 1, call -> {
            this.getReplacements().setUnitRemains(this.unitCore.readUnit(call, 0), null);

            return null;
        });
        namespace.defineFunction("replaceImageGraphics", 4, call -> {
            SpriteImage image = this.spriteCore.readImage(call, 0);
            ImageGraphics graphics = this.readGraphics(call, 1);

            this.getReplacements().replaceImageGraphics(image, graphics);

            return null;
        });
        namespace.defineFunction("restoreImageGraphics", 1, call -> {
            this.getReplacements().restoreImageGraphics(this.spriteCore.readImage(call, 0));

            return null;
        });
        namespace.defineFunction("setImageFrame", 2, call -> {
            SpriteImage image = this.spriteCore.readImage(call, 0);
            int frame = readOptionalValue(call, 1, "frame", MAXIMUM_FRAME);

            this.getReplacements().setImageFrame(image, frame);

            return null;
        });
        namespace.defineFunction("holdImageFrame", 2, call -> {
            SpriteImage image = this.spriteCore.readImage(call, 0);
            int frame = readOptionalValue(call, 1, "frame", MAXIMUM_FRAME);

            this.getReplacements().holdImageFrame(image, frame);

            return null;
        });
        namespace.defineFunction("playImage", 7, call -> {
            SpriteImage image = this.spriteCore.readImage(call, 0);
            int[] frameSets = ScriptCoreUtils.readIntegers(call, 1);
            int frameTime = call.getInt(2);
            boolean loop = call.getBoolean(3);
            boolean own = call.getInt(4) == ScriptCoreUtils.NO_ID &&
                          call.getInt(5) == ScriptCoreUtils.NO_ID &&
                          call.getInt(6) == ScriptCoreUtils.NO_ID;
            ImageGraphics graphics = own ? null : this.readGraphics(call, 4);

            try {
                this.getReplacements().playImage(image, frameSets, frameTime, loop, graphics);
            } catch (IllegalArgumentException exception) {
                throw ScriptRefusalException.newRangeError(exception.getMessage());
            }

            return null;
        });
        namespace.defineFunction("stopPlayingImage", 1, call -> {
            this.getReplacements().stopPlayingImage(this.spriteCore.readImage(call, 0));

            return null;
        });
        namespace.defineFunction("setImageDrawFunction", 2, call -> {
            SpriteImage image = this.spriteCore.readImage(call, 0);
            int drawFunction = readOptionalValue(call, 1, "draw function", ClassicDatRegion.DRAW_FUNCTION_LIMIT - 1);

            this.getReplacements().setImageDrawFunction(image, drawFunction);

            return null;
        });
    }

    /**
     * Reads an image type argument.
     *
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument is not an image type, the registered ones included
     */
    private int readImageType(@NotNull ScriptCall call, int index) throws ScriptException {
        return ScriptCoreUtils.requireId("image type", call.getInt(index), this.scriptGame.requireContentCore().getImageTypeCount());
    }

    private @NotNull ImageReplacements getReplacements() {
        return this.scriptGame.getImageReplacements();
    }

    /**
     * Reads the three handle arguments of graphics: a GRP, an HD anim and an HD2 anim, each {@code -1} for none; a sheet handle or a handle of
     * sheet frames ({@code getSheetFrames}) in place of the GRP, with both anims {@code -1}.
     *
     * @throws ScriptException        if an argument is not an integer
     * @throws ScriptRefusalException if an argument names no handle of its kind, all three are {@code -1}, the HD anim is an HD2 anim or the HD2 anim an HD anim
     */
    private @NotNull ImageGraphics readGraphics(@NotNull ScriptCall call, int index) throws ScriptException {
        int first = call.getInt(index);
        Object handle = first >= 0 && first < this.handles.size() ? this.handles.get(first) : null;

        if (handle instanceof PictureSheet || handle instanceof ImageGraphics) {
            if (call.getInt(index + 1) != ScriptCoreUtils.NO_ID || call.getInt(index + 2) != ScriptCoreUtils.NO_ID) {
                throw ScriptRefusalException.newRangeError("A sheet is given without anims.");
            }

            return handle instanceof ImageGraphics graphics ? graphics : this.findSheetGraphics((PictureSheet) handle);
        }

        ImageGrp grp = this.readHandle(call, index, ImageGrp.class, "GRP");
        ImageAnim hdAnim = this.readHandle(call, index + 1, ImageAnim.class, "anim");
        ImageAnim hd2Anim = this.readHandle(call, index + 2, ImageAnim.class, "anim");

        try {
            return ImageGraphics.of(grp, hdAnim, hd2Anim);
        } catch (IllegalArgumentException exception) {
            throw ScriptRefusalException.newRangeError(exception.getMessage());
        }
    }

    /**
     * Reads the three handle arguments of the graphics of a shadow or of remains ({@link #readGraphics}); all three {@code -1} draw nothing.
     *
     * @throws ScriptException        if an argument is not an integer
     * @throws ScriptRefusalException if an argument names no handle of its kind, the HD anim is an HD2 anim or the HD2 anim an HD anim
     */
    private @NotNull ImageGraphics readPartGraphics(@NotNull ScriptCall call, int index) throws ScriptException {
        if (call.getInt(index) == ScriptCoreUtils.NO_ID &&
            call.getInt(index + 1) == ScriptCoreUtils.NO_ID &&
            call.getInt(index + 2) == ScriptCoreUtils.NO_ID) {
            return ImageGraphics.HIDDEN;
        }

        return this.readGraphics(call, index);
    }

    /**
     * Finds the graphics of a sheet in its own frame order, made on first use.
     */
    private @NotNull ImageGraphics findSheetGraphics(@NotNull PictureSheet sheet) {
        ImageGraphics graphics = this.sheetGraphics.get(sheet);

        if (graphics == null) {
            int[] frames = new int[sheet.getLayout().getFrameCount()];

            for (int frame = 0; frame < frames.length; frame++) {
                frames[frame] = frame;
            }

            graphics = this.createSheetGraphics(sheet, frames, this.createGrp(sheet, frames));
            this.sheetGraphics.put(sheet, graphics);
            this.addLogEntry(new SheetGraphicsEntry(graphics, sheet));
        } else {
            this.countSheetGraphics(sheet, graphics);
        }

        return graphics;
    }

    /**
     * Counts the sheet bytes of graphics of sheet frames a call gives, once per graphics, by the distinct sheet frames they show. Shared code
     * counts the graphics shared code was given, the same on every machine; local code counts all graphics. A replay of a saved log counts none.
     *
     * @throws ScriptRefusalException if the sheets would exceed the budget
     */
    private void countSheetGraphics(@NotNull PictureSheet sheet, @NotNull ImageGraphics graphics) {
        if (this.replaying) {
            return;
        }

        long bytes = this.sheetGraphicsBytes.get(graphics);
        boolean local = this.scriptGame.isLocal();

        if (local ? !this.countedSheetGraphics.contains(graphics) && this.sheetBytes + bytes > SHEET_BUDGET
                  : !this.sharedSheetGraphics.contains(graphics) && this.sharedSheetBytes + bytes > SHEET_BUDGET) {
            throw ScriptRefusalException.newRangeError("The sheet {0} would take the sheets of the map past {1} MiB.",
                                                       sheet.getName(), SHEET_BUDGET_MEBIBYTES);
        }

        if (!local && this.sharedSheetGraphics.add(graphics)) {
            this.sharedSheetBytes += bytes;
        }

        if (this.countedSheetGraphics.add(graphics)) {
            this.sheetBytes += bytes;
        }
    }

    /**
     * Reads a picture as a sheet after checking its layout.
     *
     * @throws IOException            if a picture cannot be read
     * @throws ScriptRefusalException if the layout does not fit the picture
     */
    private @NotNull PictureSheet readSheet(@NotNull String name, int @NotNull [] layout,
                                            @Nullable String teamColor, @Nullable String shadow, @Nullable ImageGrp sd) throws IOException {
        Picture picture = PictureFileUtils.read(this.readContent(name), name);
        Picture teamPicture = teamColor == null ? null : PictureFileUtils.read(this.readContent(teamColor), teamColor);
        Picture shadowPicture = shadow == null ? null : PictureFileUtils.read(this.readContent(shadow), shadow);
        GrpFile sdFrames = sd == null ? null : GrpFile.parse(this.readContent(sd.getName()));
        PictureSheet sheet;

        try {
            SheetLayout sheetLayout = SheetLayout.create(picture.getWidth(), picture.getHeight(), layout[0], layout[1], layout[2], layout[3],
                                                         layout[SHEET_SCALE], layout[SHEET_ANCHOR_X], layout[SHEET_ANCHOR_Y]);

            sheet = PictureSheet.create(name, picture, sheetLayout, teamPicture, shadowPicture, sdFrames);
        } catch (IllegalArgumentException exception) {
            throw ScriptRefusalException.newRangeError("The sheet {0} does not fit: {1}", name, exception.getMessage());
        }

        return sheet;
    }

    /**
     * Reads a handle argument of a kind.
     *
     * @return the handle's resource, or {@code null} for {@code -1}
     * @throws ScriptException        if the argument is not an integer
     * @throws ScriptRefusalException if the argument names no handle of the kind
     */
    private <T> @Nullable T readHandle(@NotNull ScriptCall call, int index, @NotNull Class<T> kind, @NotNull String kindName) throws ScriptException {
        int id = call.getInt(index);

        if (id == ScriptCoreUtils.NO_ID) {
            return null;
        }

        Object handle = id >= 0 && id < this.handles.size() ? this.handles.get(id) : null;

        if (!kind.isInstance(handle)) {
            throw ScriptRefusalException.newRangeError("The resource handle {0} is no {1}.", id, kindName);
        }

        return kind.cast(handle);
    }

    /**
     * Finds the handle of a resource of a kind, reading the resource on its first use.
     *
     * @param ids      the handle ids of the kind by resource name
     * @param name     the resource name
     * @param kindName the kind for error messages
     * @param read     reads the resource
     * @param recipe   creates the entry of the graphics log of a new handle
     * @return the handle id
     * @throws ScriptRefusalException if the resource is missing or cannot be read as the kind
     */
    private int findHandle(@NotNull Map<String, Integer> ids, @NotNull String name, @NotNull String kindName, @NotNull ResourceReader read,
                           @NotNull Function<Object, LogEntry> recipe) {
        Integer id = ids.get(name);

        if (id != null) {
            return id;
        }

        Object handle;

        try {
            handle = read.read();
        } catch (IOException exception) {
            throw ScriptRefusalException.newError("The resource {0} is no valid {1}: {2}", name, kindName, exception.getMessage());
        }

        int newId = this.handles.size();

        this.handles.add(handle);
        ids.put(name, newId);
        this.addLogEntry(recipe.apply(handle));

        return newId;
    }

    private @NotNull ImageGrp readGrp(@NotNull String name) throws IOException {
        byte[] content = this.readContent(name);

        return this.getReplacements().readGrp(content, 0, content.length, name);
    }

    private @NotNull ImageAnim readAnim(@NotNull String name) throws IOException {
        byte[] content = this.readContent(name);

        return this.getReplacements().readAnim(content, 0, content.length, name);
    }

    private @NotNull Picture readImage(@NotNull String name) throws IOException {
        return PictureFileUtils.read(this.readContent(name), name);
    }

    /**
     * Reads a sound file and checks its format.
     *
     * @param name the resource name
     * @return the sound file
     * @throws IOException if the file is neither a RIFF WAVE of PCM nor an Ogg Vorbis file
     */
    private byte @NotNull [] readSound(@NotNull String name) throws IOException {
        byte[] content = this.readContent(name);

        EncodedSound.of(content);

        return content;
    }

    /**
     * Reads the bytes of a resource of the map.
     *
     * @throws IOException            if the resource cannot be read
     * @throws ScriptRefusalException if the map has no resource of the name
     */
    private byte @NotNull [] readContent(@NotNull String name) throws IOException {
        return this.resources.read(this.requireEntry(name));
    }

    /**
     * Finds a resource of the map.
     *
     * @throws ScriptRefusalException if the map has no resource of the name
     */
    private @NotNull ScriptResources.Entry requireEntry(@NotNull String name) {
        ScriptResources.Entry entry = this.resources.findEntry(name);

        if (entry == null) {
            throw ScriptRefusalException.newError("The map has no resource {0}.", name);
        }

        return entry;
    }
}
