package com.studentunion.shared.error;

import java.util.Objects;

/**
 * 领域规则拒绝操作的公共异常基类。异常类型决定 HTTP 状态，
 * 错误码供客户端稳定识别，描述必须适合公开响应并排除敏感信息。
 */
public abstract sealed class DomainException extends RuntimeException
        permits BusinessException, ResourceNotFoundException, ForbiddenException, ConflictException, ContentTooLargeException, ServiceUnavailableException {

    private final ErrorCode code;

    protected DomainException(ErrorCode code, String detail) {
        super(Objects.requireNonNull(detail, "Error detail must not be null"));
        this.code = Objects.requireNonNull(code, "Error code must not be null");
    }

    /**
     * 返回客户端可用于识别失败原因的稳定错误码。
     *
     * @return 与异常业务含义对应的非空错误码
     */
    public ErrorCode code() {
        return code;
    }
}
