package com.studentunion.catalog.application.admin.collection;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.collection.RuleMode;

/** 专区后台完整规则，手工选入项包含尚未公开的同城档案。 */
public record AdminCollectionDetail(UUID id, String cityCode, String slug, String title, String description,
        @Nullable String coverUrl, RuleMode ruleMode, int sortOrder, PublishStatus publishStatus, long version,
        List<UUID> tagIds, List<CollectionSelection> manualListings) {
}
