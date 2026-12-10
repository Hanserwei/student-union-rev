package com.studentunion.catalog.application.admin.collection;

import org.jspecify.annotations.Nullable;

/**
 * 运营表单中决定专区卡片外观与顺序的字段。
 *
 * @param slug 专区在本城的路径段
 * @param title 专区的公开标题
 * @param description 面向访客的说明，省略时保存空字符串
 * @param coverUrl 获准公开的封面地址，省略时为空
 * @param sortOrder 展示序号，省略时新建追加、修订保留原值
 */
public record CollectionPresentation(
        String slug,
        String title,
        @Nullable String description,
        @Nullable String coverUrl,
        @Nullable Integer sortOrder) {}
