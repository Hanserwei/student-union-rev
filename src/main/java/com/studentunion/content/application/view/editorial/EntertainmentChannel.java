package com.studentunion.content.application.view.editorial;

import java.util.List;

import com.studentunion.shared.domain.PageResult;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/**
 * 精选列表与同一分类的普通分页；普通条目总数只统计普通卡片。
 *
 * @param featured 当前城市和分类下的全部精选文章，按发布时间倒序展示
 * @param posts 当前分类下普通文章的分页，条数与总数均仅统计普通文章
 * @param categories 当前城市已有可见文章的分类，按分类枚举顺序展示
 */
public record EntertainmentChannel(
        List<EntertainmentCard> featured,
        PageResult<EntertainmentCard> posts,
        List<EntertainmentCategory> categories) {
}
