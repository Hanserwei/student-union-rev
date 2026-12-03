package com.studentunion.media.domain;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("审核凭证图片内容识别")
class ImageFileInspectorTests {

    @ParameterizedTest
    @CsvSource({"jpg,image/jpeg", "png,image/png", "webp,image/webp"})
    @DisplayName("真实图片按魔数被识别并读取准确尺寸")
    void recognizesFormats(String suffix, String mime) throws Exception {
        try (InputStream stream = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid." + suffix))) {
            byte[] data = ImageFileInspector.read(stream, 4096);

            assertThat(ImageFileInspector.inspect(data, "sample." + suffix, mime))
                    .isEqualTo(new ImageMetadata(suffix, mime, 2, 1));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ordinary text", "<html></html>", "<script></script>"})
    @DisplayName("文本类内容即使声明为 JPEG 仍被拒绝")
    void rejectsFalseJpeg(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> ImageFileInspector.inspect(data, "photo.jpg", "image/jpeg"))
                .isInstanceOf(BusinessException.class);
    }

    @ParameterizedTest
    @CsvSource({"fake.jpg,image/png", "valid.png,text/html"})
    @DisplayName("实际格式与声明 MIME 或扩展名不一致时拒绝")
    void rejectsMismatch(String name, String mime) throws Exception {
        try (InputStream stream = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            byte[] data = stream.readAllBytes();
            assertThatThrownBy(() -> ImageFileInspector.inspect(data, name, mime)).isInstanceOf(BusinessException.class);
        }
    }

    @Test
    @DisplayName("单文件实际内容超过限制时立即拒绝")
    void rejectsOversize() {
        assertThatThrownBy(() -> ImageFileInspector.read(new ByteArrayInputStream(new byte[65]), 64))
                .isInstanceOf(BusinessException.class);
    }
}
