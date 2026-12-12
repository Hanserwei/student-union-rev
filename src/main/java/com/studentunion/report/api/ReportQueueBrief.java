package com.studentunion.report.api;

import java.time.Instant;
import java.util.UUID;

/**
 * 待审队列的投稿摘要。匿名与游客标记仅描述投稿方式，不返回作者或凭证标识。
 *
 * @param reportId 待审报告标识
 * @param listingId 关联档案的稳定标识
 * @param displayCode 关联档案在本城的当前展示编号
 * @param stageName 关联档案的当前花名
 * @param excerpt 最多 120 个 Unicode 码点的正文摘要，疑似含敏感信息时隐去
 * @param evidenceCount 投稿时绑定的私有凭证数量，范围为 0 至 9 张
 * @param anonymous 是否隐藏公开署名，游客投稿始终为真
 * @param guestSubmission 是否由游客投稿，匿名会员此项为假
 * @param createdAt 服务端受理投稿的 UTC 时刻
 * @param version 本次读取的报告版本，提交决策时须原样回传
 */
public record ReportQueueBrief(
        UUID reportId,
        UUID listingId,
        String displayCode,
        String stageName,
        String excerpt,
        int evidenceCount,
        boolean anonymous,
        boolean guestSubmission,
        Instant createdAt,
        long version) {}
