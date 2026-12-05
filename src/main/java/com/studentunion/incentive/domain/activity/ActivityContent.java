package com.studentunion.incentive.domain.activity;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.BusinessException;

/**
 * 活动内容和展示窗口，发布状态与编排资料独立。
 *
 * @param title 运营活动展示给会员的非空白标题
 * @param summary 会员在活动列表中看到的活动摘要
 * @param body 活动详情向会员展示的完整活动说明
 * @param coverUrl 活动展示封面的 HTTPS 地址，未设置封面时为空
 * @param startsAt 活动生效的 UTC 起始时刻，包含该时刻
 * @param endsAt 活动失效的 UTC 截止时刻，不包含该时刻，必须晚于起点
 * @param sortOrder 同类运营条目的展示顺序，数值越小越靠前
 */
public record ActivityContent(
        String title,
        String summary,
        String body,
        @Nullable String coverUrl,
        Instant startsAt,
        Instant endsAt,
        int sortOrder) {
    /**
     * @throws BusinessException 文案为空白，或结束时间未晚于开始时间
     * @throws IllegalArgumentException 封面链接未通过 HTTPS 地址校验
     */
    public ActivityContent {
        if (title.isBlank() || summary.isBlank() || body.isBlank() || !endsAt.isAfter(startsAt)) {
            throw new BusinessException("活动文案须完整且结束时间须晚于开始时间");
        }
        if (coverUrl != null) {
            new ExternalUrl(coverUrl);
        }
    }
}
