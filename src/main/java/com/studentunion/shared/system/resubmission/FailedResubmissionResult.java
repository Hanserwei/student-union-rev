package com.studentunion.shared.system.resubmission;

/** 本批选中的失败记录、框架实际接受数，以及选取时是否仍有下一批。 */
public record FailedResubmissionResult(int matchedCount, int resubmittedCount, boolean hasMore) {}
