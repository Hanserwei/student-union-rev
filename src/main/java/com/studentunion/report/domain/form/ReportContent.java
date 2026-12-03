package com.studentunion.report.domain.form;

import java.util.HashSet;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 经服务端校验的体验内容。年龄区间必须命中成年预设，审核员仍需独立核验成年资格和授权。 */
public record ReportContent(String experienceText, int valueRating, int recommendationRating,
        @Nullable String heightLabel, String ageBracket, @Nullable String bodyTypeLabel,
        @Nullable String photoSimilarityLabel, List<String> serviceItems, @Nullable String weightLabel) {

    /** 兼容尚未填写体重的旧调用方。 */
    public ReportContent(String experienceText, int valueRating, int recommendationRating,
            @Nullable String heightLabel, String ageBracket, @Nullable String bodyTypeLabel,
            @Nullable String photoSimilarityLabel, List<String> serviceItems) {
        this(experienceText, valueRating, recommendationRating, heightLabel, ageBracket, bodyTypeLabel,
                photoSimilarityLabel, serviceItems, null);
    }

    /** @throws BusinessException 正文、评分或任一结构化输入超出表单允许范围 */
    public ReportContent {
        experienceText = experienceText == null ? "" : experienceText.strip();
        int length = experienceText.codePointCount(0, experienceText.length());
        if (length < ReportFormOptions.MIN_EXPERIENCE_LENGTH || length > ReportFormOptions.MAX_EXPERIENCE_LENGTH) {
            throw invalid("体验正文须为 10 至 5000 字");
        }
        if (valueRating < 1 || valueRating > 5 || recommendationRating < 1 || recommendationRating > 5) {
            throw invalid("两项评分均须为 1 至 5 星");
        }
        ReportFormOptions options = ReportFormOptions.STANDARD;
        if (ageBracket == null || !options.ageBrackets().contains(ageBracket)) {
            throw invalid("请选择有效的成年年龄段");
        }
        heightLabel = optionalLabel(heightLabel);
        weightLabel = optionalLabel(weightLabel);
        bodyTypeLabel = optionalLabel(bodyTypeLabel);
        photoSimilarityLabel = optionalLabel(photoSimilarityLabel);
        if (serviceItems == null || serviceItems.size() > ReportFormOptions.MAX_SERVICE_ITEMS) {
            throw invalid("服务项目超出数量上限");
        }
        serviceItems = serviceItems.stream().map(ReportContent::requireLabel).toList();
        if (new HashSet<>(serviceItems).size() != serviceItems.size()) {
            throw invalid("请移除重复的服务项目");
        }
    }

    private static @Nullable String optionalLabel(@Nullable String value) {
        return value == null || value.isBlank() ? null : requireLabel(value);
    }

    private static String requireLabel(@Nullable String value) {
        if (value == null || value.isBlank()) {
            throw invalid("描述不能为空");
        }
        String label = value.strip();
        if (label.codePointCount(0, label.length()) > ReportFormOptions.MAX_LABEL_LENGTH
                || label.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid("描述过长或包含控制字符");
        }
        return label;
    }

    private static BusinessException invalid(String detail) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, detail);
    }
}
