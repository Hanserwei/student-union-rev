package com.studentunion.catalog.application.admin.collection;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.collection.RuleMode;

/** 跨城专区列表的运营卡片，包含草稿、已发布、已撤下的当前版本。 */
public record AdminCollectionRow(UUID id, String cityCode, String slug, String title, String description,
        @Nullable String coverUrl, RuleMode ruleMode, int sortOrder, PublishStatus publishStatus, long version) {
}
