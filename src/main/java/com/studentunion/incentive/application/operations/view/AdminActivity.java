package com.studentunion.incentive.application.operations.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.activity.ActivityPublication;

/** 运营活动的完整资料，包括当前发布状态和编辑所需的版本。 */
public record AdminActivity(UUID id, String title, String summary, String body, @Nullable String coverUrl,
        Instant startsAt, Instant endsAt, ActivityPublication publishStatus, int sortOrder, long version) {}
