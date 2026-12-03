package com.studentunion.shared.error;

/**
 * 主体缺少执行指定领域操作的权限，对应 HTTP 403。
 * 失败描述不得暴露主体无权读取的资源信息。
 */
public final class ForbiddenException extends DomainException {

    /**
     * 创建领域访问被拒绝的异常。
     *
     * @param detail 可安全公开的拒绝原因
     * @throws NullPointerException 原因为空
     */
    public ForbiddenException(String detail) {
        super(ErrorCode.FORBIDDEN, detail);
    }
}
