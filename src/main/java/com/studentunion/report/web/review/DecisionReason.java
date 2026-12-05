package com.studentunion.report.web.review;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 驳回或撤销需要可追溯的说明。
 *
 * @param reason 驳回待审报告或撤销合规的私有说明，须非空白且不超过 1000 个 UTF-16 代码单元
 * @param expectedVersion 客户端读取报告时的非负聚合版本，用于乐观锁校验
 */
record DecisionReason(
        @NotBlank @Size(max = 1000) String reason,
        @NotNull @PositiveOrZero Long expectedVersion) {}
