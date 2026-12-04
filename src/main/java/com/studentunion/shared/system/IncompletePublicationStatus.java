package com.studentunion.shared.system;

/** 未完成队列的可选精确状态筛选。 */
public enum IncompletePublicationStatus {
    /** 已发布，正在等待首次处理。 */
    PUBLISHED,
    /** 监听器已开始处理。 */
    PROCESSING,
    /** 上次处理失败，可由管理员重投。 */
    FAILED,
    /** 框架已接受重投，正在等待再次处理。 */
    RESUBMITTED
}
