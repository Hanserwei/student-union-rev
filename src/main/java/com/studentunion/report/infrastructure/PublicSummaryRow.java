package com.studentunion.report.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.application.view.PublicReportSummary;
import com.studentunion.report.application.view.ReportAuthor;

/**
 * 公开候选行。visibleAuthor 是供应用层批量查找资料的内部标识，匿名记录为空。
 *
 * @param id 报告的稳定标识，用于定位同一份投稿
 * @param pinned 该报告在所属档案的公开列表中是否优先展示
 * @param verified 报告中的私有体验凭证是否经过核验，文件内容留在审核边界内
 * @param published 报告开始公开展示的 UTC 时刻
 * @param value 投稿人给出的性价比评分，范围为 1 至 5 星
 * @param recommendation 投稿人给出的推荐评分，范围为 1 至 5 星
 * @param text 查询选出的体验文本，列表取前 120 个字符，详情取完整正文
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param visibleAuthor 用于补全公开作者资料的内部账号标识，匿名或游客投稿时为空
 */
public record PublicSummaryRow(
        UUID id,
        boolean pinned,
        boolean verified,
        Instant published,
        int value,
        int recommendation,
        String text,
        boolean anonymous,
        @Nullable UUID visibleAuthor) {
    static PublicSummaryRow read(ResultSet rs) throws SQLException {
        return new PublicSummaryRow(rs.getObject("id", UUID.class), rs.getBoolean("pinned"),
                rs.getBoolean("has_verified_evidence"), rs.getTimestamp("published_at").toInstant(),
                rs.getInt("value_rating"), rs.getInt("recommendation_rating"), rs.getString("excerpt"),
                rs.getBoolean("anonymous"), rs.getObject("visible_author", UUID.class));
    }

    /** 转换为字段白名单卡片，仅接受已裁剪的作者显示资料。 */
    public PublicReportSummary project(@Nullable ReportAuthor author) {
        return new PublicReportSummary(id, pinned, verified, published, value, recommendation, text, anonymous, author);
    }
}
