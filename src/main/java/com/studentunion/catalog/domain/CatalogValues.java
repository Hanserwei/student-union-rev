package com.studentunion.catalog.domain;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 车库配置和公开资料共用的写入约束，持久化前即拒绝不可展示的输入。 */
public final class CatalogValues {

    private CatalogValues() {
    }

    /**
     * 保留非空白的可展示内容。
     * @throws IllegalArgumentException 字段只包含空白
     */
    public static String required(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空白");
        }
        return value;
    }

    /**
     * 顺序值非负，同序可由稳定主键打破平局。
     * @throws IllegalArgumentException 顺序值为负
     */
    public static int order(int value) {
        if (value < 0) {
            throw new IllegalArgumentException("排序值必须非负");
        }
        return value;
    }

    /**
     * 规范化可选外链，缺失入口保持为空。
     * @throws IllegalArgumentException 外链违反 HTTPS 白名单约束
     */
    public static @Nullable String optionalUrl(@Nullable String value) {
        return value == null ? null : new ExternalUrl(value).value();
    }
}
