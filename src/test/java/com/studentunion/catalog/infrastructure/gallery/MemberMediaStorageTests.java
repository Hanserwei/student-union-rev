package com.studentunion.catalog.infrastructure.gallery;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;

import com.studentunion.shared.error.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("会员图集私有文件")
class MemberMediaStorageTests {
    @TempDir Path root;

    @Test
    @DisplayName("生产环境缺失文件时不允许展示种子回退图")
    void noProductionFallback() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod", "dev", "seed");
        MemberMediaStorage storage = new MemberMediaStorage(root, env);
        UUID demo = UUID.fromString("50000000-0000-0000-0000-000000000003");

        assertThatThrownBy(() -> storage.read(demo, false, "IMAGE"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("同一文件号按变体选择视频原件或缩略图")
    void selectStoredVariant() throws Exception {
        UUID id = UUID.randomUUID();
        Path directory = Files.createDirectories(root.resolve(id.toString()));
        Path movie = Files.write(directory.resolve("original.mp4"), new byte[]{1, 2});
        Files.write(directory.resolve("thumbnail.png"), new byte[]{3});
        MemberMediaStorage storage = new MemberMediaStorage(root, new MockEnvironment());

        assertThat(storage.read(id, false, "VIDEO").resource().getFile().toPath()).isEqualTo(movie);
        assertThat(storage.read(id, true, "VIDEO").contentType()).isEqualTo(MediaType.IMAGE_PNG);
    }
}
