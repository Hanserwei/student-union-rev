package com.studentunion.catalog;

import java.util.UUID;

/**
 * 收藏卡片使用的公开分类，小投影只包含已启用的标签和展示名。
 *
 * @param id 标签字典项的稳定标识，用于关联档案和筛选条件
 * @param code 标签的稳定字典编码，可供公开筛选或识别标签
 * @param name 在卡片或筛选项上展示的标签名称
 */
public record PublishedListingTag(
        UUID id,
        String code,
        String name) {
}
