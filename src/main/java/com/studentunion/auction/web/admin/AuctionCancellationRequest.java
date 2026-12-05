package com.studentunion.auction.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 取消原因与退款金额同事务留痕。
 *
 * @param reason 管理员取消场次并退回担保的审计原因，非空白，最多 1000 个字符
 * @param expectedVersion 管理员读取场次时取得的非负聚合版本，用于拒绝覆盖并发变更
 */
record AuctionCancellationRequest(
        @NotBlank @Size(max = 1000) String reason,
        @NotNull @PositiveOrZero Long expectedVersion) {}
