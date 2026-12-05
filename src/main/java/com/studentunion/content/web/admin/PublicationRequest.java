package com.studentunion.content.web.admin;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 计划生效时间为空时由服务端 UTC 时钟决定。
 *
 * @param expectedVersion 客户端读取稿件时的聚合版本，用于检测并发修改
 * @param cityCode 可选的归属核对条件，省略时由路径中的稿件标识定位
 * @param publishedAt 计划开始展示的 UTC 时刻，空值表示使用服务端发布操作当时的时间
 */
record PublicationRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode,
        @Nullable Instant publishedAt) {
}
