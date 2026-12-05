package com.studentunion.incentive.infrastructure.ranking;

import java.util.UUID;

/**
 * 会员的单日累计数，用于在身份过滤后确定名次。
 *
 * @param userId 该 UTC 日内被统计发言的站内会员标识
 * @param messageCount 会员在该 UTC 自然日内累计的非负发言条数
 */
public record SpeechCount(UUID userId, int messageCount) {}
