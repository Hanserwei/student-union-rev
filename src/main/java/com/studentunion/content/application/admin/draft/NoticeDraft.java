package com.studentunion.content.application.admin.draft;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.notice.NoticeLink;

/** 通知条整包编辑参数，创建时尚无持久化版本，修订时必须提供当前版本。 */
public record NoticeDraft(@Nullable String cityCode, @NotBlank String title, @NotBlank String summary,
        @NotBlank String content, @NotNull Instant startsAt, @Nullable Instant endsAt,
        @Schema(description = "新建时的启用状态。整包修订会暂停通知，后续通过 status 操作确认启用。")
        @Nullable Boolean enabled, @PositiveOrZero int sortOrder, @Nullable List<@NotNull NoticeLink> links,
        @Nullable Long expectedVersion) {
    /** 未提交导航时，整包内容按空导航列表保存。 */
    public NoticeDraft {
        links = links == null ? List.of() : links;
    }
}
