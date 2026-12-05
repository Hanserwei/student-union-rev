package com.studentunion.content.application.view.editorial;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/**
 * 分城栏目中可见的精选或普通卡片。
 *
 * @param id 娱乐文章的稳定标识，用于定位该条内容
 * @param category 所属娱乐栏目分类，决定文章归入哪个分类筛选项
 * @param title 向读者展示的稿件标题
 * @param summary 列表卡片展示的稿件摘要
 * @param coverUrl 稿件封面的 HTTPS 地址，空值表示未配置封面
 * @param featured 是否将文章列入所属城市的精选区
 * @param publishedAt 内容进入公开展示的 UTC 起点，列表仅包含已到该时刻的稿件
 */
public record EntertainmentCard(
        UUID id,
        EntertainmentCategory category,
        String title,
        String summary,
        @Nullable String coverUrl,
        boolean featured,
        Instant publishedAt) {
}
