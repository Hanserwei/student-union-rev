package com.studentunion.shared.system.resubmission;

/**
 * 本批选中的失败记录、框架实际接受数，以及选取时是否仍有下一批。
 *
 * @param matchedCount 本批符合年龄条件且选入的失败发布数，最多 100
 * @param resubmittedCount 框架在状态与代次复核后实际认领的条数
 * @param hasMore 选取候选时是否还有本批之外的失败记录
 */
public record FailedResubmissionResult(
        int matchedCount,
        int resubmittedCount,
        boolean hasMore) {}
