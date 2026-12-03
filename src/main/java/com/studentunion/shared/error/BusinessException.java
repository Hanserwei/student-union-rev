package com.studentunion.shared.error;

/**
 * 业务规则拒绝请求的异常，对应 HTTP 400。
 * 调用方可使用更具体的业务错误码向客户端表达拒绝原因。
 */
public final class BusinessException extends DomainException {

    /**
     * 使用通用业务规则错误码创建异常。
     *
     * @param detail 可安全公开的业务拒绝原因
     * @throws NullPointerException 原因为空
     */
    public BusinessException(String detail) {
        this(ErrorCode.BUSINESS_ERROR, detail);
    }

    /**
     * 使用具体业务规则错误码创建异常，异常仍按 HTTP 400 映射。
     *
     * @param code 与请求被拒绝的业务规则对应的错误码
     * @param detail 可安全公开的业务拒绝原因
     * @throws NullPointerException 错误码或原因为空
     */
    public BusinessException(ErrorCode code, String detail) {
        super(code, detail);
    }
}
