package com.studentunion.catalog.web.admin.collection;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.collection.CollectionRevision;
import com.studentunion.catalog.application.admin.collection.CollectionSelection;
import com.studentunion.catalog.domain.collection.RuleMode;

/** 创建草稿时只接收专区卡片与规则。 */
record CreateCollectionRequest(@NotBlank String cityCode, @NotBlank String slug, @NotBlank String title,
        @Nullable String description, @Nullable String coverUrl, @NotNull RuleMode ruleMode, @PositiveOrZero @Nullable Integer sortOrder,
        @Nullable Set<@NotNull UUID> tagIds, @Nullable List<@NotNull @Valid CollectionSelection> manualListings,
        @Nullable Long expectedVersion) {

    CollectionRevision revision() {
        return CollectionRevision.from(cityCode, slug, title, description, coverUrl, ruleMode,
                sortOrder == null ? 0 : sortOrder, tagIds, manualListings);
    }
}
