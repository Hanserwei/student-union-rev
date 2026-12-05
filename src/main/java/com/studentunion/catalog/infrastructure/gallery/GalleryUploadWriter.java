package com.studentunion.catalog.infrastructure.gallery;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

import com.studentunion.shared.error.ContentTooLargeException;

/** 从上传流识别签名，只将完整且大小合规的文件原子移动至可读取的变体路径。 */
final class GalleryUploadWriter {
    private static final int SIGNATURE_BYTES = 64;
    private static final int COPY_BUFFER_BYTES = 16 * 1024;

    private GalleryUploadWriter() {}

    static void write(Path directory, String variant, String mediaType, InputStream input, long limit)
            throws IOException {
        byte[] prefix = readSignature(input, mediaType, limit);
        String extension = GalleryFileFormat.extension(prefix, mediaType);
        Path temporary = Files.createTempFile(directory, ".upload-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary, LinkOption.NOFOLLOW_LINKS)) {
                output.write(prefix);
                copyRemaining(input, output, limit - prefix.length);
            }
            Files.move(temporary, directory.resolve(variant + "." + extension), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** WebM 的 DocType 可以晚于首 64 字节，因此只对 EBML 容器继续读取有界文件头。 */
    private static byte[] readSignature(InputStream input, String mediaType, long limit) throws IOException {
        byte[] prefix = input.readNBytes(nextReadSize(limit, SIGNATURE_BYTES));
        requireWithin(prefix.length, limit);
        if (prefix.length == SIGNATURE_BYTES && GalleryFileFormat.needsWebmDocType(prefix, mediaType)) {
            int remainingHeader = GalleryFileFormat.WEBM_HEADER_BYTES - prefix.length;
            byte[] tail = input.readNBytes(nextReadSize(limit - prefix.length, remainingHeader));
            requireWithin(tail.length, limit - prefix.length);
            byte[] header = Arrays.copyOf(prefix, prefix.length + tail.length);
            System.arraycopy(tail, 0, header, prefix.length, tail.length);
            return header;
        }
        return prefix;
    }

    /** 读取第一个越界字节即拒绝提交；恰好等于上限的文件仍可在 EOF 正常完成。 */
    private static void copyRemaining(InputStream input, OutputStream output, long remaining) throws IOException {
        byte[] buffer = new byte[COPY_BUFFER_BYTES];
        int read;
        while ((read = input.read(buffer, 0, nextReadSize(remaining, buffer.length))) != -1) {
            requireWithin(read, remaining);
            output.write(buffer, 0, read);
            remaining -= read;
        }
    }

    private static int nextReadSize(long remaining, int capacity) {
        return remaining >= capacity ? capacity : (int) remaining + 1;
    }

    private static void requireWithin(int count, long remaining) {
        if (count > remaining) {
            throw new ContentTooLargeException("实拍或缩略图超过允许的体积");
        }
    }
}
