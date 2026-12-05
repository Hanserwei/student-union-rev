package com.studentunion.catalog.web.review;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.listing.ReviewFindings;

/**
 * 所有核验项均须明确作答，任一否定结论由领域拒绝核验。
 *
 * @param adultVerified 审核人员是否已独立核实所有相关主体均已成年
 * @param contentLawful 审核人员是否确认本版内容合法
 * @param publicationAuthorized 审核人员是否确认已取得本版资料公开所需授权
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 * @param note 随通过核验的决策写入后台审计的备注，未填写时为空
 */
record ListingVerificationRequest(
        @NotNull Boolean adultVerified,
        @NotNull Boolean contentLawful,
        @NotNull Boolean publicationAuthorized,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String note) {

    ReviewFindings findings() {
        return new ReviewFindings(adultVerified, contentLawful, publicationAuthorized);
    }
}
