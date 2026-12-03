package com.studentunion.shared.error;

/**
 * 请求所需资源在当前可访问范围内不存在，对应 HTTP 404。
 */
public final class ResourceNotFoundException extends DomainException {

    /**
     * 创建资源未找到异常。
     *
     * @param detail 可安全公开的资源缺失说明
     * @throws NullPointerException 说明为空
     */
    public ResourceNotFoundException(String detail) {
        super(ErrorCode.RESOURCE_NOT_FOUND, detail);
    }
}
