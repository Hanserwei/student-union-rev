package com.studentunion.catalog.infrastructure.gallery;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
        if (imageLimit < 0 || videoLimit < 0) {
            throw new IllegalArgumentException("实拍上传上限不能为负数");
        }
        demo = environment.acceptsProfiles(Profiles.of("dev & seed & !prod & !test"));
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
        // 隔离开发种子的固定素材随应用打包，供演示账号走同一套文件授权流程。
        if (demo && DEMO_IMAGE.equals(mediaId) && !video) {
            return new MemberMediaFile(new ClassPathResource("db/seed-assets/member-sample.png"), MediaType.IMAGE_PNG);
        }
        throw new ResourceNotFoundException("实拍文件尚不可用");
    }

    /**
     * 以全新服务端标识发布原件和可选缩略图。调用方负责关闭输入流；任一变体失败时清理整个新目录。
     * @throws ContentTooLargeException 原件或缩略图超过对应的尺寸上限
     * @throws ServiceUnavailableException 私有目录不可用或文件系统不支持原子移动
     */
    public void write(UUID mediaId, String mediaType, InputStream original, @Nullable InputStream thumbnail) {
        long originalLimit = "VIDEO".equals(mediaType) ? videoLimit : imageLimit;
        Path directory = directory(mediaId);
        try {
            ensureDirectory(root);
            Files.createDirectory(directory);
            try {
                GalleryUploadWriter.write(directory, "original", mediaType, original, originalLimit);
                if (thumbnail != null) {
                    GalleryUploadWriter.write(directory, "thumbnail", "IMAGE", thumbnail, imageLimit);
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

    /** 已知长度的导入文件在预检阶段也要尊重私有目录的部署限额。 */
    public void checkSize(String mediaType, long size) {
        if (size > ("VIDEO".equals(mediaType) ? videoLimit : imageLimit)) {
            throw new ContentTooLargeException("会员实拍超过配置上限");
        }
    }

    /** 只为本事务实际创建的全新目录登记补偿，历史暂存原件在认领回滚时仍然可用。 */
    public void writeTransactional(UUID id, String mediaType, InputStream original, @Nullable InputStream thumbnail) {
        if (!TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("写入实拍需要事务");
        write(id, mediaType, original, thumbnail);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK)
                    deleteQuietly(id);
            }
        });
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
        Path parent = directory.getParent();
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

    /** 仅在调用方的数据库事务成功提交后解除私有文件的占用，回滚时文件仍归原档案。 */
    public void deleteAfterCommit(List<UUID> mediaIds) {
        List<UUID> removed = List.copyOf(mediaIds);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                removed.forEach(MemberMediaStorage.this::deleteQuietly);
            }
        });
    }

    /** 仅删除服务端分配的 UUID 子目录。清理失败保留运维记录，避免提交成功后向客户端误报回滚。 */
    public boolean deleteQuietly(UUID mediaId) {
        Path directory = directory(mediaId);
        try {
            if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS))
                return true;
            if (!directory.equals(directory.toRealPath()))
                return false;
            try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
                for (Path child : children) {
                    Files.delete(child);
                }
            }
            Files.delete(directory);
            return true;
        } catch (IOException unavailable) {
            log.error("会员实拍 {} 的私有目录待清理", mediaId, unavailable);
            return false;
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
