package com.studentunion.shared.error;

/** 私有文件超过该媒体类型允许的上传容量，对应 HTTP 413。 */
public final class ContentTooLargeException extends DomainException {
    /** 使用可公开的大小限制说明，避免暴露私有文件名称和存储位置。 */
    public ContentTooLargeException(String detail) {
        super(ErrorCode.CONTENT_TOO_LARGE, detail);
    }
}
