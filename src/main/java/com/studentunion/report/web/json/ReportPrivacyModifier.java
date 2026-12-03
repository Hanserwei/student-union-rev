package com.studentunion.report.web.json;

import java.util.List;

import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

import com.studentunion.report.application.view.PersonalReport;
import com.studentunion.report.application.view.PublicReportDetail;
import com.studentunion.report.application.view.PublicReportSummary;

/** 仅对报告的可选隐私字段执行「无值时省略」约定，保留既有全局 JSON 契约。 */
final class ReportPrivacyModifier extends ValueSerializerModifier {

    @Override
    public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription.Supplier bean,
            List<BeanPropertyWriter> properties) {
        Class<?> type = bean.getBeanClass();
        String field;
        if (type == PublicReportSummary.class || type == PublicReportDetail.class) {
            field = "author";
        } else if (type == PersonalReport.class) {
            field = "rejectionReason";
        } else {
            return properties;
        }

        return properties.stream().map(property -> property.getName().equals(field)
                ? new OptionalReportProperty(property) : property).toList();
    }
}
