package com.studentunion.shared.media;

import java.util.Objects;

/** 服务端读到 EOF 后取得的媒体格式和实际字节数，可直接用于对象元数据。 */
public record InspectedMediaFile(MediaFileFormat format, long sizeBytes) {

    /** 已识别的完整上传至少含有一个字节。 */
    public InspectedMediaFile {
        Objects.requireNonNull(format, "媒体格式不能为空");
        if (sizeBytes <= 0) {
            throw new IllegalArgumentException("上传文件长度必须为正");
        }
    }
}
