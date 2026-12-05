package com.studentunion.incentive.domain.activity;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.BusinessException;

/** 活动内容和展示窗口，发布状态与编排资料独立。 */
public record ActivityContent(String title, String summary, String body, @Nullable String coverUrl,
        Instant startsAt, Instant endsAt, int sortOrder) {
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
