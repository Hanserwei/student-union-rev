package com.studentunion.incentive.application.operations.view;

/**
 * 徽章全量配置，停用级别同样参与门槛顺序校验。
 *
 * @param code 跨运营修订保持稳定的徽章编码
 * @param tierLevel 徽章在四级配置中的次序，一级为基础徽章
 * @param name 展示给会员的徽章名称
 * @param description 向会员说明该徽章含义的运营文案
 * @param requiredReputation 解锁该级徽章所需的最低整数信誉，首级为零，后续级别严格递增
 * @param iconKey 客户端定位该级徽章图标的资源键
 * @param enabled 是否在会员徽章目录及等级进度中展示此级徽章
 * @param version 查询到的持久化版本，用于后续管理写请求的乐观锁核对
 */
public record AdminBadge(
        String code,
        int tierLevel,
        String name,
        String description,
        long requiredReputation,
        String iconKey,
        boolean enabled,
        long version) {}
