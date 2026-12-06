package com.studentunion.incentive.web.admin.config;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.domain.activity.ActivityContent;

/**
 * 活动整包资料，客户端仅能通过快捷操作改变发布状态。
 *
 * @param title 运营活动展示给会员的非空白标题
 * @param summary 会员在活动列表中看到的活动摘要
 * @param body 活动详情向会员展示的完整活动说明
 * @param coverUrl 活动展示封面的公开媒体地址，未设置封面时为空
 * @param startsAt 活动生效的 UTC 起始时刻，包含该时刻
 * @param endsAt 活动失效的 UTC 截止时刻，不包含该时刻，必须晚于起点
 * @param sortOrder 列表展示顺序，数值越小越靠前，省略时新建追加到末尾，编辑保留原值
 * @param expectedVersion 新建配置可省略或传零，整包修订必须提交读取时取得的非负版本号
 */
public record ActivitySettingsRequest(
        @NotBlank String title,
        @NotBlank String summary,
        @NotBlank String body,
        @Nullable String coverUrl,
        @NotNull Instant startsAt,
        @NotNull Instant endsAt,
        @Schema(description = "省略时新建追加到活动末尾，编辑保留当前序号。")
        @Nullable @PositiveOrZero Integer sortOrder,
        @PositiveOrZero @Nullable Long expectedVersion) {
    /** 将展示字段交给活动聚合校验时间窗和封面。 */
    public ActivityContent content() {
        return new ActivityContent(title, summary, body, coverUrl, startsAt, endsAt);
    }
}
