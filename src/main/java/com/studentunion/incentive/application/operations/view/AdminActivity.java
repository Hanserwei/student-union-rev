package com.studentunion.incentive.application.operations.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.activity.ActivityPublication;

/**
 * 运营活动的完整资料，包括当前发布状态和编辑所需的版本。
 *
 * @param id 运营活动的唯一标识，供列表跳转详情或管理修订使用
 * @param title 运营活动展示给会员的非空白标题
 * @param summary 会员在活动列表中看到的活动摘要
 * @param body 活动详情向会员展示的完整活动说明
 * @param coverUrl 活动展示封面的 HTTPS 地址，未设置封面时为空
 * @param startsAt 活动生效的 UTC 起始时刻，包含该时刻
 * @param endsAt 活动失效的 UTC 截止时刻，不包含该时刻，必须晚于起点
 * @param publishStatus 活动当前的发布决定，仅已发布且在生效窗口内的活动对会员可见
 * @param sortOrder 同类运营条目的展示顺序，数值越小越靠前
 * @param version 查询到的持久化版本，用于后续管理写请求的乐观锁核对
 */
public record AdminActivity(
        UUID id,
        String title,
        String summary,
        String body,
        @Nullable String coverUrl,
        Instant startsAt,
        Instant endsAt,
        ActivityPublication publishStatus,
        int sortOrder,
        long version) {}
