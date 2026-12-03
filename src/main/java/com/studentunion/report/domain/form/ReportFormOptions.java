package com.studentunion.report.domain.form;

import java.util.List;

/** 供表单和领域校验共用的预设值。两个评分的辅助文案按一星至五星排列。 */
public record ReportFormOptions(List<String> heightLabels, List<String> ageBrackets, List<String> bodyTypeLabels,
        List<String> photoSimilarityLabels, List<String> serviceItems, List<String> valueRatingLabels,
        List<String> recommendationRatingLabels, int maxEvidenceCount) {

    /** 仅提供已成年人群的区间；精确匹配避免混入「未满18」或带未知后缀的自定义描述。 */
    public static final ReportFormOptions STANDARD = new ReportFormOptions(
            List.of("160cm以下", "160-169cm", "170-179cm", "180cm及以上"), List.of("18-24", "25-34", "35-44", "45+"),
            List.of("纤细", "匀称", "健壮", "丰满"), List.of("相符", "基本相符", "有差异"),
            List.of("到店体验", "场地参观", "预约咨询"), List.of("较低", "偏低", "一般", "较高", "很高"),
            List.of("不推荐", "较少推荐", "一般", "推荐", "很推荐"), 9);
}
