package com.studentunion.catalog.application.browse;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 可用于卡片、快捷筛选和释义弹窗的已启用标签。
 *
 * @param id 标签字典项的稳定标识，用于关联档案和筛选条件
 * @param code 标签的稳定字典编码，可供公开筛选或识别标签
 * @param name 在卡片或筛选项上展示的标签名称
 * @param description 供访客阅读的标签释义，须符合成年语义约束
 * @param supportNote 随标签释义展示的扶持说明，未配置时为空
 * @param quickFilter 该标签是否可在启用时作为车库快捷筛选入口
 */
public record TagSummary(
        UUID id,
        String code,
        String name,
        String description,
        @Nullable String supportNote,
        boolean quickFilter) {
}
