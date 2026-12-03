package com.studentunion.shared.error;

/** 依赖服务暂不可用。调用方可稍后重试，公开消息不得包含凭据或上游响应。 */
public final class ServiceUnavailableException extends DomainException {
    /** 创建可安全返回给客户端的暂时性故障。 */
    public ServiceUnavailableException(String detail) {
        super(ErrorCode.SERVICE_UNAVAILABLE, detail);
    }
}
