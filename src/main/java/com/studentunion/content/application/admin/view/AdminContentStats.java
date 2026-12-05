package com.studentunion.content.application.admin.view;

/**
 * 通知只计当前生效项，稿件和 FAQ 按编辑工作台的发布状态计数。
 *
 * @param activeNotices 统计时刻已启用且落在生效窗口内的通知条数，按城市查询时包含全站通知
 * @param publishedAnnouncements 发布状态为已发布的公告篇数，含尚未到预约时间的稿件
 * @param draftAnnouncements 发布状态为草稿的公告篇数，按城市查询时仅计归属该城的稿件
 * @param publishedFaqs 已发布的问答条数，按城市查询时包含全站问答
 * @param publishedEntertainments 发布状态为已发布的娱乐文章篇数，按城市查询时仅计归属该城的稿件
 */
public record AdminContentStats(
        long activeNotices,
        long publishedAnnouncements,
        long draftAnnouncements,
        long publishedFaqs,
        long publishedEntertainments) {}
