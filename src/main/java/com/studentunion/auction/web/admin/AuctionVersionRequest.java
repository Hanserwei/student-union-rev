package com.studentunion.auction.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 后台动作必须基于操作员最近看到的场次版本。
 *
 * @param expectedVersion 管理员读取场次时取得的非负聚合版本，用于拒绝覆盖并发变更
 */
record AuctionVersionRequest(@NotNull @PositiveOrZero Long expectedVersion) {}
