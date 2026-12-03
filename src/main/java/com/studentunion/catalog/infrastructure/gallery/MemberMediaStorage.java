package com.studentunion.catalog.infrastructure.gallery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import com.studentunion.shared.error.ResourceNotFoundException;

/** 私有源站只接受服务端生成的 UUID、固定变体和媒体扩展名。文件缺失时保持关闭。 */
@Component
public final class MemberMediaStorage {
    private static final List<String> IMAGE_EXTENSIONS = List.of("jpg", "png", "webp", "gif");
    private static final List<String> VIDEO_EXTENSIONS = List.of("mp4", "webm");
    private static final UUID DEMO_IMAGE = UUID.fromString("50000000-0000-0000-0000-000000000003");

    private final Path root;
    private final boolean demo;

    MemberMediaStorage(@Value("${app.catalog.member-media-root:./var/private/member-gallery}") Path root,
            Environment environment) {
        this.root = root.toAbsolutePath().normalize();
        demo = environment.acceptsProfiles(Profiles.of("dev & seed & !prod"));
    }

    /**
     * 原图及缩略图存放在不同文件。服务账户拥有此目录，上游仅放置已核验的素材。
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
