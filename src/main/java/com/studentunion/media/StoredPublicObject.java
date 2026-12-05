package com.studentunion.media;

/**
 * 适配器确认对象已发布后的原始回执。调用方先登记已写入的请求键，再核对此回执；
 * 即使厂商返回的地址不合规，已发布的对象仍能按请求键补偿删除。
 *
 * @param objectKey 应与上传命令完全一致的服务端对象键
 * @param url 可匿名长期读取的无凭据 HTTPS 地址，禁止查询和片段；仅未配置基址的本地存储可返回本站公开路径
 */
public record StoredPublicObject(String objectKey, String url) {}
