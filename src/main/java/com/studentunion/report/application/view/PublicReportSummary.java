package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 档案公开报告卡片。匿名或游客来源时省略作者字段。
 *
 * @param id 报告的稳定标识，用于定位同一份投稿
 * @param pinned 该报告在所属档案的公开列表中是否优先展示
 * @param verifiedEvidence 报告是否有经审核员确认有效的私有凭证，公开响应仅展示核验结果
 * @param publishedAt 报告本次通过审核并开始公开的 UTC 时刻
 * @param valueRating 投稿人对体验性价比给出的整数星级，范围为 1 至 5
 * @param recommendationRating 投稿人给出的推荐程度，范围为 1 至 5 星
 * @param experienceSummary 体验正文的前 120 个字符，用于报告列表摘要
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param author 经允许公开的作者昵称和头像，匿名、游客或没有可展示资料时为空
 */
public record PublicReportSummary(
        UUID id,
        boolean pinned,
        boolean verifiedEvidence,
        Instant publishedAt,
        int valueRating,
        int recommendationRating,
        String experienceSummary,
        boolean anonymous,
        @Nullable ReportAuthor author) {
}
