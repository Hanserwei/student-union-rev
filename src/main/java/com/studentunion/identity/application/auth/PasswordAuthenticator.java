package com.studentunion.identity.application.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.studentunion.identity.domain.account.PasswordPolicy;

/** 口令验证仅返回可签发会话的稳定账号标识。 */
@Component
final class PasswordAuthenticator {
    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    PasswordAuthenticator(JdbcClient jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    /** 未知账号也执行真实的 BCrypt，防止通过响应文案与快速失败枚举账号。 */
    UUID authenticate(String username, String password) {
        // 先取得账号共享锁，再用新语句读取摘要。等待改密事务提交的登录只能看到新密码。
        Optional<UUID> candidate = jdbc.sql("""
                SELECT id FROM user_account WHERE lower(username)=lower(?) AND status='ACTIVE' FOR SHARE
                """).param(username).query(UUID.class).optional();
        Optional<String> hash = candidate.flatMap(id -> jdbc.sql("SELECT password_hash FROM user_credential WHERE user_id=?")
                .param(id).query(String.class).optional());
        boolean acceptable = PasswordPolicy.fitsBcrypt(password);
        boolean matches = passwords.matches(acceptable ? password : "", hash.orElse(dummyHash));
        if (!matches || !acceptable || hash.isEmpty()) {
            throw new BadCredentialsException("无法认证账号");
        }
        return candidate.orElseThrow();
    }
}
