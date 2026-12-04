package com.studentunion.identity.application.avatar;

import java.awt.geom.AffineTransform;
import java.awt.image.AffineTransformOp;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFTag;
import javax.imageio.stream.MemoryCacheImageInputStream;

import com.twelvemonkeys.imageio.metadata.jpeg.JPEG;
import com.twelvemonkeys.imageio.metadata.jpeg.JPEGSegment;
import com.twelvemonkeys.imageio.metadata.jpeg.JPEGSegmentUtil;

/** 在已缩小的像素上应用 JPEG 的 EXIF 方向，输出图不需要携带任何元数据。 */
final class JpegAvatarOrientation {
    private static final int NORMAL = 1;
    private static final int ENTRY_BYTES = 12;

    private JpegAvatarOrientation() {}

    static BufferedImage apply(byte[] jpeg, BufferedImage pixels) {
        int w = pixels.getWidth();
        int h = pixels.getHeight();
        AffineTransform transform = switch (orientation(jpeg)) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> null;
        };
        return transform == null ? pixels : new AffineTransformOp(transform, AffineTransformOp.TYPE_NEAREST_NEIGHBOR)
                .filter(pixels, null);
    }

    private static int orientation(byte[] jpeg) {
        // 常见相机将 EXIF 写在 JPEG 文件头。即使像素合法也无需为可选方向扫描大量注释或应用段。
        var header = new ByteArrayInputStream(jpeg, 0, Math.min(jpeg.length, 256 * 1024));
        try (var input = new MemoryCacheImageInputStream(header)) {
            List<JPEGSegment> segments = JPEGSegmentUtil.readSegments(input, JPEG.APP1, "Exif");
            if (segments.isEmpty()) return NORMAL;
            // 段读取器已剥除 Exif 和第一个 NUL；其余最多一个 APP1 段（64 KiB）。
            try (InputStream exif = segments.getFirst().data()) {
                return exif != null && exif.read() == 0 ? firstDirectory(ByteBuffer.wrap(exif.readAllBytes())) : NORMAL;
            }
        } catch (IOException | IllegalArgumentException malformed) {
            return NORMAL;
        }
    }

    private static int firstDirectory(ByteBuffer tiff) {
        if (tiff.remaining() < 8) return NORMAL;
        short order = tiff.getShort();
        if (order == 0x4949) tiff.order(ByteOrder.LITTLE_ENDIAN);
        else if (order != 0x4d4d) return NORMAL;
        if (tiff.getShort() != 42) return NORMAL;
        int offset = tiff.getInt();
        if (offset < 8 || offset > tiff.limit() - 2) return NORMAL;
        tiff.position(offset);
        int count = Short.toUnsignedInt(tiff.getShort());
        if (count > tiff.remaining() / ENTRY_BYTES) return NORMAL;

        // 方向是直接内嵌在 IFD0 中的一个 SHORT；跳过其他条目，不跟随 GPS、缩略图或外部值指针。
        for (int i = 0, entry = tiff.position(); i < count; i++, entry += ENTRY_BYTES) {
            if (tiff.getShort(entry) == BaselineTIFFTagSet.TAG_ORIENTATION
                    && tiff.getShort(entry + 2) == TIFFTag.TIFF_SHORT && tiff.getInt(entry + 4) == 1) {
                return tiff.getShort(entry + 8);
            }
        }
        return NORMAL;
    }
}
