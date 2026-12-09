package com.studentunion.shared.batch;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.ErrorCode;

/**
 * 与输入目标一一对应的回执。
 * @param id 输入标识的文本表示
 * @param status 单项操作的结果
 * @param version 成功写入后的聚合版本，无版本回执、删除或失败时为空
 * @param errorCode 失败时的稳定错误码
 * @param detail 失败时可向操作者展示的说明
 */
public record BatchItemResult(@NotNull String id, @NotNull BatchItemStatus status,
        @Nullable Long version, @Schema(implementation = ErrorCode.class) @Nullable String errorCode,
        @Nullable String detail) {

    static BatchItemResult succeeded(String id, @Nullable Long version) {
        return new BatchItemResult(id, BatchItemStatus.SUCCEEDED, version, null, null);
    }

    static BatchItemResult failed(String id, ErrorCode code, String detail) {
        return new BatchItemResult(id, BatchItemStatus.FAILED, null, code.name(), detail);
    }
}
