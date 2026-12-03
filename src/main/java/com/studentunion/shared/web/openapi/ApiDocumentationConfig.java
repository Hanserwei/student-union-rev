package com.studentunion.shared.web.openapi;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** 开发环境生成前端交付契约，生产端由已导出的版本化快照提供文档。 */
@Configuration(proxyBeanMethods = false)
@Profile("dev & !prod")
class ApiDocumentationConfig {
    @Bean
    OpenApiCustomizer browserContract(@Value("${app.identity.session.cookie-name:SU_SESSION}") String sessionCookie,
            @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping routes) {
        return api -> {
            BrowserApiDocumentation.apply(api, sessionCookie);
            RecordNullability.apply(api, routes.getHandlerMethods().values());
            AdminWriteDocumentation.apply(api);
        };
    }
}
