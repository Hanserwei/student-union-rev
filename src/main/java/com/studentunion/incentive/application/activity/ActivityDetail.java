package com.studentunion.incentive.application.activity;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 已发布且处于有效期的活动详情，包含会员可见正文。 */
public record ActivityDetail(UUID id, String title, String summary, String body, @Nullable String coverUrl,
        Instant startsAt, Instant endsAt) {}
