package com.studentunion.catalog.domain;

/** 独立于业务可用性的发布生命周期。 */
public enum PublishStatus {
    /** 初次编辑的草稿。 */
    DRAFT,
    /** 已公开发布。 */
    PUBLISHED,
    /** 已撤下。 */
    UNPUBLISHED
}
