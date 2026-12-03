package com.studentunion.shared.jdbc;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.core.convert.JdbcCustomConversions;
import org.springframework.data.jdbc.core.dialect.JdbcDialect;

import com.studentunion.shared.jdbc.converter.CityCodeReadingConverter;
import com.studentunion.shared.jdbc.converter.CityCodeWritingConverter;

/**
 * 自定义 JDBC 类型转换注册入口，在保留数据库方言转换的基础上补充领域值对象的映射。
 */
@Configuration(proxyBeanMethods = false)
public class JdbcConversionConfig {

    @Bean
    JdbcCustomConversions jdbcCustomConversions(JdbcDialect dialect) {
        return JdbcCustomConversions.of(dialect,
                List.of(new CityCodeReadingConverter(), new CityCodeWritingConverter()));
    }
}
