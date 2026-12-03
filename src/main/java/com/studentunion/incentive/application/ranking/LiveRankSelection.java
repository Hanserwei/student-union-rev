package com.studentunion.incentive.application.ranking;

import java.util.List;

import org.jspecify.annotations.Nullable;

/** 本次读取要求的前若干名与本人名次；只在当前用例内传递，日结拥有完整名单及其排序权。 */
record LiveRankSelection(List<RankedSpeaker> leaders, @Nullable RankedSpeaker member, int scannedEligible) {}
