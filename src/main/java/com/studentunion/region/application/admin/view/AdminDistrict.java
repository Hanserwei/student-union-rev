package com.studentunion.region.application.admin.view;

import java.time.Instant;
import java.util.UUID;

/**
 * 同城行政区配置，版本供后续编辑核对。
 *
 * @param id 行政区的全局 UUID，供已有档案持续引用
 * @param cityCode 该行政区固定归属的城市代码
 * @param code 在所属城市内唯一的行政区代码
 * @param name 公开筛选和历史档案展示所用的行政区名称
 * @param enabled 是否可用于新增档案或作为公开筛选项
 * @param sortOrder 同城行政区的非负排序值，越小越靠前
 * @param version 读取行政区时的聚合版本，修订时回传以校验乐观锁
 * @param createdAt 行政区创建的 UTC 时间
 * @param modifiedAt 行政区最近一次变更的 UTC 时间
 */
public record AdminDistrict(
        UUID id,
        String cityCode,
        String code,
        String name,
        boolean enabled,
        int sortOrder,
        long version,
        Instant createdAt,
        Instant modifiedAt) {
}
