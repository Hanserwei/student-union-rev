package com.studentunion.report.domain.form;

import java.util.HashSet;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 经服务端校验的体验内容。年龄区间必须命中成年预设，审核员仍需独立核验成年资格和授权。 */
public record ReportContent(String experienceText, int valueRating, int recommendationRating,
        @Nullable String heightLabel, String ageBracket, @Nullable String bodyTypeLabel,
        @Nullable String photoSimilarityLabel, List<String> serviceItems) {

    /** @throws BusinessException 正文、评分或任一结构化输入超出表单允许范围 */
    public ReportContent {
        experienceText = experienceText == null ? "" : experienceText.strip();
        int length = experienceText.codePointCount(0, experienceText.length());
        if (length < 10 || length > 5000) {
            throw invalid("体验正文须为 10 至 5000 字");
        }
        if (valueRating < 1 || valueRating > 5 || recommendationRating < 1 || recommendationRating > 5) {
            throw invalid("两项评分均须为 1 至 5 星");
        }
        ReportFormOptions options = ReportFormOptions.STANDARD;
        if (ageBracket == null || !options.ageBrackets().contains(ageBracket)) {
            throw invalid("请选择有效的成年年龄段");
        }
        requireOption(heightLabel, options.heightLabels());
        requireOption(bodyTypeLabel, options.bodyTypeLabels());
        requireOption(photoSimilarityLabel, options.photoSimilarityLabels());
        if (serviceItems == null || serviceItems.size() > options.serviceItems().size()
                || serviceItems.stream().anyMatch(item -> item == null || !options.serviceItems().contains(item))
                || new HashSet<>(serviceItems).size() != serviceItems.size()) {
            throw invalid("服务项目必须从预设中选择且不能重复");
        }
        serviceItems = List.copyOf(serviceItems);
    }

    private static void requireOption(@Nullable String value, List<String> allowed) {
        if (value != null && !allowed.contains(value)) {
            throw invalid("结构化资料包含未知选项");
        }
    }

    private static BusinessException invalid(String detail) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, detail);
    }
}
