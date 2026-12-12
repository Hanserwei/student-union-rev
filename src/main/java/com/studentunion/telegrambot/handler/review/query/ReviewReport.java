package com.studentunion.telegrambot.handler.review.query;

import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.shared.domain.CityCode;

/**
 * 审核与运营共用的报告快照。城市来自通过对象归属校验的那次查询。
 *
 * @param city 操作者获准审核且报告实际所属的城市
 * @param detail 不含作者身份或凭证引用的报告摘要
 */
public record ReviewReport(CityCode city, ReportReviewSnapshot detail) {

    /** 只有已通过且合规结论仍然有效的报告允许撤销合规或更改置顶。 */
    public boolean isCompliant() {
        return "APPROVED".equals(detail.reviewStatus()) && "VERIFIED".equals(detail.complianceStatus());
    }
}
