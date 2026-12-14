package com.studentunion.shared.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.test.context.support.WithSecurityContext;

import com.studentunion.shared.domain.ActorRole;

/** 用领域角色构造模拟登录主体，允许测试按审计或资源归属指定账号。 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@WithSecurityContext(factory = ActorSecurityContextFactory.class)
public @interface WithActor {
    /** 本用例需要的已认证角色。 */
    ActorRole value();

    /** 模拟账号的站内主体标识。 */
    String username() default "00000000-0000-0000-0000-000000000001";
}
