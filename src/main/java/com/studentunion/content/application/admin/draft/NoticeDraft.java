package com.studentunion.content.application.admin.draft;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.notice.NoticeLink;

/**
 * 通知条整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。
 *
 * @param cityCode 稿件归属的站点代码，空值表示面向全部城市
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param content 通知的 CommonMark 正文，链接及图片须使用 HTTPS
 * @param startsAt 通知开始生效的 UTC 时刻，包含该时刻
 * @param endsAt 通知停止展示的 UTC 时刻，须晚于开始时间，不含该时刻，空值表示长期有效
 * @param enabled 创建时为 true 才启用，省略时停用。修订后须另行确认启用
 * @param sortOrder 展示顺序，越小越靠前，省略时新建追加同范围末尾，编辑保留原值
 * @param links 通知的有序 HTTPS 导航，省略时保存空列表
 * @param expectedVersion 创建时可省略或传零，修订时须传回读取稿件时的聚合版本
 */
public record NoticeDraft(
        @Nullable String cityCode,
        @NotBlank String title,
        @NotBlank String summary,
        @NotBlank String content,
        @NotNull Instant startsAt,
        @Nullable Instant endsAt,
        @Schema(description = "新建时的启用状态。整包修订会暂停通知，后续通过 status 操作确认启用。")
        @Nullable Boolean enabled,
        @Nullable @PositiveOrZero Integer sortOrder,
        @Nullable List<@NotNull NoticeLink> links,
        @Nullable Long expectedVersion) {
    /** 未提交导航时，整包内容按空导航列表保存。 */
    public NoticeDraft {
        links = links == null ? List.of() : links;
    }
}
