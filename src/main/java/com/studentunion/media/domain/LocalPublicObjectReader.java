package com.studentunion.media.domain;

import org.springframework.core.io.Resource;

import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;

/** 本站交付只读端口，仅在启用本地公开存储时提供。 */
public interface LocalPublicObjectReader {

    /**
     * 返回支持分段读取的公开资源，每次打开时约束在独占的公开根内。
     * @throws ResourceNotFoundException 对象不存在、键非法或路径涉及符号链接
     * @throws ServiceUnavailableException 本地文件系统不可用
     */
    Resource read(String objectKey);
}
