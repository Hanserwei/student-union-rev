package com.studentunion.report.domain.form;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** 填写页字段契约。建议值可用于回填，选择型字段必须使用给定选项。长度以 Unicode 字符计。 */
public record ReportField(String name, String inputType, boolean required, @Nullable Integer minLength,
        @Nullable Integer maxLength, @Nullable Integer maxItems, List<String> suggestions) {
    /** 调用方不能在请求间改变共享表单字典。 */
    public ReportField {
        suggestions = List.copyOf(suggestions);
    }
}
