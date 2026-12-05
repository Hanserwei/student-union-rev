package com.studentunion.report.domain.form;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * 填写页字段契约。建议值可用于回填，选择型字段必须使用给定选项。长度以 Unicode 字符计。
 *
 * @param name 对应提交请求中的字段名，客户端按此键回传填写结果
 * @param inputType 填写控件类型，用于区分自由文本、选择项、星级、开关或凭证列表
 * @param required 该字段是否必须由投稿人填写
 * @param minLength 字段文本或单个列表元素的最少 Unicode 码点数，空值表示未指定下限
 * @param maxLength 字段文本或单个列表元素的最多 Unicode 码点数，空值表示未指定上限
 * @param maxItems 列表字段允许提交的最多元素数，空值表示该项未设置数量上限
 * @param suggestions 可回填的推荐值。成年选择项须命中提供的选项，评分文案按一至五星排序
 */
public record ReportField(
        String name,
        String inputType,
        boolean required,
        @Nullable Integer minLength,
        @Nullable Integer maxLength,
        @Nullable Integer maxItems,
        List<String> suggestions) {
    /** 调用方不能在请求间改变共享表单字典。 */
    public ReportField {
        suggestions = List.copyOf(suggestions);
    }
}
