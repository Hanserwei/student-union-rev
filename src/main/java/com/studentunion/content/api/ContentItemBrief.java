package com.studentunion.content.api;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 运营列表中的稿件摘要。仅返回对应资源支持的状态，空值表示该项操作不适用。
 *
 * @param id 稿件的稳定标识
 * @param cityCode 稿件所属城市代码，空值表示全站
 * @param title 供操作员核对目标的标题
 * @param enabled 通知的启用开关，实际展示还受时间窗约束，其他稿件为空
 * @param publishStatus 公告或娱乐文章的发布状态，取 DRAFT、PUBLISHED 或 UNPUBLISHED，通知为空
 * @param pinned 公告是否置顶，其他稿件为空
 * @param featured 娱乐文章是否精选，其他稿件为空
 * @param version 当前聚合版本，提交状态变更时作为 expectedVersion 回传
 */
public record ContentItemBrief(
        UUID id,
        @Nullable String cityCode,
        String title,
        @Nullable Boolean enabled,
        @Nullable String publishStatus,
        @Nullable Boolean pinned,
        @Nullable Boolean featured,
        long version) {}
