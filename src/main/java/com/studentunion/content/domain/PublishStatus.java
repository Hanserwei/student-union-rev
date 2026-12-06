package com.studentunion.content.domain;

import com.studentunion.shared.error.ConflictException;

/** 内容从草稿到公开或下架的发布状态。 */
public enum PublishStatus {
    /** 草稿仅在编辑流程内可见。 */
    DRAFT,
    /** 达到发布时间后向目标城市开放。 */
    PUBLISHED,
    /** 主动下架的历史内容。 */
    UNPUBLISHED;

    /**
     * 公开中的稿件须先下架，由运营人员独立确认展示状态后才能删除。
     * @throws ConflictException 当前为已发布状态
     */
    public void requireDeletable() {
        if (this != DRAFT && this != UNPUBLISHED) {
            throw new ConflictException("已发布的稿件请先下架再删除");
        }
    }
}
