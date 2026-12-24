package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasPacker;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasPlan;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The resource icons of the classic console as a map writes them: a GRP whose frames hold their pixels uncompressed, rows from the top. The
 * header is the WORD frame count, WORD width and WORD height; each frame header is the BYTE left, top, width and height of the frame in the frame
 * box and the DWORD offset of its pixels from the GRP's first byte.
 */
final class ClassicResourceIcons {
    private static final int HEADER_SIZE = 6;
    private static final int WIDTH_OFFSET = 2;
    private static final int HEIGHT_OFFSET = 4;

    private static final int FRAME_HEADER_SIZE = 8;
    private static final int FRAME_TOP_OFFSET = 1;
    private static final int FRAME_WIDTH_OFFSET = 2;
    private static final int FRAME_HEIGHT_OFFSET = 3;
    private static final int FRAME_DATA_OFFSET = 4;

    /**
     * The largest width and height of the atlas of the frames in pixels.
     */
    private static final int ATLAS_MAXIMUM_EXTENT = 16384;

    private static final int BYTE_MASK = 0xFF;
    private static final long DWORD_MASK = 0xFFFFFFFFL;

    /**
     * Reads the icons from the bytes of their buffer.
     *
     * @param bytes the buffer, the GRP from its first byte
     * @return the indexed sheet of the frames, or {@code null} if the bytes are not such a GRP
     */
    static @Nullable SpriteSheet parse(byte @NotNull [] bytes) {
        if (bytes.length < HEADER_SIZE) {
            return null;
        }

        int count = LittleEndianUtils.readUnsigned16(bytes, 0);
        int width = LittleEndianUtils.readUnsigned16(bytes, WIDTH_OFFSET);
        int height = LittleEndianUtils.readUnsigned16(bytes, HEIGHT_OFFSET);

        if (count == 0 || width == 0 || height == 0 || HEADER_SIZE + (long) count * FRAME_HEADER_SIZE > bytes.length) {
            return null;
        }

        List<AtlasRequest> requests = new ArrayList<>(count);

        for (int frame = 0; frame < count; frame++) {
            int header = HEADER_SIZE + frame * FRAME_HEADER_SIZE;
            int left = bytes[header] & BYTE_MASK;
            int top = bytes[header + FRAME_TOP_OFFSET] & BYTE_MASK;
            int frameWidth = bytes[header + FRAME_WIDTH_OFFSET] & BYTE_MASK;
            int frameHeight = bytes[header + FRAME_HEIGHT_OFFSET] & BYTE_MASK;
            long data = LittleEndianUtils.readInt32(bytes, header + FRAME_DATA_OFFSET) & DWORD_MASK;

            if (left + frameWidth > width || top + frameHeight > height || data + (long) frameWidth * frameHeight > bytes.length) {
                return null;
            }

            requests.add(new AtlasRequest(frameWidth, frameHeight, data << Short.SIZE | (long) frameWidth << Byte.SIZE | frameHeight));
        }

        AtlasPlan plan;

        try {
            plan = new AtlasPacker(ATLAS_MAXIMUM_EXTENT, ATLAS_MAXIMUM_EXTENT, 1, 0).pack(requests);
        } catch (IllegalArgumentException exception) {
            return null;
        }

        byte[] atlas = new byte[plan.getWidth() * plan.getHeight()];
        SpriteLayout.Builder layout = SpriteLayout.builder(width, height, plan.getWidth(), plan.getHeight());

        for (int frame = 0; frame < count; frame++) {
            int header = HEADER_SIZE + frame * FRAME_HEADER_SIZE;
            int left = bytes[header] & BYTE_MASK;
            int top = bytes[header + FRAME_TOP_OFFSET] & BYTE_MASK;
            int frameWidth = requests.get(frame).getWidth();
            int frameHeight = requests.get(frame).getHeight();
            int data = LittleEndianUtils.readInt32(bytes, header + FRAME_DATA_OFFSET);
            int atlasX = plan.getX(frame);
            int atlasY = plan.getY(frame);

            for (int row = 0; row < frameHeight; row++) {
                System.arraycopy(bytes, data + row * frameWidth, atlas, (atlasY + row) * plan.getWidth() + atlasX, frameWidth);
            }

            layout.addFrame(new SpriteFrame(left, top, frameWidth, frameHeight, atlasX, atlasY));
        }

        PixelStorage pixels = PixelStorage.ofIndexed(plan.getWidth(), plan.getHeight(), atlas);

        return new SpriteSheet(layout.build(), List.of(SheetLayer.of(LayerRoles.COLOR, pixels)));
    }

    private ClassicResourceIcons() {
    }
}
