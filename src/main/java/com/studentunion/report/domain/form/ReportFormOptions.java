package com.studentunion.report.domain.form;

import java.util.List;

/** 供表单和领域校验共用的预设值。两个评分的辅助文案按一星至五星排列。 */
public record ReportFormOptions(List<String> heightLabels, List<String> ageBrackets, List<String> bodyTypeLabels,
        List<String> photoSimilarityLabels, List<String> serviceItems, List<String> valueRatingLabels,
        List<String> recommendationRatingLabels, int maxEvidenceCount, List<String> weightLabels,
        int maxLabelLength, int maxServiceItems, int minExperienceLength, int maxExperienceLength) {
    /** 可手填的单行项目按 Unicode 字符计长，年龄仍仅接受已成年区间。 */
    public static final int MAX_LABEL_LENGTH = 80;
    /** 服务项目去重后的录入上限。 */
    public static final int MAX_SERVICE_ITEMS = 16;
    /** 正文的最短有效长度。 */
    public static final int MIN_EXPERIENCE_LENGTH = 10;
    /** 公开与待审正文共用的最大长度。 */
    public static final int MAX_EXPERIENCE_LENGTH = 5000;

    /** 键与提交 DTO 一致；文本型允许手填，单选型仅接受选项，评分按选项顺序取一至五星。 */
    public List<ReportField> getFields() {
        return List.of(
                new ReportField("experienceText", "textarea", true, minExperienceLength, maxExperienceLength, null, List.of()),
                new ReportField("ageBracket", "select", true, null, null, null, ageBrackets),
                text("heightLabel", heightLabels), text("weightLabel", weightLabels), text("bodyTypeLabel", bodyTypeLabels),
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

    /** 仅提供已成年人群的区间；精确匹配避免混入「未满18」或带未知后缀的自定义描述。 */
    public static final ReportFormOptions STANDARD = new ReportFormOptions(
            List.of("160cm以下", "160-169cm", "170-179cm", "180cm及以上"), List.of("18-24", "25-34", "35-44", "45+"),
            List.of("纤细", "匀称", "健壮", "丰满"), List.of("相符", "基本相符", "有差异"),
            List.of("到店体验", "场地参观", "预约咨询"), List.of("较低", "偏低", "一般", "较高", "很高"),
            List.of("不推荐", "较少推荐", "一般", "推荐", "很推荐"), 9,
            List.of("50kg以下", "50-59kg", "60-69kg", "70kg及以上"), MAX_LABEL_LENGTH, MAX_SERVICE_ITEMS,
            MIN_EXPERIENCE_LENGTH, MAX_EXPERIENCE_LENGTH);
}
