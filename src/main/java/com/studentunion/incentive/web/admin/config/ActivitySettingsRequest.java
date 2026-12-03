package com.studentunion.incentive.web.admin.config;

import java.time.Instant;
import java.util.Objects;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.activity.ActivityContent;

/** 活动整包资料，客户端仅能通过快捷操作改变发布状态。 */
public record ActivitySettingsRequest(@NotBlank String title, @NotBlank String summary, @NotBlank String body,
        @Nullable String coverUrl, @NotNull Instant startsAt, @NotNull Instant endsAt,
        @Nullable Integer sortOrder, @PositiveOrZero @Nullable Long expectedVersion) {
    /** 将展示字段交给活动聚合校验时间窗和封面。 */
    public ActivityContent content() {
        return new ActivityContent(title, summary, body, coverUrl, startsAt, endsAt, Objects.requireNonNullElse(sortOrder, 0));
    }
}
