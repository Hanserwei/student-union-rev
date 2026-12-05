package com.studentunion.catalog.web.review;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 撤销合规资格必须提交查阅的版本并留下原因。
 *
 * @param reason 撤销合规资格的非空白依据，随审核决定写入审计
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 */
record ListingRevocationRequest(
        @NotBlank String reason,
        @NotNull @PositiveOrZero Long expectedVersion) {
}
