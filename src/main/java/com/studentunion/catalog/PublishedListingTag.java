package com.studentunion.catalog;

import java.util.UUID;

/** 收藏卡片使用的公开分类，小投影只包含已启用的标签和展示名。 */
public record PublishedListingTag(UUID id, String code, String name) {
}
