package com.studentunion.content.domain;

/** 内容从草稿到公开或下架的发布状态。 */
public enum PublishStatus {
    /** 草稿仅在编辑流程内可见。 */
    DRAFT,
    /** 达到发布时间后向目标城市开放。 */
    PUBLISHED,
    /** 主动下架的历史内容。 */
    UNPUBLISHED
}
