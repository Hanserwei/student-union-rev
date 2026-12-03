package com.studentunion.incentive.domain.activity;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.BusinessException;

/** 活动内容和展示窗口，发布状态与编排资料独立。 */
public record ActivityContent(String title, String summary, String body, @Nullable String coverUrl,
        Instant startsAt, Instant endsAt, int sortOrder) {
    /** 在写入新资料时校验，允许管理员读取并修复旧版本留下的资料。 */
    public void validate() {
        if (title.isBlank() || summary.isBlank() || body.isBlank() || !endsAt.isAfter(startsAt)) {
            throw new BusinessException("活动文案须完整且结束时间须晚于开始时间");
        }
        if (coverUrl != null) {
            new ExternalUrl(coverUrl);
        }
    }
}
