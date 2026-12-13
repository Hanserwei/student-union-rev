package com.studentunion.shared.media;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;

import com.studentunion.shared.error.BusinessException;

/** 根据容器签名选择服务端扩展名，文件名和上传方提供的 MIME 不参与判定。 */
final class MediaFileSignature {
    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a");
    private static final byte[] JPEG = HexFormat.of().parseHex("ffd8ff");
    private static final byte[] EBML = HexFormat.of().parseHex("1a45dfa3");
    private static final byte[] WEBM_TYPE = HexFormat.of().parseHex("4282847765626d");
    private static final int WEBM_DOCTYPE_OFFSET_LIMIT = 4096;
    static final int WEBM_HEADER_BYTES = WEBM_DOCTYPE_OFFSET_LIMIT + WEBM_TYPE.length - 1;
    private static final Set<String> MP4_BRANDS = Set.of("isom", "iso2", "iso3", "iso4", "iso5", "iso6",
            "mp41", "mp42", "avc1", "dash", "M4V ", "MSNV");

    private MediaFileSignature() {
    }

    static MediaFileFormat detect(byte[] data, UploadMediaType mediaType) {
        return switch (mediaType) {
            case IMAGE -> image(data);
            case VIDEO -> video(data);
        };
    }

    static UploadMediaType category(byte[] data) {
        if (matches(data, 0, EBML) || ascii(data, 4, "ftyp"))
            return UploadMediaType.VIDEO;
        // 非视频也必须先通过图片签名，不能将任意二进制降级为图片。
        image(data);
        return UploadMediaType.IMAGE;
    }

    private static MediaFileFormat image(byte[] data) {
        if (matches(data, 0, JPEG))
            return MediaFileFormat.JPEG;
        if (matches(data, 0, PNG))
            return MediaFileFormat.PNG;
        if (ascii(data, 0, "GIF87a") || ascii(data, 0, "GIF89a"))
            return MediaFileFormat.GIF;
        if (ascii(data, 0, "RIFF") && ascii(data, 8, "WEBP"))
            return MediaFileFormat.WEBP;
        throw new BusinessException("文件缺少受支持的图像格式签名");
    }

    private static MediaFileFormat video(byte[] data) {
        if (data.length >= 16 && ascii(data, 4, "ftyp")
                && MP4_BRANDS.contains(new String(data, 8, 4, StandardCharsets.US_ASCII))) {
            return MediaFileFormat.MP4;
        }
        // EBML 也用于 Matroska，继续核对头部的 DocType 元素以区分 WebM。
        if (matches(data, 0, EBML) && hasWebmDocType(data))
            return MediaFileFormat.WEBM;
        throw new BusinessException("文件缺少受支持的视频容器签名");
    }

    static boolean needsWebmDocType(byte[] prefix, UploadMediaType mediaType) {
        return mediaType == UploadMediaType.VIDEO && matches(prefix, 0, EBML) && !hasWebmDocType(prefix);
    }

    private static boolean hasWebmDocType(byte[] data) {
        for (int i = 4; i < Math.min(WEBM_DOCTYPE_OFFSET_LIMIT, data.length); i++) {
            if (matches(data, i, WEBM_TYPE))
                return true;
        }
        return false;
    }

    private static boolean ascii(byte[] data, int offset, String signature) {
        return matches(data, offset, signature.getBytes(StandardCharsets.US_ASCII));
    }

    private static boolean matches(byte[] data, int offset, byte[] signature) {
        return offset + signature.length <= data.length
                && Arrays.equals(data, offset, offset + signature.length, signature, 0, signature.length);
    }
}
