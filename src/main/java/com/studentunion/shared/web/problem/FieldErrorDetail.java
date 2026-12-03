package com.studentunion.shared.web.problem;

/**
 * RFC 9457 fieldErrors 扩展中的单项校验错误，供客户端定位可修正的请求字段。
 *
 * @param field 请求字段或参数路径
 * @param message 可公开的约束违规说明
 */
public record FieldErrorDetail(String field, String message) {
}
