package com.studentunion.report.domain.form;

import java.util.List;

/**
 * 供表单和领域校验共用的预设值。两个评分的辅助文案按一星至五星排列。
 *
 * @param heightLabels 身高描述的回填建议，投稿人也可自行填写文字
 * @param ageBrackets 年龄段的回填建议，允许省略或手填其他描述
 * @param bodyTypeLabels 体型描述的回填建议，支持手填其他合规描述
 * @param photoSimilarityLabels 照片相似程度的回填建议，支持手填
 * @param serviceItems 服务项目的回填建议，可另外录入符合长度与数量要求的项目
 * @param valueRatingLabels 性价比评分的五档提示文字，依次对应一至五星
 * @param recommendationRatingLabels 推荐程度的五档提示文字，依次对应一至五星
 * @param maxEvidenceCount 单篇可认领的审核凭证数量上限，单位为张
 * @param weightLabels 体重描述的回填建议，支持手填
 * @param maxLabelLength 单项结构化文本输入的长度上限，单位为 Unicode 码点
 * @param maxServiceItems 单篇报告可提交的不同服务项目数量上限
 * @param minExperienceLength 去除首尾空白后体验正文所需的最少 Unicode 码点数
 * @param maxExperienceLength 去除首尾空白后体验正文允许的最多 Unicode 码点数
 */
public record ReportFormOptions(
        List<String> heightLabels,
        List<String> ageBrackets,
        List<String> bodyTypeLabels,
        List<String> photoSimilarityLabels,
        List<String> serviceItems,
        List<String> valueRatingLabels,
        List<String> recommendationRatingLabels,
        int maxEvidenceCount,
        List<String> weightLabels,
        int maxLabelLength,
        int maxServiceItems,
        int minExperienceLength,
        int maxExperienceLength) {
    /** 可手填的单行项目按 Unicode 码点计长。 */
    public static final int MAX_LABEL_LENGTH = 80;
    /** 服务项目去重后的录入上限。 */
    public static final int MAX_SERVICE_ITEMS = 16;
    /** 正文的最短有效长度。 */
    public static final int MIN_EXPERIENCE_LENGTH = 10;
    /** 公开与待审正文共用的最大长度。 */
    public static final int MAX_EXPERIENCE_LENGTH = 5000;

    /** 文本建议仅供回填，调整建议时仍可读取和提交历史值。 */
    public static final ReportFormOptions STANDARD = new ReportFormOptions(
            List.of("160cm以下", "160-169cm", "170-179cm", "180cm及以上"),
            List.of("24岁及以下", "25-34", "35-44", "45+"),
            List.of("纤细", "匀称", "健壮", "丰满"),
            List.of("相符", "基本相符", "有差异"),
            List.of("到店体验", "场地参观", "预约咨询"),
            List.of("较低", "偏低", "一般", "较高", "很高"),
            List.of("不推荐", "较少推荐", "一般", "推荐", "很推荐"),
            9,
            List.of("50kg以下", "50-59kg", "60-69kg", "70kg及以上"),
            MAX_LABEL_LENGTH,
            MAX_SERVICE_ITEMS,
            MIN_EXPERIENCE_LENGTH,
            MAX_EXPERIENCE_LENGTH);

    /** 字段名与提交 DTO 一致。文本型允许手填，评分按选项顺序取一至五星。 */
    public List<ReportField> getFields() {
        return List.of(
                new ReportField("experienceText", "textarea", true, minExperienceLength, maxExperienceLength, null,
                        List.of()),
                text("ageBracket", ageBrackets),
                text("heightLabel", heightLabels),
                text("weightLabel", weightLabels),
                text("bodyTypeLabel", bodyTypeLabels),
                text("photoSimilarityLabel", photoSimilarityLabels),
                new ReportField("serviceItems", "text-list", false, 1, maxLabelLength, maxServiceItems, serviceItems),
                new ReportField("valueRating", "rating", true, null, null, null, valueRatingLabels),
                new ReportField("recommendationRating", "rating", true, null, null, null, recommendationRatingLabels),
                new ReportField("anonymous", "switch", false, null, null, null, List.of()),
                new ReportField("evidences", "image-list", false, null, null, maxEvidenceCount, List.of()));
    }

    private ReportField text(String name, List<String> suggestions) {
        return new ReportField(name, "text", false, null, maxLabelLength, null, suggestions);
    }
}
