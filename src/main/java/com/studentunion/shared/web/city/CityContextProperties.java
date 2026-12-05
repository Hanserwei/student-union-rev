package com.studentunion.shared.web.city;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 城市路由的部署配置，域名映射键为完整请求域名。
 * 配置由城市解析器在初始化时转换为经过校验的 CityCode。
 *
 * @param defaultCity 请求头与域名均未指定城市时使用的代码，YAML 默认 cd
 * @param cityDomains 完整请求主机名到城市代码的路由映射，空值表示未配置域名映射
 */
@ConfigurationProperties("app")
public record CityContextProperties(String defaultCity, @Nullable Map<String, String> cityDomains) {
}
