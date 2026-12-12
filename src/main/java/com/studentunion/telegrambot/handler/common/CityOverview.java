package com.studentunion.telegrambot.handler.common;

import com.studentunion.catalog.api.CatalogAdminStatsSnapshot;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.report.api.ReportAdminStatsSnapshot;

/**
 * 管理员首页及统计页需要的同范围快照。
 * @param listings 档案统计
 * @param review 报告统计
 * @param jobs 媒体任务及销毁队列统计
 */
record CityOverview(CatalogAdminStatsSnapshot listings, ReportAdminStatsSnapshot review, MediaStatsSnapshot jobs) {}
