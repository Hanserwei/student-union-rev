package com.studentunion.content.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.EditorialText;

/**
 * 当前时刻生效的通知及按编辑顺序排列的导航。
 *
 * @param id 通知条的稳定标识，用于定位该条内容
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param content 通知的 CommonMark 正文，链接及图片须使用 HTTPS
 * @param startsAt 通知开始生效的 UTC 时刻，包含该时刻
 * @param endsAt 通知停止展示的 UTC 时刻，须晚于开始时间，不含该时刻，空值表示长期有效
 * @param links 通知正文附带的 HTTPS 导航，按编辑顺序展示
 */
public record NoticeView(
        UUID id,
        String title,
        String summary,
        @Schema(description = "CommonMark 正文，链接与图片仅支持 HTTPS。请按标准 CommonMark 渲染，关闭原生 HTML 和额外的自动链接扩展。")
        String content,
        Instant startsAt,
        @Nullable Instant endsAt,
        List<LinkView> links) {
    /** 直接导入的数据也要在生成公开投影时通过正文校验。 */
    public NoticeView {
        content = EditorialText.body(content);
    }
}
