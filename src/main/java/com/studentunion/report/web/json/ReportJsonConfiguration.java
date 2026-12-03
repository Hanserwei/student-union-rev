package com.studentunion.report.web.json;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.module.SimpleModule;

/** 为报告投影注册局部隐私序列化约定，也供 MVC 切片加载。 */
@Configuration(proxyBeanMethods = false)
public class ReportJsonConfiguration {

    @Bean
    SimpleModule reportPrivacyModule() {
        return new SimpleModule("ReportPrivacy").setSerializerModifier(new ReportPrivacyModifier());
    }
}
