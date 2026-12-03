package com.studentunion.catalog.infrastructure.gallery;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;

/** 私有源站只接受服务端生成的 UUID、固定变体和媒体扩展名。文件缺失时保持关闭。 */
@Component
public final class MemberMediaStorage {
    private static final List<String> IMAGE_EXTENSIONS = List.of("jpg", "png", "webp", "gif");
    private static final List<String> VIDEO_EXTENSIONS = List.of("mp4", "webm");
    private static final UUID DEMO_IMAGE = UUID.fromString("50000000-0000-0000-0000-000000000003");

    private static final Logger log = LoggerFactory.getLogger(MemberMediaStorage.class);
    private final long imageLimit;
    private final long videoLimit;
    private final Path root;
    private final boolean demo;

    MemberMediaStorage(@Value("${app.catalog.member-media-root:./var/private/member-gallery}") Path root,
            Environment environment) {
        this.root = root.toAbsolutePath().normalize();
        imageLimit = DataSize.parse(environment.getProperty("app.catalog.member-image-limit", "10MB")).toBytes();
        videoLimit = DataSize.parse(environment.getProperty("app.catalog.member-video-limit", "50MB")).toBytes();
        demo = environment.acceptsProfiles(Profiles.of("dev & seed & !prod"));
    }

    /**
     * 原图及缩略图存放在不同文件。服务账户拥有此目录，每个交付端点先核对访问未发布或已发布资料的对应权限。
     * @throws ResourceNotFoundException 文件尚未配置、经过软链接，或变体无效
     */
    public MemberMediaFile read(UUID mediaId, boolean thumbnail, String mediaType) {
        boolean video = !thumbnail && "VIDEO".equals(mediaType);
        String variant = thumbnail ? "thumbnail" : "original";
        for (String extension : video ? VIDEO_EXTENSIONS : IMAGE_EXTENSIONS) {
            Path candidate = root.resolve(mediaId.toString()).resolve(variant + "." + extension);
            if (isPrivateFile(candidate)) {
                String subtype = "jpg".equals(extension) ? "jpeg" : extension;
                return new MemberMediaFile(new FileSystemResource(candidate),
                        new MediaType(video ? "video" : "image", subtype));
            }
        }
        // 仅隔离开发种子的固定素材允许使用内置占位图；生产缺少私有文件时绝不回退到旧公网 URL。
        if (demo && DEMO_IMAGE.equals(mediaId) && !video) {
            return new MemberMediaFile(new ClassPathResource("db/seed-assets/member-sample.png"), MediaType.IMAGE_PNG);
        }
        throw new ResourceNotFoundException("实拍文件尚不可用");
    }

    /**
     * 以全新服务端标识发布原件和可选缩略图，避免并发上传覆盖其他事务持有的文件。
     * @throws ContentTooLargeException 原件或缩略图超过对应的尺寸上限
     * @throws ServiceUnavailableException 私有目录不可用或文件系统不支持原子移动
     */
    public void write(UUID mediaId, String mediaType, byte[] originalBytes, byte @Nullable [] thumbnailBytes) {
        requireSize(originalBytes.length, "VIDEO".equals(mediaType) ? videoLimit : imageLimit);
        String original = GalleryFileFormat.extension(originalBytes, mediaType);
        @Nullable String thumbnail = null;
        if (thumbnailBytes != null) {
            requireSize(thumbnailBytes.length, imageLimit);
            thumbnail = GalleryFileFormat.extension(thumbnailBytes, "IMAGE");
        }

        Path directory = directory(mediaId);
        try {
            ensureDirectory(root);
            Files.createDirectory(directory);
            try {
                writeAtomic(directory, "original." + original, originalBytes);
                if (thumbnail != null && thumbnailBytes != null) {
                    writeAtomic(directory, "thumbnail." + thumbnail, thumbnailBytes);
                }
            } catch (IOException | RuntimeException partialWrite) {
                deleteQuietly(mediaId);
                throw partialWrite;
            }
        } catch (IOException unavailable) {
            log.error("会员实拍 {} 写入私有目录失败", mediaId, unavailable);
            throw new ServiceUnavailableException("会员实拍存储暂时不可用");
        }
    }

    private static void requireSize(long length, long maximum) {
        if (length > maximum) {
            throw new ContentTooLargeException("实拍或缩略图超过允许的体积");
        }
    }

    private Path directory(UUID id) {
        Path child = root.resolve(id.toString()).normalize();
        if (!child.startsWith(root) || !root.equals(child.getParent())) {
            throw new IllegalArgumentException("文件标识未落入私有目录");
        }
        return child;
    }

    /** 从已验证的父目录开始创建，拒绝路径任一组件的软链接。服务账户独占此目录的写权限。 */
    private static void ensureDirectory(Path directory) throws IOException {
        if (Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS) && directory.equals(directory.toRealPath())) {
            return;
        }
        @Nullable Path parent = directory.getParent();
        if (parent != null) {
            ensureDirectory(parent);
            try {
                Files.createDirectory(directory);
            } catch (FileAlreadyExistsException exists) {
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("私有目录包含非目录路径组件");
                }
            }
        }
    }

    private static void writeAtomic(Path directory, String fileName, byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(directory, ".upload-", ".tmp");
        try {
            Files.write(temporary, bytes, LinkOption.NOFOLLOW_LINKS);
            Files.move(temporary, directory.resolve(fileName), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** 仅删除本事务分配的 UUID 子目录。清理失败保留运维记录，避免提交成功后向客户端误报回滚。 */
    public void deleteQuietly(UUID mediaId) {
        Path directory = directory(mediaId);
        try {
            if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS) || !directory.equals(directory.toRealPath())) {
                return;
            }
            try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
                for (Path child : children) {
                    Files.delete(child);
                }
            }
            Files.delete(directory);
        } catch (IOException unavailable) {
            log.error("会员实拍 {} 的私有目录待清理", mediaId, unavailable);
        }
    }

    private boolean isPrivateFile(Path candidate) {
        if (!Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            return candidate.equals(candidate.toRealPath());
        } catch (IOException unavailable) {
            return false;
        }
    }
}
