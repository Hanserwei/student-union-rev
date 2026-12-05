package com.studentunion.catalog.infrastructure.gallery;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;

import com.studentunion.shared.error.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("会员图集私有文件")
class MemberMediaStorageTests {
    private static final UUID DEMO = UUID.fromString("50000000-0000-0000-0000-000000000003");
    @TempDir Path root;

    @ParameterizedTest
    @ValueSource(strings = {"dev", "seed", "prod", "dev,seed,prod", "dev,seed,test"})
    @DisplayName("只有隔离的开发种子环境才能在缺件时读取演示图")
    void missingDemoImage(String profiles) {
        MemberMediaStorage storage = storage(profiles.split(","));

        assertThatThrownBy(() -> storage.read(DEMO, false, "IMAGE"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("开发种子的固定实拍提供可读取的 PNG 原图与缩略图")
    void readsBundledDemoImage(boolean thumbnail) throws Exception {
        MemberMediaStorage storage = storage("dev", "seed");

        MemberMediaFile file = storage.read(DEMO, thumbnail, "IMAGE");

        assertThat(file.contentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(file.resource().getContentAsByteArray()).startsWith(HexFormat.of().parseHex("89504e470d0a1a0a"));
    }

    @Test
    @DisplayName("开发种子中其他实拍缺件时仍返回不存在")
    void missingOtherImage() {
        MemberMediaStorage storage = storage("dev", "seed");

        assertThatThrownBy(() -> storage.read(UUID.randomUUID(), false, "IMAGE"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("开发种子与测试环境同时激活时按变体交付已有私有文件")
    void selectStoredVariant() throws Exception {
        Path directory = Files.createDirectories(root.resolve(DEMO.toString()));
        Path movie = Files.write(directory.resolve("original.mp4"), new byte[]{1, 2});
        Path thumbnail = Files.write(directory.resolve("thumbnail.png"), new byte[]{3});
        MemberMediaStorage storage = storage("dev", "seed", "test");

        assertThat(storage.read(DEMO, false, "VIDEO").resource().getFile().toPath()).isEqualTo(movie);
        MemberMediaFile preview = storage.read(DEMO, true, "VIDEO");
        assertThat(preview.resource().getFile().toPath()).isEqualTo(thumbnail);
        assertThat(preview.contentType()).isEqualTo(MediaType.IMAGE_PNG);
    }

    private MemberMediaStorage storage(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return new MemberMediaStorage(root, environment);
    }
}
