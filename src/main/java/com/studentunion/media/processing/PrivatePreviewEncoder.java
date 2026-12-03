package com.studentunion.media.processing;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** 读取首帧像素重新生成有界 PNG，舍弃上传文件的元数据、扩展块及尾部内容。 */
final class PrivatePreviewEncoder {
    static final int MAX_PREVIEW_BYTES = 20 * 1024 * 1024;
    private static final int MAX_EDGE = 2048;

    private PrivatePreviewEncoder() {}

    static byte[] encode(byte[] source) throws IOException {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(source))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("无法解码审核凭证");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > 64_000_000L) {
                    throw new IOException("图片尺寸超出处理范围");
                }
                int step = Math.ceilDiv(Math.max(width, height), MAX_EDGE);
                ImageReadParam parameters = reader.getDefaultReadParam();
                parameters.setSourceSubsampling(step, step, 0, 0);
                return toPng(reader.read(0, parameters));
            } finally {
                reader.dispose();
            }
        }
    }

    private static byte[] toPng(BufferedImage pixels) throws IOException {
        // 统一位深与颜色模型，避免由原文件色彩配置或元数据进入面向审核员的响应。
        var clean = new BufferedImage(pixels.getWidth(), pixels.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var graphics = clean.createGraphics();
        try {
            graphics.drawImage(pixels, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        var buffer = new ByteArrayOutputStream();
        try (var output = new MemoryCacheImageOutputStream(buffer)) {
            if (!ImageIO.write(clean, "PNG", output)) {
                throw new IOException("缺少 PNG 编码器");
            }
        }
        if (buffer.size() > MAX_PREVIEW_BYTES) {
            throw new IOException("审核预览编码失败");
        }
        return buffer.toByteArray();
    }
}
