package com.studentunion.media.domain;

/** 经文件头识别的格式和像素尺寸，只用于生成服务端存储键与处理任务。 */
public record ImageMetadata(String extension, String contentType, int width, int height) {

    /** 避免后续解码器接受空画布或无法合理分配内存的超大位图。 */
    public ImageMetadata {
        if (width <= 0 || height <= 0 || (long) width * height > 64_000_000L) {
            throw ImageFileInspector.invalid();
        }
    }
}
