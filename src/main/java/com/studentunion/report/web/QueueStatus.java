package com.studentunion.report.web;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ReviewStatus;

/** HTTP 选择项 ALL 表示省略数据库审核状态谓词。 */
public enum QueueStatus {
    ALL, PENDING_REVIEW, APPROVED, REJECTED;

    /** 返回持久化的审核状态，ALL 对应无筛选。 */
    public @Nullable ReviewStatus selected() {
        return this == ALL ? null : ReviewStatus.valueOf(name());
    }
}
