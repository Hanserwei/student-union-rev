package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.PublishStatus;

/** 问答草稿与已发布版本共用此编辑投影。 */
public record AdminFaq(UUID id, @Nullable String cityCode, String question, String answer,
        String category, List<String> keywords, int sortOrder, PublishStatus publishStatus, Instant updatedAt, long version) {
}
