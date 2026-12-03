package com.studentunion.incentive.application.activity;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 会员活动列表卡片，在 UTC 起止区间内可见。 */
public record ActivityCard(UUID id, String title, String summary, @Nullable String coverUrl,
        Instant startsAt, Instant endsAt) {}
