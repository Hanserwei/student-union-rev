package com.studentunion.shared.batch;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

import com.studentunion.shared.web.json.ExactLongConverter;

/**
 * 基于已读版本的批量操作目标。
 * @param <K> 具有稳定文本表示和值相等语义的标识类型，如 UUID 或 String
 * @param id 在同一请求中唯一的业务标识
 * @param expectedVersion 调用方最后读取的非负版本，须显式提供
 */
public record VersionedTarget<K>(@NotNull K id,
        @NotNull @PositiveOrZero @JsonDeserialize(converter = ExactLongConverter.class) Long expectedVersion) {}
