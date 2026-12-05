package com.studentunion.catalog.infrastructure.gallery;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;

/**
 * 经过私有目录校验的只读媒体及其受支持的响应类型。
 *
 * @param resource 通过访问检查后可由 MVC 流式返回的原件或缩略图资源
 * @param contentType 根据实际文件格式确定的 HTTP 响应媒体类型
 */
public record MemberMediaFile(Resource resource, MediaType contentType) {
}
