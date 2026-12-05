package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.application.view.LinkView;

/**
 * 通知编辑行，含完整正文、导航、展示范围及时间窗。
 *
 * @param id 通知条的稳定标识，用于定位该条内容
 * @param cityCode 稿件归属的站点代码，空值表示面向全部城市
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param content 通知的 CommonMark 正文，链接及图片须使用 HTTPS
 * @param startsAt 通知开始生效的 UTC 时刻，包含该时刻
 * @param endsAt 通知停止展示的 UTC 时刻，须晚于开始时间，不含该时刻，空值表示长期有效
 * @param enabled 是否启用通知，启用后仍须满足生效时间窗才能展示
 * @param sortOrder 展示顺序，从零开始，较小值在前
 * @param links 通知正文附带的 HTTPS 导航，按编辑顺序展示
 * @param version 此稿件的聚合版本，后续条件写入需回传此值
 */
public record AdminNotice(
        UUID id,
        @Nullable String cityCode,
        String title,
        String summary,
        String content,
        Instant startsAt,
        @Nullable Instant endsAt,
        boolean enabled,
        int sortOrder,
        List<LinkView> links,
        long version) {
}
