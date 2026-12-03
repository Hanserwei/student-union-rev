package com.studentunion.catalog.infrastructure.gallery;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;

/** 经过私有目录校验的只读媒体及其受支持的响应类型。 */
public record MemberMediaFile(Resource resource, MediaType contentType) {
}
