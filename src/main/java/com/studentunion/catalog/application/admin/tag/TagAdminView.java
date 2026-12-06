package com.studentunion.catalog.application.admin.tag;

import java.util.UUID;

import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 可供运营编辑的标签快照，版本与标签聚合独立对应。
 *
 * @param id 标签字典项的稳定标识，用于关联档案和筛选条件
 * @param groupId 标签所属字典分组的标识
 * @param code 标签的稳定字典编码，可供公开筛选或识别标签
 * @param name 在卡片或筛选项上展示的标签名称
 * @param description 供访客阅读的标签释义，须符合成年语义约束
 * @param supportNote 随标签释义展示的扶持说明，未配置时为空
 * @param quickFilter 该标签是否可在启用时作为车库快捷筛选入口
 * @param sortOrder 标签的非负展示顺序，数值越小越靠前
 * @param enabled 是否启用该标签，公开展示还要求所属分组已启用
 * @param listingCount 关联档案数，含草稿及下架档案
 * @param collectionCount 引用标签作为规则的专区数，含草稿及下架专区
 * @param version 当前聚合的持久化版本，客户端修订同一对象时以此值校验并发更新
 */
public record TagAdminView(
        UUID id,
        UUID groupId,
        String code,
        String name,
        String description,
        @Nullable String supportNote,
        boolean quickFilter,
        int sortOrder,
        boolean enabled,
        long version,
        @PositiveOrZero long listingCount,
        @PositiveOrZero long collectionCount) {}
