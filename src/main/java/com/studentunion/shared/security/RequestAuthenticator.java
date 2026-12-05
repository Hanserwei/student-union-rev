package com.studentunion.shared.security;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;

/**
 * 服务端认证接入端口，使用经验证的稳定主体标识及当前领域角色建立请求身份。
 */
@FunctionalInterface
public interface RequestAuthenticator {

    /**
     * 校验当前请求中的凭据，返回已经验证的认证主体。
     *
     * @param request 当前 Servlet 请求
     * @return 已验证的 Authentication。没有有效会话时返回空，使公开资源和登录入口继续按匿名处理
     * @throws AuthenticationException 需要立即终止本次请求并返回 401 时
     */
    Optional<Authentication> authenticate(HttpServletRequest request) throws AuthenticationException;
}
