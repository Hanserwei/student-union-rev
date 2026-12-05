package com.studentunion.catalog.infrastructure.gallery;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.media.InspectedMediaFile;
import com.studentunion.shared.media.MediaUploadInspector;
import com.studentunion.shared.media.UploadMediaType;

/** 只将完整且大小合规的文件原子移动至会员可读取的变体路径。 */
final class GalleryUploadWriter {
    private GalleryUploadWriter() {}

    static void write(Path directory, String variant, String mediaType, InputStream input, long limit)
            throws IOException {
        UploadMediaType type = switch (mediaType) {
            case "IMAGE" -> UploadMediaType.IMAGE;
            case "VIDEO" -> UploadMediaType.VIDEO;
            default -> throw new BusinessException("实拍类型仅支持 IMAGE 或 VIDEO");
        };
        Path temporary = Files.createTempFile(directory, ".upload-", ".tmp");
        try {
            InspectedMediaFile file;
            try (OutputStream output = Files.newOutputStream(temporary, LinkOption.NOFOLLOW_LINKS)) {
                file = MediaUploadInspector.copyTo(input, output, type, limit);
            }
            Path target = directory.resolve(variant + "." + file.format().extension());
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
