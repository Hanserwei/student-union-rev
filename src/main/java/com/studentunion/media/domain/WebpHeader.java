package com.studentunion.media.domain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** JDK 无内置 WebP reader，按 RIFF 容器与 VP8 帧头规格读取尺寸，绝不解压像素。 */
final class WebpHeader {

    private WebpHeader() {
    }

    static ImageMetadata inspect(byte[] bytes) {
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 26 || Integer.toUnsignedLong(data.getInt(4)) != bytes.length - 8L) {
            throw ImageFileInspector.invalid();
        }
        ImageMetadata dimensions = null;
        boolean imageFrame = false;
        for (int offset = 12; offset < bytes.length;) {
            if (bytes.length - offset < 8) {
                throw ImageFileInspector.invalid();
            }
            int start = offset + 8;
            long length = Integer.toUnsignedLong(data.getInt(offset + 4));
            long next = start + length + (length % 2);
            if (next > bytes.length) {
                throw ImageFileInspector.invalid();
            }
            String chunk = new String(bytes, offset, 4, StandardCharsets.US_ASCII);
            switch (chunk) {
                case "VP8 ", "VP8L" -> {
                    ImageMetadata frame = frameDimensions(chunk, data, start, length);
                    dimensions = dimensions == null ? frame : dimensions;
                    imageFrame = true;
                }
                case "VP8X" -> {
                    if (offset != 12 || length != 10) {
                        throw ImageFileInspector.invalid();
                    }
                    dimensions = metadata(1 + uint24(data, start + 4), 1 + uint24(data, start + 7));
                }
                case "ANMF" -> imageFrame |= dimensions != null && length > 24;
                default -> { /* RIFF 允许带填充的扩展元数据块。 */ }
            }
            offset = (int) next;
        }
        if (dimensions == null || !imageFrame) {
            throw ImageFileInspector.invalid();
        }
        return dimensions;
    }

    private static ImageMetadata frameDimensions(String chunk, ByteBuffer data, int start, long length) {
        if (chunk.equals("VP8L")) {
            if (length < 6 || data.get(start) != 0x2f) {
                throw ImageFileInspector.invalid();
            }
            int bits = data.getInt(start + 1);
            if ((bits >>> 29) != 0) {
                throw ImageFileInspector.invalid();
            }
            return metadata((bits & 0x3fff) + 1, ((bits >>> 14) & 0x3fff) + 1);
        }
        if (length <= 10 || (data.get(start) & 1) != 0 || uint24(data, start + 3) != 0x2a019d) {
            throw ImageFileInspector.invalid();
        }
        return metadata(data.getShort(start + 6) & 0x3fff, data.getShort(start + 8) & 0x3fff);
    }

    private static int uint24(ByteBuffer data, int start) {
        return Short.toUnsignedInt(data.getShort(start)) | (Byte.toUnsignedInt(data.get(start + 2)) << 16);
    }

    private static ImageMetadata metadata(int width, int height) {
        return new ImageMetadata("webp", "image/webp", width, height);
    }
}
