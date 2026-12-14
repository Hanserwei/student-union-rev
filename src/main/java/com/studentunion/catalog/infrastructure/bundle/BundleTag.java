package com.studentunion.catalog.infrastructure.bundle;

import java.util.UUID;

/**
 * 清单按编码和组内名称解析所需的标签投影。
 * @param id 已登记或本次预分配的标签标识
 * @param groupCode 标签所属分组编码
 * @param code 全站唯一标签编码
 * @param name 在组内匹配的展示名称，重名须改用编码
 */
public record BundleTag(UUID id, String groupCode, String code, String name) {}
