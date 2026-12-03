package com.studentunion.shared.security;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;

/**
 * 第一阶段预留的服务端认证端口，由 identity 的会话或 Token 校验实现接入。
 * 实现需要通过服务端校验确定稳定主体标识及领域角色，禁止直接信任客户端声明的主体或角色。
 */
@FunctionalInterface
public interface AuthPlaceholderSeam {

    /**
     * 校验当前请求中的凭据，返回已经验证的认证主体。
     *
     * @param request 当前 Servlet 请求
     * @return 已验证的 Authentication，没有提供凭据时返回空
     * @throws AuthenticationException 请求提供的凭据无法通过验证
     */
    Optional<Authentication> authenticate(HttpServletRequest request) throws AuthenticationException;
}
