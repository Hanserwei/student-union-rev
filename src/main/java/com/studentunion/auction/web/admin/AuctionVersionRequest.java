package com.studentunion.auction.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 后台动作必须基于操作员最近看到的场次版本。 */
record AuctionVersionRequest(@NotNull @PositiveOrZero Long expectedVersion) {}
