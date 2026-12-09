package com.studentunion.auction.web.admin.batch;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.VersionedTarget;

/**
 * 按版本上架或交割场次。
 * @param items 1–50 个不重复场次及其已读版本
 */
record AuctionBatchRequest(
        @NotNull @Size(min = 1, max = MAX_ITEMS) List<@NotNull @Valid VersionedTarget<UUID>> items) {
    static final int MAX_ITEMS = 50;
}
