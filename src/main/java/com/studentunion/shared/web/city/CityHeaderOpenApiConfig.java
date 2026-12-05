package com.studentunion.shared.web.city;

import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.studentunion.shared.domain.PublicMediaUrl;

/** 在开发文档中公开由过滤器读取的城市头，支持直接在 Swagger UI 切换站点。 */
@Configuration(proxyBeanMethods = false)
@Profile("dev & !prod")
class CityHeaderOpenApiConfig {

    @Bean
    OpenApiCustomizer cityHeaderDocumentation() {
        return api -> api.getPaths().forEach((path, item) -> {
            if (path.startsWith("/api/v1/") && !path.startsWith("/api/v1/admin/")
                    && !path.equals("/api/v1/review/cities") && !path.startsWith("/api/v1/review/cities/")
                    && !path.equals(PublicMediaUrl.LOCAL_ROUTE)) {
                item.addParametersItem(new HeaderParameter().name(CityContextResolver.CITY_HEADER)
                        .description("城市路由代码。联调种子支持 cd 和 cq，留空使用域名映射或默认城市。")
                        .schema(new StringSchema().example("cd")));
            }
        });
    }
}
