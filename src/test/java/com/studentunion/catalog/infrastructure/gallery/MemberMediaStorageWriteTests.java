package com.studentunion.catalog.infrastructure.gallery;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ServiceUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("会员私有实拍写入、读回和安全清理")
class MemberMediaStorageWriteTests {
    @TempDir Path directory;
    private final UUID id = UUID.randomUUID();
    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a");

    @ParameterizedTest
    @CsvSource({"IMAGE,ffd8ff,jpg", "IMAGE,89504e470d0a1a0a,png", "IMAGE,474946383961,gif",
            "IMAGE,524946460000000057454250,webp", "VIDEO,000000106674797069736f6d00000000,mp4",
            "VIDEO,1a45dfa3874282847765626d,webm"})
    @DisplayName("六种受支持的原件按签名选择扩展名并能逐字读回")
    void storesKnownSignature(String type, String hex, String extension) throws Exception {
        MemberMediaStorage storage = storage();
        byte[] original = HexFormat.of().parseHex(hex);

        storage.write(id, type, original, PNG);

        assertThat(storage.read(id, false, type).resource().getContentAsByteArray()).isEqualTo(original);
        assertThat(storage.read(id, true, type).resource().getContentAsByteArray()).isEqualTo(PNG);
        assertThat(directory.resolve(id.toString()).resolve("original." + extension)).isRegularFile();
    }

    @Test
    @DisplayName("假冒图片的文本即使声明 IMAGE 也不会落盘")
    void rejectSpoof() {
        assertThatThrownBy(() -> storage().write(id, "IMAGE", new byte[]{60, 33, 68}, null))
                .isInstanceOf(BusinessException.class);
        assertThat(directory.resolve(id.toString())).doesNotExist();
    }

    @Test
    @DisplayName("带穿越段的媒体类型无法参与路径拼接")
    void rejectTraversal() {
        assertThatThrownBy(() -> storage().write(id, "../image", PNG, null)).isInstanceOf(BusinessException.class);
        assertThat(directory.resolve(id.toString())).doesNotExist();
    }

    @Test
    @DisplayName("根目录为软链接时不得在链接目标创建文件")
    void rejectSymlinkedRoot() throws Exception {
        Path external = Files.createDirectory(directory.resolve("external"));
        Path root = Files.createSymbolicLink(directory.resolve("gallery"), external);
        MemberMediaStorage storage = new MemberMediaStorage(root, new MockEnvironment());

        assertThatThrownBy(() -> storage.write(id, "IMAGE", PNG, null)).isInstanceOf(ServiceUnavailableException.class);
        assertThat(external).isEmptyDirectory();
    }

    @Test
    @DisplayName("按配置拒绝超限图片且不遗留临时文件")
    void rejectOversize() {
        MockEnvironment env = new MockEnvironment().withProperty("app.catalog.member-image-limit", "2B");
        MemberMediaStorage storage = new MemberMediaStorage(directory, env);

        assertThatThrownBy(() -> storage.write(id, "IMAGE", PNG, null)).isInstanceOf(ContentTooLargeException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("安全删除原件缩略图且支持重复执行")
    void deleteAllVariants() {
        MemberMediaStorage storage = storage();
        storage.write(id, "IMAGE", PNG, PNG);

        storage.deleteQuietly(id);
        storage.deleteQuietly(id);

        assertThat(directory).isEmptyDirectory();
    }

    private MemberMediaStorage storage() {
        return new MemberMediaStorage(directory, new MockEnvironment());
    }
}
