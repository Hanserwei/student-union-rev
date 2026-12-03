package com.studentunion.media.processing;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("审核预览只保留重编码后的图像")
class PrivatePreviewEncoderTests {
    @Test
    @DisplayName("按最长边缩小并去除输入末尾附加数据")
    void limitsAndReencodes() throws Exception {
        var source = new BufferedImage(3000, 10, BufferedImage.TYPE_INT_RGB);
        var input = new ByteArrayOutputStream();
        ImageIO.write(source, "PNG", input);
        input.write(new byte[] {99, 98, 97, 96});

        byte[] preview = PrivatePreviewEncoder.encode(input.toByteArray());

        assertThat(ImageIO.read(new ByteArrayInputStream(preview)).getWidth()).isEqualTo(1500);
        assertThat(preview).endsWith((byte) 0xAE, (byte) 0x42, (byte) 0x60, (byte) 0x82);
    }

    @Test
    @DisplayName("WebP 原件也输出标准 PNG")
    void webpToPng() throws Exception {
        try (InputStream input = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.webp"))) {
            byte[] preview = PrivatePreviewEncoder.encode(input.readAllBytes());
            assertThat(preview).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
        }
    }
}
