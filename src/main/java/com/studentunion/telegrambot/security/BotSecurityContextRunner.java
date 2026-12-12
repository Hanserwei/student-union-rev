package com.studentunion.telegrambot.security;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.web.trace.RequestIdFilter;

/** 为单次操作建立与站内会话一致的审计身份。不得将此上下文隐式传给其他线程。 */
@Component
public final class BotSecurityContextRunner {
    /**
     * 在当前线程同步执行授权后的用例。每次分配独立请求号，嵌套和异常退出均恢复外层上下文。
     * @throws RuntimeException 用例失败时原样向调用方传播
     */
    public void run(TelegramOperator operator, Runnable action) {
        CurrentUser actor = operator.actor();
        List<SimpleGrantedAuthority> authorities = actor.roles().stream()
                .map(role -> new SimpleGrantedAuthority(role.authority())).toList();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                actor.principalId(), null, authorities));

        SecurityContext previous = SecurityContextHolder.getContext();
        Map<String, String> previousMdc = MDC.getCopyOfContextMap();
        try {
            SecurityContextHolder.setContext(context);
            MDC.put(RequestIdFilter.MDC_KEY, UUID.randomUUID().toString());
            action.run();
        } finally {
            // 轮询线程会处理不同账号，连处理器自行写入的 MDC 字段也不能带入下一次分发。
            SecurityContextHolder.clearContext();
            if (previous.getAuthentication() != null) {
                SecurityContextHolder.setContext(previous);
            }
            if (previousMdc == null) {
                MDC.clear();
            } else {
                MDC.setContextMap(previousMdc);
            }
        }
    }
}
