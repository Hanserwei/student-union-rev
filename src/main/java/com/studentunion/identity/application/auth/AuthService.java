package com.studentunion.identity.application.auth;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.identity.application.profile.AccountQueries;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.identity.application.telegram.TelegramBindings;
import com.studentunion.identity.application.telegram.TelegramProfile;
import com.studentunion.identity.application.telegram.TelegramProofs;

/** 编排注册与不同认证方式的会话签发。外部授权证明先独立核销，再执行登录或绑定操作。 */
@Service
public class AuthService {
    private final TransactionTemplate transactions;
    private final HumanVerificationPort challenge;
    private final AccountRegistration registrations;
    private final PasswordAuthenticator passwords;
    private final TelegramBindings bindings;
    private final TelegramProofs proofs;
    private final SessionService sessions;
    private final AccountQueries profiles;

    AuthService(AccountRegistration registrations, PasswordAuthenticator passwords, TelegramBindings bindings,
            TelegramProofs proofs, SessionService sessions, AccountQueries profiles, TransactionTemplate transactions,
            HumanVerificationPort challenge) {
        this.registrations = registrations;
        this.passwords = passwords;
        this.bindings = bindings;
        this.proofs = proofs;
        this.sessions = sessions;
        this.profiles = profiles;
        this.transactions = transactions;
        this.challenge = challenge;
    }

    /** 绑定令牌、验证服务或邀请码无效时整个注册回滚，大小写用户名竞争映射为冲突。 */
    public SignedIn register(Registration registration, ClientContext client) {
        // 外部验证的网络等待不占用数据库连接。账号、邀请及首个会话仍在同一事务提交。
        challenge.verifyRegistration(registration.captchaToken(), client.clientIp());
        return Objects
                .requireNonNull(transactions.execute(status -> signIn(registrations.create(registration), client)));
    }

    /** 不存在、口令错误或停用都以相同的认证错误结束。 */
    @Transactional
    public SignedIn login(String username, String password, ClientContext client) {
        UUID userId = passwords.authenticate(username, password);
        return signIn(userId, client);
    }

    /** 已关联的有效账号直接登录；未知外部身份仅签发短时注册回流凭据。 */
    public TelegramSignIn telegramLogin(Map<String, String> payload, ClientContext client) {
        TelegramProfile profile = proofs.verifyOnce(payload);
        Optional<UUID> owner = bindings.owner(profile.externalUserId());
        if (owner.isEmpty()) {
            return new TelegramSignIn(null, proofs.issuePending(profile), profile);
        }
        SignedIn signedIn = Objects.requireNonNull(transactions.execute(status -> {
            // 签发持有账号共享锁。在同一事务重新确认外部归属，解绑若先提交则回滚这次会话。
            SignedIn candidate = signIn(owner.orElseThrow(), client);
            if (!bindings.owner(profile.externalUserId()).equals(owner)) {
                throw new BadCredentialsException("无法认证账号");
            }
            bindings.refreshPhoto(owner.orElseThrow(), profile);
            return candidate;
        }));
        return new TelegramSignIn(signedIn, null, null);
    }

    /** 绑定失败也会消费已使用的回调，重放核销与归属变更顺序执行，避免嵌套占用数据库连接。 */
    public void bindTelegram(UUID userId, Map<String, String> payload) {
        TelegramProfile profile = proofs.verifyOnce(payload);
        bindings.bind(userId, profile);
    }

    private SignedIn signIn(UUID userId, ClientContext client) {
        return new SignedIn(sessions.issue(userId, client), profiles.summary(userId));
    }
}
