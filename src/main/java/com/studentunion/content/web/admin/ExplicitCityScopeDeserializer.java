package com.studentunion.content.web.admin;

import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.jdk.StringDeserializer;

/** 仅在批量写入时区分缺少字段与显式 null，防止遗漏城市条件被解释为操作全站稿件。 */
final class ExplicitCityScopeDeserializer extends StringDeserializer {
    @Override
    public Object getAbsentValue(DeserializationContext context) {
        return context.reportInputMismatch(String.class, "排序须显式提供 cityCode，全站请传 null");
    }
}
