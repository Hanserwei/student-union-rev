package com.studentunion.identity.application.avatar;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("公开头像图片净化")
class AvatarImageEncoderTests {
    @ParameterizedTest
    @CsvSource({"jpg,image/jpeg", "png,image/png"})
    @DisplayName("正常 JPEG 与 PNG 均生成等比例的纯像素 PNG")
    void normalizesImage(String format, String mime) throws IOException {
        byte[] source = image(format, 900, 450);

        byte[] result = AvatarImageEncoder.encode(new ByteArrayInputStream(source), mime);

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(result));
        assertThat(image.getWidth()).isEqualTo(256);
        assertThat(image.getHeight()).isEqualTo(128);
        assertThat(result).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
    }

    @Test
    @DisplayName("上传文件附加的原始内容不会出现在公开图片")
    void dropsOriginalBytes() throws IOException {
        var source = new ByteArrayOutputStream();
        source.write(image("png", 1, 1));
        source.write("private-fixture-marker".getBytes(StandardCharsets.US_ASCII));

        byte[] clean = AvatarImageEncoder.encode(new ByteArrayInputStream(source.toByteArray()), "image/png");

        assertThat(new String(clean, StandardCharsets.ISO_8859_1)).doesNotContain("private-fixture-marker");
    }

    @Test
    @DisplayName("实际格式与上传 MIME 矛盾时拒绝")
    void rejectsMismatchingType() throws IOException {
        var png = new ByteArrayInputStream(image("png", 1, 1));

        assertThatThrownBy(() -> AvatarImageEncoder.encode(png, "image/jpeg"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    @DisplayName("只有 JPEG 文件头而无有效像素时拒绝")
    void requiresPixels() {
        byte[] incomplete = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};

        assertThatThrownBy(() -> AvatarImageEncoder.encode(new ByteArrayInputStream(incomplete), "image/jpeg"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("超过文件字节上限时返回容量错误")
    void rejectsLargeInput() {
        var source = new ByteArrayInputStream(new byte[5 * 1024 * 1024 + 1]);

        assertThatThrownBy(() -> AvatarImageEncoder.encode(source, "image/png"))
                .isInstanceOf(ContentTooLargeException.class);
    }

    @ParameterizedTest
    @CsvSource({"8193,1", "4001,4000"})
    @DisplayName("单边或总像素超过上限时拒绝")
    void rejectsExcessiveDimensions(int width, int height) throws IOException {
        byte[] input = image("png", width, height);

        assertThatThrownBy(() -> AvatarImageEncoder.encode(new ByteArrayInputStream(input), "image/png"))
                .isInstanceOf(BusinessException.class);
    }

    private static byte[] image(String format, int width, int height) throws IOException {
        var source = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(source, format, buffer);
        return buffer.toByteArray();
    }
}
