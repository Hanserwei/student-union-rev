package com.studentunion.content.domain;

import java.time.Instant;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * 内容的发布状态与预约生效时间。下架时保留原来的发布时间，供编辑追溯。
 *
 * @param publishStatus 稿件当前处于草稿、已发布或已下架的状态
 * @param publishedAt 稿件公开生效的 UTC 时刻，空值表示尚无发布安排，下架保留原生效时刻
 */
public record Publication(PublishStatus publishStatus, @Nullable Instant publishedAt) {
    /** 已发布内容必须具有明确的公开起始时刻。 */
    public Publication {
        Objects.requireNonNull(publishStatus, "缺少发布状态");
        if (publishStatus == PublishStatus.PUBLISHED && publishedAt == null) {
            throw new IllegalArgumentException("发布必须指定生效时间");
        }
    }

    /** 创建尚未安排发布时间的草稿。 */
    public static Publication draft() {
        return new Publication(PublishStatus.DRAFT, null);
    }

    /** 从指定时刻起进入公开范围。 */
    public static Publication startingAt(Instant start) {
        return new Publication(PublishStatus.PUBLISHED, start);
    }

    /** 保留原生效时刻并停止对外展示。 */
    public Publication withdrawn() {
        return new Publication(PublishStatus.UNPUBLISHED, publishedAt);
    }
}
