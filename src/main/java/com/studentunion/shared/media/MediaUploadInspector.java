package com.studentunion.shared.media;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;

/** 有界探测真实容器签名，并在固定内存内流式核验整份内容。 */
public final class MediaUploadInspector {
    private static final int SIGNATURE_BYTES = 64;
    private static final int COPY_BUFFER_BYTES = 16 * 1024;

    private MediaUploadInspector() {}

    /**
     * 在不消耗调用方流位置的前提下区分图片与视频，完整签名和大小仍须由 copyTo 核验。
     * @throws IOException 无法读取文件头或复位
     */
    public static UploadMediaType detectType(BufferedInputStream input) throws IOException {
        input.mark(SIGNATURE_BYTES);
        byte[] prefix = input.readNBytes(SIGNATURE_BYTES);
        input.reset();
        return MediaFileSignature.category(prefix);
    }

    /**
     * 边核验边复制到调用方提供的暂存目标，成功后返回识别格式和实测长度。两条流均由调用方关闭。
     * @throws BusinessException 签名未知或与声明类型不符
     * @throws ContentTooLargeException 读取到超过上限的第一个字节
     * @throws IllegalArgumentException 容量上限为负数
     * @throws IOException 输入或暂存目标不可用
     */
    public static InspectedMediaFile copyTo(InputStream input, OutputStream output, UploadMediaType mediaType,
            long limit)
            throws IOException {
        if (limit < 0) {
            throw new IllegalArgumentException("上传字节上限不能为负数");
        }
        byte[] prefix = readSignature(input, mediaType, limit);
        MediaFileFormat format = MediaFileSignature.detect(prefix, mediaType);
        output.write(prefix);
        long remainingBytes = copyRemaining(input, output, limit - prefix.length);
        return new InspectedMediaFile(format, prefix.length + remainingBytes);
    }

    /** WebM 的 DocType 可以晚于首 64 字节，因此只对 EBML 容器继续读取有界文件头。 */
    private static byte[] readSignature(InputStream input, UploadMediaType mediaType, long limit) throws IOException {
        byte[] prefix = input.readNBytes(nextReadSize(limit, SIGNATURE_BYTES));
        requireWithin(prefix.length, limit);
        if (prefix.length == SIGNATURE_BYTES && MediaFileSignature.needsWebmDocType(prefix, mediaType)) {
            int remainingHeader = MediaFileSignature.WEBM_HEADER_BYTES - prefix.length;
            byte[] tail = input.readNBytes(nextReadSize(limit - prefix.length, remainingHeader));
            requireWithin(tail.length, limit - prefix.length);
            byte[] header = Arrays.copyOf(prefix, prefix.length + tail.length);
            System.arraycopy(tail, 0, header, prefix.length, tail.length);
            return header;
        }
        return prefix;
    }

    /** 读取第一个越界字节即拒绝提交；恰好等于上限的文件仍可在 EOF 正常完成。 */
    private static long copyRemaining(InputStream input, OutputStream output, long remaining) throws IOException {
        long initial = remaining;
        byte[] buffer = new byte[COPY_BUFFER_BYTES];
        int read;
        while ((read = input.read(buffer, 0, nextReadSize(remaining, buffer.length))) != -1) {
            requireWithin(read, remaining);
            output.write(buffer, 0, read);
            remaining -= read;
        }
        return initial - remaining;
    }

    private static int nextReadSize(long remaining, int capacity) {
        return remaining >= capacity ? capacity : (int) remaining + 1;
    }

    private static void requireWithin(int count, long remaining) {
        if (count > remaining) {
            throw new ContentTooLargeException("媒体文件超过允许的体积");
        }
    }
}
