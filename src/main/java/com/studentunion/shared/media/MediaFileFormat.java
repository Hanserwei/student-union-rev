package com.studentunion.shared.media;

/** 服务端认可的媒体容器，扩展名和响应 Content-Type 始终取自同一个已识别格式。 */
public enum MediaFileFormat {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp"),
    GIF("gif", "image/gif"),
    MP4("mp4", "video/mp4"),
    WEBM("webm", "video/webm");

    private final String extension;
    private final String contentType;

    MediaFileFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    /** 返回对象键使用的小写规范扩展名。 */
    public String extension() {
        return extension;
    }

    /** 返回与已核验容器对应的标准 MIME 类型。 */
    public String contentType() {
        return contentType;
    }

    /**
     * 从服务端生成的对象键扩展名恢复已核验格式。
     * @throws IllegalArgumentException 扩展名不在媒体白名单
     */
    public static MediaFileFormat fromExtension(String extension) {
        for (MediaFileFormat format : values()) {
            if (format.extension.equals(extension)) {
                return format;
            }
        }
        throw new IllegalArgumentException("不支持的媒体扩展名");
    }
}
