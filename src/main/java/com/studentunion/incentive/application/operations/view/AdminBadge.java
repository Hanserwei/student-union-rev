package com.studentunion.incentive.application.operations.view;

/** 徽章全量配置，停用级别同样参与门槛顺序校验。 */
public record AdminBadge(String code, int tierLevel, String name, String description,
        long requiredReputation, String iconKey, boolean enabled, long version) {}
