package com.studentunion.catalog.domain;

import com.studentunion.shared.error.ConflictException;

/** 独立于业务可用性的发布生命周期。 */
public enum PublishStatus {
    /** 初次编辑的草稿。 */
    DRAFT,
    /** 已公开发布。 */
    PUBLISHED,
    /** 已撤下。 */
    UNPUBLISHED;

    /** @throws ConflictException 仅草稿和下架资料可清理，其他状态须先退出公开展示 */
    public void requireDeletable(String resourceName) {
        if (this != DRAFT && this != UNPUBLISHED) {
            throw new ConflictException("请先下架" + resourceName + "再删除");
        }
    }
}
