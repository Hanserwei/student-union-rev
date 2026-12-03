package com.studentunion.content.application.view.editorial;

import java.util.List;

import com.studentunion.shared.domain.PageResult;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;

/** 精选列表与同一分类的普通分页；普通条目总数只统计普通卡片。 */
public record EntertainmentChannel(
        List<EntertainmentCard> featured, PageResult<EntertainmentCard> posts, List<EntertainmentCategory> categories) {
}
