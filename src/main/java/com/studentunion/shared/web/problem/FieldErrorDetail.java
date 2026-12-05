package com.studentunion.shared.web.problem;

/**
 * RFC 9457 fieldErrors 扩展中的单项校验错误，供客户端定位可修正的请求字段。
 *
 * @param field 约束校验失败的请求字段或参数路径，用于定位客户端输入
 * @param message 可安全返回给客户端的约束说明
 */
public record FieldErrorDetail(String field, String message) {
}
