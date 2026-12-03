package com.studentunion.incentive.infrastructure.ranking;

import java.util.UUID;

/** 会员的单日累计数，用于在身份过滤后确定名次。 */
public record SpeechCount(UUID userId, int messageCount) {}
