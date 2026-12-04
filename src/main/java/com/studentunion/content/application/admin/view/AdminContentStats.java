package com.studentunion.content.application.admin.view;

/** 通知只计当前生效项，稿件和 FAQ 按编辑工作台的发布状态计数。 */
public record AdminContentStats(long activeNotices, long publishedAnnouncements, long draftAnnouncements,
        long publishedFaqs, long publishedEntertainments) {}
