package com.studentunion.shared.error;

/**
 * RFC 9457 响应的稳定扩展错误码，调用方应依据错误码及 HTTP 状态采取处理措施。
 */
public enum ErrorCode {
    /** 请求违反业务规则。 */
    BUSINESS_ERROR,
    /** 资源在当前访问范围内不存在。 */
    RESOURCE_NOT_FOUND,
    /** 主体未获准访问资源或请求未通过安全校验。 */
    FORBIDDEN,
    /** 资源要求有效的服务端认证主体。 */
    AUTHENTICATION_REQUIRED,
    /** 请求提供的城市代码格式无效。 */
    INVALID_CITY_CODE,
    /** 请求数据未通过参数或字段约束校验。 */
    VALIDATION_FAILED,
    /** 当前资源状态与请求的前置条件冲突。 */
    CONFLICT,
    /** 请求因 HTTP 方法、格式或其他框架输入约束被拒绝。 */
    REQUEST_REJECTED,
    /** 服务器处理失败，具体异常信息仅用于服务端诊断。 */
    INTERNAL_ERROR
}
