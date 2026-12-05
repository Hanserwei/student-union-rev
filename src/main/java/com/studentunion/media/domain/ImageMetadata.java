package com.studentunion.media.domain;

/**
 * 经文件头识别的格式和像素尺寸，只用于生成服务端存储键与处理任务。
 *
 * @param extension 根据真实格式确定的存储扩展名，取 jpg、png 或 webp
 * @param contentType 与已识别图片格式对应的 MIME 类型
 * @param width 原图像素宽度，须大于零，宽高乘积最多 6400 万像素
 * @param height 原图像素高度，须大于零
 */
public record ImageMetadata(
        String extension,
        String contentType,
        int width,
        int height) {

    /** 避免后续解码器接受空画布或无法合理分配内存的超大位图。 */
    public ImageMetadata {
        if (width <= 0 || height <= 0 || (long) width * height > 64_000_000L) {
            throw ImageFileInspector.invalid();
        }
    }
}
