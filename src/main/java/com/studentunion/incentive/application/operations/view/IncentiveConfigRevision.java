package com.studentunion.incentive.application.operations.view;

/** 配置成功后的标识及新版本。活动和任务使用 UUID，徽章使用固定编码。 */
public record IncentiveConfigRevision(String id, long version) {}
