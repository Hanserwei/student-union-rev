package com.studentunion.shared.media;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HexFormat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("公开媒体与会员实拍共用的签名和大小规则")
class MediaUploadInspectorTests {
    @ParameterizedTest
    @CsvSource({"IMAGE,ffd8ff,jpg,image/jpeg", "IMAGE,89504e470d0a1a0a,png,image/png",
            "IMAGE,474946383761,gif,image/gif", "IMAGE,474946383961,gif,image/gif",
            "IMAGE,524946460000000057454250,webp,image/webp",
            "VIDEO,000000106674797069736f6d00000000,mp4,video/mp4", "VIDEO,1a45dfa3874282847765626d,webm,video/webm"})
    @DisplayName("在大小上限处完整交付文件，规范扩展名和 MIME 来自容器头")
    void identifiesFormatAndMeasuresActualBytes(UploadMediaType type, String hex, String extension, String mime)
            throws Exception {
        byte[] bytes = HexFormat.of().parseHex(hex);
        var output = new ByteArrayOutputStream();

        InspectedMediaFile file = MediaUploadInspector.copyTo(new ByteArrayInputStream(bytes), output, type, bytes.length);

        assertThat(file.format().contentType()).isEqualTo(mime);
        assertThat(file.format().extension()).isEqualTo(extension);
        assertThat(file.sizeBytes()).isEqualTo(bytes.length);
        assertThat(output.toByteArray()).containsExactly(bytes);
    }

    @ParameterizedTest
    @CsvSource({"VIDEO,89504e470d0a1a0a", "IMAGE,000000106674797069736f6d00000000", "IMAGE,3c7376672f3e",
            "VIDEO,1a45dfa34282886d6174726f736b61"})
    @DisplayName("声明类型不符、SVG 文本和 Matroska 容器均被拒绝")
    void rejectsIncompatibleSignature(UploadMediaType type, String hex) {
        var input = new ByteArrayInputStream(HexFormat.of().parseHex(hex));

        assertThatThrownBy(() -> MediaUploadInspector.copyTo(input, OutputStream.nullOutputStream(), type, 8192))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("遇到首个越界字节即停止读取长视频流")
    void stopsAtFirstExcessByte() {
        byte[] padded = Arrays.copyOf(HexFormat.of().parseHex("000000106674797069736f6d00000000"), 100_000);
        var input = new ByteArrayInputStream(padded);
        int limit = 42_000;

        assertThatThrownBy(() -> MediaUploadInspector.copyTo(input, OutputStream.nullOutputStream(),
                UploadMediaType.VIDEO, limit)).isInstanceOf(ContentTooLargeException.class);

        assertThat(input.available()).isEqualTo(padded.length - limit - 1);
    }
}
