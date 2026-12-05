package com.studentunion.auction.web;

import jakarta.validation.constraints.Positive;

/**
 * 积分出价只接收正整数，参拍人取自服务端认证上下文。
 *
 * @param bidAmount 会员本次报出的整数积分总额，须达到场次当前最低可出价额
 */
record PlaceBidRequest(@Positive long bidAmount) {}
