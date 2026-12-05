package com.studentunion.incentive.application.activity;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 已发布且处于有效期的活动详情，包含会员可见正文。
 *
 * @param id 运营活动的唯一标识，供列表跳转详情或管理修订使用
 * @param title 运营活动展示给会员的非空白标题
 * @param summary 会员在活动列表中看到的活动摘要
 * @param body 活动详情向会员展示的完整活动说明
 * @param coverUrl 活动展示封面的 HTTPS 地址，未设置封面时为空
 * @param startsAt 活动生效的 UTC 起始时刻，包含该时刻
 * @param endsAt 活动失效的 UTC 截止时刻，不包含该时刻，必须晚于起点
 */
public record ActivityDetail(
        UUID id,
        String title,
        String summary,
        String body,
        @Nullable String coverUrl,
        Instant startsAt,
        Instant endsAt) {}
