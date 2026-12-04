package com.studentunion.media.application.admin.view;

/** 私有凭证处理队列的持久化状态，只有重试次数耗尽的失败任务可手动重置。 */
public enum MediaJobStatus {
    PENDING, PROCESSING, SUCCEEDED, FAILED
}
