package com.studentunion.auction.application.view;

import org.jspecify.annotations.Nullable;

/**
 * 出价榜白名单，仅呈现脱敏昵称与公开头像地址。
 *
 * @param displayName 公开出价人脱敏后的昵称，账号资料不可见时显示“会员”
 * @param avatarUrl 公开资料中的头像地址，未选用头像或资料不可见时为空
 */
public record PublicBidder(String displayName, @Nullable String avatarUrl) {}
