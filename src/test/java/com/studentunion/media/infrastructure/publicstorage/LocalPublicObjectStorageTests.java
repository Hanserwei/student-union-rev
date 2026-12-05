package com.studentunion.media.infrastructure.publicstorage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.Resource;
import org.springframework.util.unit.DataSize;

import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.media.application.publicmedia.PublicStorageProperties;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("独立本地公开存储")
class LocalPublicObjectStorageTests {
    private static final String KEY = "listing-public/2026/12/f842df74-b00c-4fc5-ad54-0f7b55fdc4b0.png";
    @TempDir Path temp;
    private Path root;
    private LocalPublicObjectStorage storage;

    @BeforeEach
    void setUp() {
        root = temp.resolve("public");
        storage = storage(root, null);
    }

    @Test
    @DisplayName("同源回执指向完整的已发布对象")
    void servesManagedPath() throws IOException {
        StoredPublicObject result = storage.put(upload(new byte[]{1, 2, 3}, 3));

        assertThat(result).isEqualTo(new StoredPublicObject(KEY, PublicMediaUrl.LOCAL_PATH_PREFIX + KEY));
        assertThat(storage.read(KEY).getContentAsByteArray()).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("补偿删除可重试，读取和清理缺失对象不会创建新目录")
    void deletesIdempotently() {
        storage.put(upload(new byte[]{1}, 1));

        storage.delete(KEY);
        storage.delete(KEY);
        assertThatThrownBy(() -> storage.read(KEY)).isInstanceOf(ResourceNotFoundException.class);

        String absent = KEY.replace("/12/", "/11/");
        storage.delete(absent);
        assertThatThrownBy(() -> storage.read(absent)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(root.resolve(absent).getParent()).doesNotExist();
    }

    @Test
    @DisplayName("配置 CDN 基址后返回可直接回填的 HTTPS 地址")
    void resolvesConfiguredBase() {
        LocalPublicObjectStorage cdn = storage(root, "https://cdn.example.org/public-media/");

        assertThat(cdn.put(upload(new byte[]{1}, 1)).url()).isEqualTo("https://cdn.example.org/public-media/" + KEY);
    }

    @Test
    @DisplayName("同键冲突保留先完成的对象")
    void neverReplacesExistingKey() throws IOException {
        storage.put(upload(new byte[]{1}, 1));

        assertThatThrownBy(() -> storage.put(upload(new byte[]{2}, 1))).isInstanceOf(ConflictException.class);
        assertThat(storage.read(KEY).getContentAsByteArray()).containsExactly(1);
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 3})
    @DisplayName("流长度与元数据不符时清除临时文件且始终没有正式文件")
    void requiresExactLength(long declared) {
        assertThatThrownBy(() -> storage.put(upload(new byte[]{1, 2}, declared)))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThat(root.resolve(KEY).getParent()).isEmptyDirectory();
    }

    @Test
    @DisplayName("读取或删除路径穿越均不会触及根目录外的文件")
    void rejectsTraversal() {
        assertThatThrownBy(() -> storage.read("../private/stored")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> storage.delete("../private/stored")).isInstanceOf(IllegalArgumentException.class);
        assertThat(root).doesNotExist();
    }

    @Test
    @DisplayName("目录链接指向私有根时，读、写和补偿均不能进入私有源站")
    void rejectsDirectoryLink() throws IOException {
        Path privateRoot = Files.createDirectory(temp.resolve("member"));
        Files.createDirectory(root);
        Files.createSymbolicLink(root.resolve("listing-public"), privateRoot);

        assertThatThrownBy(() -> storage.put(upload(new byte[]{1}, 1))).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> storage.read(KEY)).isInstanceOf(ResourceNotFoundException.class);
        storage.delete(KEY);
        assertThat(privateRoot).isEmptyDirectory();
    }

    @Test
    @DisplayName("已签发读资源在响应时重新打开文件也不能跟随末级链接")
    void rejectsReplacedFile() throws IOException {
        storage.put(upload(new byte[]{1}, 1));
        Resource resource = storage.read(KEY);
        Path privateFile = Files.write(temp.resolve("private.bin"), new byte[]{2});
        Path file = root.resolve(KEY);
        Files.delete(file);
        Files.createSymbolicLink(file, privateFile);

        assertThatThrownBy(resource::getContentAsByteArray).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> storage.read(KEY)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> storage.delete(KEY)).isInstanceOf(ServiceUnavailableException.class);
        assertThat(Files.readAllBytes(privateFile)).containsExactly(2);
    }

    @Test
    @DisplayName("公开根不能包含私有根或位于任一私有根下")
    void rejectsOverlaps() {
        assertThatThrownBy(() -> storage(temp, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage(temp.resolve("private/child"), null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage(temp.resolve("member/child"), null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("尚未创建的公开根也不能经链接指向私有根")
    void rejectsSymlinkedAncestor() throws IOException {
        Files.createDirectory(temp.resolve("private"));
        Path alias = Files.createSymbolicLink(temp.resolve("alias"), temp.resolve("private"));

        assertThatThrownBy(() -> storage(alias.resolve("new"), null)).isInstanceOf(IllegalArgumentException.class);
    }

    private LocalPublicObjectStorage storage(Path publicRoot, @Nullable String baseUrl) {
        var properties = new PublicStorageProperties("local", baseUrl, DataSize.ofMegabytes(10),
                DataSize.ofMegabytes(50), publicRoot);
        return new LocalPublicObjectStorage(properties, temp.resolve("private"), temp.resolve("member"));
    }

    private static PublicObjectUpload upload(byte[] bytes, long declared) {
        return new PublicObjectUpload(KEY, "image/png", declared, new ByteArrayInputStream(bytes));
    }
}
