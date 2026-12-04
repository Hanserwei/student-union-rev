package com.studentunion.identity.application.avatar;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HexFormat;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ErrorCode;

/** 只将 JPEG、PNG 的像素转为公开头像；原文件、文件名、元数据和附加内容均不入库。 */
public final class AvatarImageEncoder {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final long MAX_PIXELS = 16_000_000L;
    private static final int MAX_SOURCE_EDGE = 8192;
    private static final int MAX_EDGE = 256;
    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a");

    private AvatarImageEncoder() {}

    /**
     * 最多读取 5 MiB 加一字节，校验像素数后有界解码并保留原宽高比。
     * @param input 调用方负责关闭的原始上传流
     * @param declaredType 浏览器声明的媒体类型，缺失时仍要求实际格式受支持
     * @return 无原图元数据的 PNG，宽高均不超过 256 像素
     */
    public static byte[] encode(InputStream input, @Nullable String declaredType) throws IOException {
        byte[] bytes = input.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new ContentTooLargeException("头像文件不能超过 5 MiB");
        }
        String type = detect(bytes);
        if (declaredType != null && !declaredType.isBlank()
                && !declaredType.equalsIgnoreCase("application/octet-stream") && !declaredType.equalsIgnoreCase(type)) {
            throw invalid();
        }
        BufferedImage pixels = decode(bytes, type);
        return png(type.equals("image/jpeg") ? JpegAvatarOrientation.apply(bytes, pixels) : pixels);
    }

    private static String detect(byte[] bytes) {
        if (bytes.length >= PNG.length && Arrays.equals(bytes, 0, PNG.length, PNG, 0, PNG.length)) {
            return "image/png";
        }
        if (bytes.length >= 3 && bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xd8 && bytes[2] == (byte) 0xff) {
            return "image/jpeg";
        }
        throw invalid();
    }

    private static BufferedImage decode(byte[] bytes, String type) {
        ImageReader reader = ImageIO.getImageReadersByMIMEType(type).next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            int longest = Math.max(width, height);
            if (width <= 0 || height <= 0 || longest > MAX_SOURCE_EDGE || (long) width * height > MAX_PIXELS) {
                throw invalid();
            }
            // 先限制解码器的采样缓冲，再按原始宽高比缩放；极长窄图也受单边上限保护。
            ImageReadParam parameters = reader.getDefaultReadParam();
            int sample = Math.max(1, longest / MAX_EDGE);
            parameters.setSourceSubsampling(sample, sample, 0, 0);
            BufferedImage pixels = reader.read(0, parameters);
            double scale = Math.min(1, (double) MAX_EDGE / longest);
            var clean = new BufferedImage(Math.max(1, (int) Math.round(width * scale)),
                    Math.max(1, (int) Math.round(height * scale)), BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = clean.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.drawImage(pixels, 0, 0, clean.getWidth(), clean.getHeight(), null);
            } finally {
                graphics.dispose();
            }
            return clean;
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException invalidImage) {
            throw invalid();
        } finally {
            reader.dispose();
        }
    }

    private static byte[] png(BufferedImage clean) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var output = new MemoryCacheImageOutputStream(buffer)) {
            if (!ImageIO.write(clean, "PNG", output)) {
                throw new IOException("缺少 PNG 编码器");
            }
        }
        return buffer.toByteArray();
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.VALIDATION_FAILED,
                "请选择有效的 JPEG 或 PNG 头像，像素总数不超过 1600 万且单边不超过 8192 像素");
    }
}
