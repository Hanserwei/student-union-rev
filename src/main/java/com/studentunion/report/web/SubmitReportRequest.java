package com.studentunion.report.web;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.media.ReviewEvidenceClaim;
import com.studentunion.report.domain.form.ReportContent;

import static com.studentunion.report.domain.form.ReportFormOptions.MAX_LABEL_LENGTH;

/**
 * 仅接受填写页的体验及认领材料；作者、审核结论与奖励资格取自服务端。
 *
 * @param experienceText 体验正文，去除首尾空白后须为 10 至 5000 个 Unicode 码点
 * @param valueRating 投稿人对体验性价比给出的整数星级，范围为 1 至 5
 * @param recommendationRating 投稿人给出的推荐程度，范围为 1 至 5 星
 * @param weightLabel 体重的公开文字描述，最多 80 个 Unicode 码点，空值表示未填写
 * @param heightLabel 身高的公开文字描述，最多 80 个 Unicode 码点，空值表示未填写
 * @param ageBracket 投稿人填写的年龄段描述，最多 80 个 Unicode 码点，未填写时为空
 * @param bodyTypeLabel 体型文字描述，最多 80 个 Unicode 码点，空值表示未填写
 * @param photoSimilarityLabel 体验者填写的照片相似度说明，最多 80 个 Unicode 码点，空值表示未填写
 * @param serviceItems 可手填最多 16 项互不重复的服务描述，每项最多 80 个 Unicode 码点，省略时取空列表
 * @param anonymous 会员可选择隐藏署名，省略时默认具名，游客提交始终匿名
 * @param evidences 本次要认领的私有凭证，最多 9 张，空值表示不随报告提交凭证
 */
record SubmitReportRequest(
        @NotBlank String experienceText,
        @NotNull Integer valueRating,
        @NotNull Integer recommendationRating,
        @Nullable String weightLabel,
        @Nullable String heightLabel,
        @Schema(description = "选填的年龄段描述，表单建议仅供回填，空白按未填写处理。", maxLength = MAX_LABEL_LENGTH) @Nullable String ageBracket,
        @Nullable String bodyTypeLabel,
        @Nullable String photoSimilarityLabel,
        @Nullable List<@NotNull String> serviceItems,
        @Nullable Boolean anonymous,
        @Nullable List<@NotNull @Valid ReviewEvidenceClaim> evidences) {

    ReportContent content() {
        return new ReportContent(experienceText, valueRating, recommendationRating,
                heightLabel, ageBracket, bodyTypeLabel, photoSimilarityLabel,
                serviceItems == null ? List.of() : serviceItems, weightLabel);
    }

    List<ReviewEvidenceClaim> claims() {
        return evidences == null ? List.of() : List.copyOf(evidences);
    }
}
