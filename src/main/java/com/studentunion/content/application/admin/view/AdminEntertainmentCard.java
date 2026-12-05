package com.studentunion.content.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/**
 * 娱乐文章的运营列表行，包含尚未公开的版本与生效时间。
 *
 * @param id 娱乐文章的稳定标识，用于定位该条内容
 * @param cityCode 娱乐文章归属的站点代码，栏目按该城筛选
 * @param category 所属娱乐栏目分类，决定文章归入哪个分类筛选项
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param coverUrl 稿件封面的 HTTPS 地址，空值表示未配置封面
 * @param featured 是否将文章列入所属城市的精选区
 * @param publishStatus 稿件当前处于草稿、已发布或已下架的状态
 * @param publishedAt 稿件公开生效的 UTC 时刻，空值表示尚无发布安排，下架保留原生效时刻
 * @param version 此稿件的聚合版本，后续条件写入需回传此值
 */
public record AdminEntertainmentCard(
        UUID id,
        String cityCode,
        EntertainmentCategory category,
        String title,
        String summary,
        @Nullable String coverUrl,
        boolean featured,
        PublishStatus publishStatus,
        @Nullable Instant publishedAt,
        long version) {
}
