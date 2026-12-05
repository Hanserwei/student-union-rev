package com.studentunion.incentive.application.operations.view;

/**
 * 配置成功后的标识及新版本。活动和任务使用 UUID，徽章使用固定编码。
 *
 * @param id 已保存配置项的业务标识，活动和任务使用 UUID，徽章使用固定的徽章编码
 * @param version 本次写入后产生的聚合版本，供下次运营修订校验
 */
public record IncentiveConfigRevision(String id, long version) {}
