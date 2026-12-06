package com.studentunion.content.domain.notice;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("通知启用状态与有效区间")
class SiteNoticeTests {
    private static final Instant START = Instant.parse("2026-01-03T00:00:00Z");

    @Test
    @DisplayName("边界采用包含开始且排除结束的半开区间")
    void usesHalfOpenInterval() {
        SiteNotice notice = new SiteNotice(UUID.randomUUID(), null, "通知", "摘要", "正文", START,
                START.plusSeconds(1), true, 0, List.of());

        assertThat(notice.isActiveAt(START.minusNanos(1))).isFalse();
        assertThat(notice.isActiveAt(START)).isTrue();
        assertThat(notice.isActiveAt(START.plusSeconds(1))).isFalse();
    }

    @Test
    @DisplayName("长期通知在停用后立即不可见")
    void disablesOpenEndedNotice() {
        SiteNotice notice = new SiteNotice(UUID.randomUUID(), null, "通知", "摘要", "正文", START,
                null, true, 0, List.of());
        assertThat(notice.isActiveAt(START.plusSeconds(1000))).isTrue();

        notice.disable();

        assertThat(notice.isActiveAt(START.plusSeconds(1000))).isFalse();
    }

    @Test
    @DisplayName("结束时间等于开始时拒绝空窗通知")
    void rejectsEmptyWindow() {
        assertThatIllegalArgumentException().isThrownBy(() -> new SiteNotice(UUID.randomUUID(), null,
                "通知", "摘要", "正文", START, START, true, 0, List.of()));
    }

    @Test
    @DisplayName("重排启用中的通知保留原来的半开时间窗")
    void reorderPreservesWindow() {
        SiteNotice notice = new SiteNotice(UUID.randomUUID(), null, "通知", "摘要", "正文", START,
                START.plusSeconds(10), true, 12, List.of());

        notice.reorder(3);

        assertThat(notice.isActiveAt(START.minusNanos(1))).isFalse();
        assertThat(notice.isActiveAt(START)).isTrue();
        assertThat(notice.isActiveAt(START.plusSeconds(10))).isFalse();
    }
}
