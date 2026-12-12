package com.studentunion.content.api;

/**
 * 内容工作台在同一时刻取得的计数。按城市统计时，通知与问答包含全站条目，公告和娱乐文章仅计该城稿件。
 *
 * @param activeNotices 已启用且处于展示时间窗内的通知数
 * @param publishedAnnouncements 已发布公告数，包含预约生效的公告
 * @param draftAnnouncements 尚处于草稿状态的公告数
 * @param publishedFaqs 已发布问答数
 * @param publishedEntertainments 已发布娱乐文章数，包含预约生效的文章
 */
public record ContentStatsSnapshot(
        long activeNotices,
        long publishedAnnouncements,
        long draftAnnouncements,
        long publishedFaqs,
        long publishedEntertainments) {}
