package com.studentunion.catalog.domain.tag;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;

/**
 * 修改标签的启用状态或快捷筛选标志，两项中至少指定一项。
 *
 * @param enabled 标签的目标启用状态，空值保留该标签原有的启用状态
 * @param quickFilter 标签是否作为快捷筛选项，空值保留该标签原有的筛选设置
 */
public record TagStatusChange(@Nullable Boolean enabled, @Nullable Boolean quickFilter) {
    /** @throws BusinessException 两个标志均未指定，无法形成状态变更 */
    public TagStatusChange {
        if (enabled == null && quickFilter == null) {
            throw new BusinessException("须指定 enabled 或 quickFilter 中的至少一项");
        }
    }
}
