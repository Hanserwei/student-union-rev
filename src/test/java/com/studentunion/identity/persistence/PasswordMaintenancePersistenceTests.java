package com.studentunion.identity.persistence;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.application.IdentityAudit;
import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.auth.Registration;
import com.studentunion.identity.application.auth.SignedIn;
import com.studentunion.identity.application.password.PasswordMaintenance;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ErrorCode;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ActiveProfiles("test")
@DisplayName("密码变更、会话吊销与审计的事务边界")
class PasswordMaintenancePersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final String OLD = "Original123";
    private static final String NEW = "Replacement123";
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final ClientContext CLIENT = new ClientContext("127.0.0.1", null);
    @Autowired
    AuthService auth;
    @Autowired
    PasswordMaintenance passwords;
    @Autowired
    SessionService sessions;
    @Autowired
    AdminIdentityReader users;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate transactions;

    @Test
    @DisplayName("本人改密保留当前设备、吊销其他设备并刷新凭据时间")
    void keepsCurrentDevice() {
        SignedIn owner = register("PasswordOwner");
        UUID id = owner.user().userId();
        String other = sessions.issue(id, CLIENT);
        jdbc.sql("UPDATE user_credential SET password_updated_at='2020-01-01' WHERE user_id=?").param(id).update();

        passwords.change(id, owner.sessionToken(), OLD, NEW, NEW);

        assertThat(sessions.resolve(owner.sessionToken())).isPresent();
        assertThat(sessions.resolve(other)).isEmpty();
        assertThat(auth.login("PasswordOwner", NEW, CLIENT).user().userId()).isEqualTo(id);
        assertThatThrownBy(() -> auth.login("PasswordOwner", OLD, CLIENT)).isInstanceOf(BadCredentialsException.class);
        assertThat(jdbc.sql("SELECT password_updated_at>'2020-01-01' FROM user_credential WHERE user_id=?")
                .param(id).query(Boolean.class).single()).isTrue();
    }

    @Test
    @DisplayName("本人旧密码错误返回 BUSINESS_ERROR 并保留其他设备")
    void rejectsWrongPassword() {
        SignedIn owner = register("WrongPassword");
        String other = sessions.issue(owner.user().userId(), CLIENT);

        assertThatThrownBy(() -> passwords.change(owner.user().userId(), owner.sessionToken(), "Incorrect", NEW, NEW))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.BUSINESS_ERROR));
        assertThat(sessions.resolve(other)).isPresent();
    }

    @ParameterizedTest
    @CsvSource({"Original123,Original123", "Replacement123,Different123"})
    @DisplayName("新密码与旧密码相同或确认不一致均拒绝变更")
    void rejectsReuseAndMismatch(String password, String confirmation) {
        SignedIn owner = register("Invalid" + UUID.randomUUID().toString().substring(0, 8));

        assertThatThrownBy(
                () -> passwords.change(owner.user().userId(), owner.sessionToken(), OLD, password, confirmation))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("管理员重置推进账号版本、吊销全部设备，永久审计只含获准字段")
    void resetAuditsAndRevokes() {
        SignedIn target = register("ResetTarget");
        UUID id = target.user().userId();
        String other = sessions.issue(id, CLIENT);
        long version = users.detail(id).version();

        int revoked = passwords.reset(id, NEW, version, "误贴 " + NEW, ADMIN);

        assertThat(revoked).isEqualTo(2);
        assertThat(sessions.resolve(target.sessionToken())).isEmpty();
        assertThat(sessions.resolve(other)).isEmpty();
        assertThat(users.detail(id).version()).isEqualTo(version + 1);
        assertThat(jdbc.sql("""
                SELECT detail_json=jsonb_build_object('version', CAST(? AS bigint), 'revokedSessionCount', 2)
                    AND strpos(reason, ?)=0 FROM admin_audit_log WHERE action=? AND target_id=?
                """)
                .params(version + 1, NEW, IdentityAudit.USER_PASSWORD_RESET.code(), id.toString()).query(Boolean.class)
                .single()).isTrue();
        assertThat(auth.login("ResetTarget", NEW, CLIENT).user().userId()).isEqualTo(id);
    }

    @Test
    @DisplayName("管理员重置本人或使用旧版本均返回冲突")
    void rejectsSelfAndStaleVersion() {
        SignedIn target = register("StaleReset");
        UUID id = target.user().userId();
        long version = users.detail(id).version();
        CurrentUser self = new CurrentUser(id.toString(), Set.of(ActorRole.ADMIN));

        assertThatThrownBy(() -> passwords.reset(id, NEW, version, "误操作", self)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> passwords.reset(id, NEW, version + 1, "版本变化", ADMIN))
                .isInstanceOf(ConflictException.class);
        assertThat(sessions.resolve(target.sessionToken())).isPresent();
    }

    @Test
    @DisplayName("重置期间用旧密登录的事务在账号锁释放后重新读取凭据")
    void waitingLoginCannotUsePreviousPassword() throws Exception {
        SignedIn target = register("OverlappingLogin");
        UUID id = target.user().userId();
        long version = users.detail(id).version();
        CompletableFuture<Integer> loginPid = new CompletableFuture<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> login = Objects.requireNonNull(transactions.execute(status -> {
                passwords.reset(id, NEW, version, "设备遗失", ADMIN);
                Future<?> attempt = pool
                        .submit(() -> assertThatThrownBy(() -> transactions.executeWithoutResult(ignored -> {
                            loginPid.complete(jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single());
                            auth.login("OverlappingLogin", OLD, CLIENT);
                        })).isInstanceOf(BadCredentialsException.class));
                // 必须观察到登录已等待重置事务，避免线程调度让测试退化为顺序登录。
                await().pollInSameThread().atMost(5, TimeUnit.SECONDS).until(() -> loginPid.isDone() &&
                        jdbc.sql("SELECT pg_backend_pid()=ANY(pg_blocking_pids(?))")
                                .param(loginPid.join()).query(Boolean.class).single());
                return attempt;
            }));
            login.get(10, TimeUnit.SECONDS);
        }
        assertThat(users.detail(id).activeSessionCount()).isZero();
    }

    private SignedIn register(String username) {
        return auth.register(new Registration(username, OLD, OLD, null, null, null), CLIENT);
    }
}
