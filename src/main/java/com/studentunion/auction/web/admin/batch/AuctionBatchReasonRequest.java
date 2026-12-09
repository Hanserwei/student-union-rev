package com.studentunion.auction.web.admin.batch;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.VersionedTarget;

/**
 * 取消或删除时，每个成功场次保留同一操作原因。
 * @param reason 取消或删除的原因，1–500 字且须含非空白字符
 * @param items 1–50 个不重复场次及其已读版本
 */
record AuctionBatchReasonRequest(
        @NotBlank @Size(min = 1, max = 500) String reason,
        @NotNull @Size(min = 1, max = AuctionBatchRequest.MAX_ITEMS) List<@NotNull @Valid VersionedTarget<UUID>> items) {}
