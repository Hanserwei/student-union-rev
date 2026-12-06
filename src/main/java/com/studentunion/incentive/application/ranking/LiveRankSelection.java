package com.studentunion.incentive.application.ranking;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * 本次读取要求的前若干名与本人名次；只在当前用例内传递，日结拥有完整名单及其排序权。
 *
 * @param leaders 按当前名次顺序截取的榜单片段，最多保留调用方要求的条数
 * @param member 指定会员在本次扫描中的名次资料，未指定或未找到参榜资格时为空
 */
record LiveRankSelection(
        List<RankedSpeaker> leaders,
        @Nullable RankedSpeaker member) {}
