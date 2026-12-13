package com.studentunion.shared.jdbc;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jdbc.repository.config.EnableJdbcAuditing;

import com.studentunion.shared.security.CurrentUserResolver;

/**
 * JDBC 聚合的审计配置，使用共享时钟和服务端认证主体记录审计元数据。
 * 匿名请求及无请求主体的后台操作统一使用 system 审计标识。
 */
@Configuration(proxyBeanMethods = false)
@EnableJdbcAuditing(auditorAwareRef = "auditorAware", dateTimeProviderRef = "auditingDateTimeProvider")
public class JdbcAuditingConfig {

    @Bean
    DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(clock.instant());
    }

    @Bean
    AuditorAware<String> auditorAware(CurrentUserResolver currentUsers) {
        return () -> Optional.of(BackgroundAuditor
                .currentOr(Objects.requireNonNullElse(currentUsers.resolve().principalId(), "system")));
    }
}
