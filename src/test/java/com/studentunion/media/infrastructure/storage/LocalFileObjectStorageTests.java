package com.studentunion.media.infrastructure.storage;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import com.studentunion.media.application.MediaProperties;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("私有根目录的访问限制")
class LocalFileObjectStorageTests {

    @TempDir Path temp;

    @Test
    @DisplayName("部署预建的宽松私有目录在写入前被拒绝")
    void requiresOwnerOnlyDirectory() throws Exception {
        Path root = Files.createDirectory(temp.resolve("evidence"));
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwxr-xr-x"));
        var properties = new MediaProperties(root, DataSize.ofMegabytes(1), Duration.ofDays(1), Duration.ofHours(1));
        var storage = new LocalFileObjectStorage(properties);

        assertThatThrownBy(() -> storage.put("2026/12/ea0d557e-7865-40d4-8ad5-4f558c0e80ca.png", new byte[]{1}))
                .isInstanceOf(UncheckedIOException.class);
    }
}
