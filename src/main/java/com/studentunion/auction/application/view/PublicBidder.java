package com.studentunion.auction.application.view;

import org.jspecify.annotations.Nullable;

/** 出价榜白名单，仅呈现脱敏昵称与公开头像地址。 */
public record PublicBidder(String displayName, @Nullable String avatarUrl) {}
