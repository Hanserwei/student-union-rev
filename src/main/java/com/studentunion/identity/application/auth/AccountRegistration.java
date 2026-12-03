package com.studentunion.identity.application.auth;

import java.time.Clock;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.telegram.TelegramBindings;
import com.studentunion.identity.application.telegram.TelegramProofs;
import com.studentunion.identity.domain.account.UserAccount;
import com.studentunion.identity.domain.account.UserAccountRepository;
import com.studentunion.identity.domain.account.UserCredential;
import com.studentunion.identity.domain.account.UserCredentialRepository;
import com.studentunion.identity.domain.referral.UserReferral;
import com.studentunion.identity.domain.referral.UserReferralRepository;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

/** 在注册事务中创建账号、凭据与默认角色，绑定回流身份并归因邀请码。 */
@Component
final class AccountRegistration {
    private final JdbcClient jdbc;
    private final UserAccountRepository accounts;
    private final UserCredentialRepository credentials;
    private final UserReferralRepository referrals;
    private final PasswordEncoder passwords;
    private final HumanVerificationPort captcha;
    private final TelegramBindings bindings;
    private final TelegramProofs proofs;
    private final Clock clock;

    AccountRegistration(JdbcClient jdbc, UserAccountRepository accounts, UserCredentialRepository credentials,
            UserReferralRepository referrals, PasswordEncoder passwords, HumanVerificationPort captcha,
            TelegramBindings bindings, TelegramProofs proofs, Clock clock) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.credentials = credentials;
        this.referrals = referrals;
        this.passwords = passwords;
        this.captcha = captcha;
        this.bindings = bindings;
        this.proofs = proofs;
        this.clock = clock;
    }

    /** 任一凭据或邀请码无效时，注册事务会回滚所有写入。 */
    UUID create(Registration registration, ClientContext client) {
        captcha.verifyRegistration(registration.captchaToken(), client.clientIp());
        UserAccount account = UserAccount.register(registration.username());
        UUID userId = account.id();
        try {
            accounts.save(account);
        } catch (RuntimeException failure) {
            // Spring Data JDBC 对聚合动作包装数据库异常，因此检查完整因果链。
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof DuplicateKeyException) {
                    throw new ConflictException("用户名已被使用");
                }
            }
            throw failure;
        }
        credentials.save(new UserCredential(userId, passwords.encode(registration.password()), clock.instant()));
        if (registration.inviteCode() != null) {
            attributeInvite(userId, registration.inviteCode());
        }
        if (registration.pendingTelegramToken() != null) {
            bindings.bind(userId, proofs.consume(registration.pendingTelegramToken()));
        }
        return userId;
    }

    private void attributeInvite(UUID invitee, String code) {
        UUID inviter = jdbc.sql("SELECT id FROM user_account WHERE invite_code=? AND status='ACTIVE'")
                .param(code).query(UUID.class).optional().orElseThrow(() -> new BusinessException("邀请码无效"));
        referrals.save(UserReferral.pending(inviter, invitee, code));
    }

}
