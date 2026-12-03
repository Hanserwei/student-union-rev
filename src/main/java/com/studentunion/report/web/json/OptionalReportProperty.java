package com.studentunion.report.web.json;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.BeanPropertyWriter;

/** 省略空属性本身，让匿名报告的 JSON 对象没有作者键。 */
final class OptionalReportProperty extends BeanPropertyWriter {
    OptionalReportProperty(BeanPropertyWriter source) {
        super(source);
    }

    @Override
    public void serializeAsProperty(Object bean, JsonGenerator generator, SerializationContext context) throws Exception {
        if (get(bean) != null) {
            super.serializeAsProperty(bean, generator, context);
        }
    }
}
