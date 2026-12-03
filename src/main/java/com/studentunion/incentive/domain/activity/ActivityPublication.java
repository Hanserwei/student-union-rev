package com.studentunion.incentive.domain.activity;

/** 运营编辑状态。会员可见性还要求当前时刻落在活动窗口内。 */
public enum ActivityPublication {
    /** 草稿等待发布。 */ DRAFT,
    /** 已发布，在有效窗口向会员展示。 */ PUBLISHED,
    /** 已归档，保留资料供运营查询。 */ ARCHIVED
}
