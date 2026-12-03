package com.studentunion.identity.application.auth;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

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
        Optional<CredentialCheck> candidate = jdbc.sql("""
                SELECT a.id,a.status,c.password_hash FROM user_account a JOIN user_credential c ON c.user_id=a.id
                WHERE lower(a.username)=lower(?)
                """).param(username).query((rs, i) -> new CredentialCheck(rs.getObject(1, UUID.class),
                        rs.getString(2), rs.getString(3))).optional();
        boolean acceptable = password.getBytes(StandardCharsets.UTF_8).length <= 72;
        boolean matches = passwords.matches(acceptable ? password : "", candidate.map(CredentialCheck::hash).orElse(dummyHash));
        if (!matches || !acceptable || candidate.isEmpty() || !"ACTIVE".equals(candidate.get().status())) {
            throw new BadCredentialsException("无法认证账号");
        }
        return candidate.get().id();
    }

    private record CredentialCheck(UUID id, String status, String hash) {
        @Override
        public String toString() {
            return "CredentialCheck[redacted]";
        }
    }
}
