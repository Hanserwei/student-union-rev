package com.studentunion.media.domain;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 先有界读取，再检查魔数及图像尺寸。客户端声明只用于发现矛盾，不能证明格式合法。 */
public final class ImageFileInspector {

    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a");

    private ImageFileInspector() {
    }

    /** 从流中最多多读一字节判断越界，避免依赖客户端提供的长度分配内存。 */
    public static byte[] read(InputStream stream, int maxBytes) throws IOException {
        byte[] bytes = stream.readNBytes(Math.addExact(maxBytes, 1));
        if (bytes.length > maxBytes) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "凭证图片超过单文件大小限制");
        }
        return bytes;
    }

    /** 验证实际格式和客户端提供的扩展名、具体 MIME 声明。无法识别或声明不一致时返回业务错误。 */
    public static ImageMetadata inspect(byte[] data, @Nullable String filename, @Nullable String contentType) {
        ImageMetadata metadata = detect(data);
        String mime = contentType == null ? "" : contentType.strip().toLowerCase(Locale.ROOT);
        if (!mime.isEmpty() && !mime.equals("application/octet-stream") && !mime.equals(metadata.contentType())) {
            throw invalid();
        }
        if (filename != null && filename.contains(".")) {
            String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            boolean jpegAlias = extension.equals("jpeg") && metadata.extension().equals("jpg");
            if (!jpegAlias && !extension.equals(metadata.extension())) {
                throw invalid();
            }
        }
        return metadata;
    }

    private static ImageMetadata detect(byte[] data) {
        if (data.length > PNG.length && Arrays.equals(data, 0, PNG.length, PNG, 0, PNG.length)) {
            return rasterHeader(data, "png", "image/png");
        }
        if (data.length >= 3 && data[0] == (byte) 0xff && data[1] == (byte) 0xd8 && data[2] == (byte) 0xff) {
            return rasterHeader(data, "jpg", "image/jpeg");
        }
        if (data.length >= 12 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return WebpHeader.inspect(data);
        }
        throw invalid();
    }

    private static ImageMetadata rasterHeader(byte[] data, String extension, String mime) {
        ImageReader reader = ImageIO.getImageReadersByMIMEType(mime).next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            reader.setInput(input, true, true);
            return new ImageMetadata(extension, mime, reader.getWidth(0), reader.getHeight(0));
        } catch (IOException | IndexOutOfBoundsException exception) {
            throw invalid();
        } finally {
            reader.dispose();
        }
    }

    static BusinessException invalid() {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, "请选择有效的 JPEG、PNG 或 WebP 图片");
    }
}
