package com.studentunion.telegrambot.security;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.trace.RequestIdFilter;

import static com.studentunion.shared.web.trace.RequestIdFilter.MDC_KEY;
import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Telegram 操作者与审计上下文")
class BotSecurityContextRunnerTests {
    private final BotSecurityContextRunner runner = new BotSecurityContextRunner();
    private final CurrentUserResolver users = new CurrentUserResolver(new AuthenticationTrustResolverImpl());

    @AfterEach
    void release() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    @DisplayName("站内 UUID 与全部角色可供审计，结束后清除主体与处理器日志字段")
    void usesVerifiedActor() {
        TelegramOperator operator = operator(123);
        runner.run(operator, () -> {
            assertThat(users.resolve()).isEqualTo(operator.actor());
            String id = MDC.get(MDC_KEY);
            assertThat(UUID.fromString(id).toString()).isEqualTo(RequestIdFilter.currentOrNew());
            MDC.put("extra", "private");
        });

        assertThat(users.resolve().isGuest()).isTrue();
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    @DisplayName("嵌套调用抛错后恢复原主体、追踪标识与日志字段")
    void restoresAfterException() {
        TelegramOperator outer = operator(123);
        TelegramOperator inner = operator(456);
        runner.run(outer, () -> {
            SecurityContext previous = SecurityContextHolder.getContext();
            String trace = MDC.get(MDC_KEY);
            MDC.put("source", "outer");

            assertThatThrownBy(() -> runner.run(inner, () -> {
                assertThat(users.resolve()).isEqualTo(inner.actor());
                assertThat(MDC.get(MDC_KEY)).isNotEqualTo(trace);
                MDC.clear();
                throw new IllegalStateException("测试中断");
            })).isInstanceOf(IllegalStateException.class);

            assertThat(SecurityContextHolder.getContext()).isSameAs(previous);
            assertThat(users.resolve()).isEqualTo(outer.actor());
            assertThat(MDC.get(MDC_KEY)).isEqualTo(trace);
            assertThat(MDC.get("source")).isEqualTo("outer");
        });
    }
}
