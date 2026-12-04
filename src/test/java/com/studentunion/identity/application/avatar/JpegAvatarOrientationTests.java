package com.studentunion.identity.application.avatar;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HexFormat;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("公开头像的 JPEG 拍摄方向")
class JpegAvatarOrientationTests {
    @ParameterizedTest
    @CsvSource({"1,64,32,8,8", "2,64,32,56,8", "3,64,32,56,24", "4,64,32,8,24",
                "5,32,64,8,8", "6,32,64,24,8", "7,32,64,24,56", "8,32,64,8,56"})
    @DisplayName("剥离 JPEG 元数据后，白色角标仍位于拍摄方向指定的位置")
    void appliesExifToPixels(int orientation, int width, int height, int whiteX, int whiteY) throws IOException {
        byte[] jpeg = withOrientation(orientation);

        byte[] result = AvatarImageEncoder.encode(new ByteArrayInputStream(jpeg), "image/jpeg");

        BufferedImage avatar = ImageIO.read(new ByteArrayInputStream(result));
        assertThat(avatar.getWidth()).isEqualTo(width);
        assertThat(avatar.getHeight()).isEqualTo(height);
        assertThat(new Color(avatar.getRGB(whiteX, whiteY)).getRed()).isGreaterThan(240);
    }

    private static byte[] withOrientation(int orientation) throws IOException {
        var pixels = new BufferedImage(64, 32, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = pixels.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 16, 16);
        } finally {
            graphics.dispose();
        }
        var raw = new ByteArrayOutputStream();
        ImageIO.write(pixels, "jpeg", raw);
        byte[] jpg = raw.toByteArray();

        // EXIF 主目录仅有一个方向字段。交替生成大小端样本，并保留 JPEG 的前置 JFIF 段。
        boolean littleEndian = orientation % 2 == 0;
        ByteBuffer tiff = ByteBuffer.allocate(26).order(littleEndian ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        tiff.putShort(littleEndian ? (short) 0x4949 : (short) 0x4d4d).putShort((short) 42).putInt(8);
        tiff.putShort((short) 1).putShort((short) 274).putShort((short) 3).putInt(1).putShort((short) orientation);
        int afterJfif = 4 + Short.toUnsignedInt(ByteBuffer.wrap(jpg).getShort(4));
        var image = new ByteArrayOutputStream();
        image.write(jpg, 0, afterJfif);
        image.write(HexFormat.of().parseHex("ffe10022457869660000"));
        image.write(tiff.array());
        image.write(jpg, afterJfif, jpg.length - afterJfif);
        return image.toByteArray();
    }
}
