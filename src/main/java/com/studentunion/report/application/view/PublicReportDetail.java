package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 经档案和报告双重可见性检查的公开详情，私有凭证与审核反馈均不进入响应。
 *
 * @param id 报告的稳定标识，用于定位同一份投稿
 * @param listing 已核实当前城市公开可见的关联档案导航资料
 * @param pinned 该报告在所属档案的公开列表中是否优先展示
 * @param verifiedEvidence 报告是否有经审核员确认有效的私有凭证，公开响应仅展示核验结果
 * @param publishedAt 报告本次通过审核并开始公开的 UTC 时刻
 * @param valueRating 投稿人对体验性价比给出的整数星级，范围为 1 至 5
 * @param recommendationRating 投稿人给出的推荐程度，范围为 1 至 5 星
 * @param experienceText 体验正文，去除首尾空白后须为 10 至 5000 个 Unicode 码点
 * @param heightLabel 身高的公开文字描述，最多 80 个 Unicode 码点，空值表示未填写
 * @param ageBracket 投稿人填写的年龄段描述，最多 80 个 Unicode 码点，未填写时为空
 * @param bodyTypeLabel 体型文字描述，最多 80 个 Unicode 码点，空值表示未填写
 * @param photoSimilarityLabel 体验者填写的照片相似度说明，最多 80 个 Unicode 码点，空值表示未填写
 * @param serviceItems 投稿人填写的服务项目，最多 16 个，每项最多 80 个 Unicode 码点，项目不得重复
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param author 经允许公开的作者昵称和头像，匿名、游客或没有可展示资料时为空
 * @param weightLabel 体重的公开文字描述，最多 80 个 Unicode 码点，空值表示未填写
 * @param verification 允许公开的核验时间与署名，不包含审核账号或私有凭证
 */
public record PublicReportDetail(
        UUID id,
        ReportListing listing,
        boolean pinned,
        boolean verifiedEvidence,
        Instant publishedAt,
        int valueRating,
        int recommendationRating,
        String experienceText,
        @Nullable String heightLabel,
        @Nullable String ageBracket,
        @Nullable String bodyTypeLabel,
        @Nullable String photoSimilarityLabel,
        List<String> serviceItems,
        boolean anonymous,
        @Nullable ReportAuthor author,
        @Nullable String weightLabel,
        PublicVerification verification) {
}
