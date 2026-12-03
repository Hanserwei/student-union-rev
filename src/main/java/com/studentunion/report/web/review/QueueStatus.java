package com.studentunion.report.web.review;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ReviewStatus;

/** HTTP 选择项 ALL 表示省略数据库审核状态谓词。 */
enum QueueStatus {
    ALL, PENDING_REVIEW, APPROVED, REJECTED;

    @Nullable ReviewStatus selected() {
        return this == ALL ? null : ReviewStatus.valueOf(name());
    }
}
