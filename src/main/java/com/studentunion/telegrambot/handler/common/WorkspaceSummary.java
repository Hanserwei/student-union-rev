package com.studentunion.telegrambot.handler.common;

import com.studentunion.telegrambot.banner.BannerSpec;

/**
 * 刷新时复用同一批计数生成图片、配文及待办角标。
 * @param banner 仅含统计信息的图片模型
 * @param text 纯文字摘要，输出前统一转义
 * @param pendingReports 当前范围内的待审报告数量
 */
record WorkspaceSummary(BannerSpec banner, String text, long pendingReports) {}
