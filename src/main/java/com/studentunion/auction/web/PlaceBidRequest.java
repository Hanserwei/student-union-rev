package com.studentunion.auction.web;

import jakarta.validation.constraints.Positive;

/** 积分出价只接收正整数，参拍人取自服务端认证上下文。 */
record PlaceBidRequest(@Positive long bidAmount) {}
