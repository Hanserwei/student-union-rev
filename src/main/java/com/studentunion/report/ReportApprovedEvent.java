package com.studentunion.report;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;

/** 已核验报告首次公开的事实。游客作者为空，消费者按 eventId 幂等处理。 */
public record ReportApprovedEvent(UUID eventId, Instant occurredAt, UUID reportId, CityCode cityCode,
        UUID listingId, @Nullable UUID authorUserId, boolean hasVerifiedEvidence, Instant publishedAt, @Nullable Boolean authorizedMediaBonus)
        implements DomainEvent {
    /** 缺少奖励事实的历史 JSON 在 Jackson 3 中按可空值读入，再归一化为 false。 */
    public ReportApprovedEvent {
        authorizedMediaBonus = Boolean.TRUE.equals(authorizedMediaBonus);
    }

    /** 已落库的旧事件没有获准实拍奖励的审核记录，重放时默认不发该奖励。 */
    public ReportApprovedEvent(UUID eventId, Instant occurredAt, UUID reportId, CityCode cityCode, UUID listingId,
            @Nullable UUID authorUserId, boolean hasVerifiedEvidence, Instant publishedAt) {
        this(eventId, occurredAt, reportId, cityCode, listingId, authorUserId, hasVerifiedEvidence, publishedAt, false);
    }
}
