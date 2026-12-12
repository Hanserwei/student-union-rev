package com.studentunion.identity.persistence;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.application.IdentityAudit;
import com.studentunion.identity.application.admin.IdentityGovernanceService;
import com.studentunion.identity.application.admin.view.AdminUserDetail;
import com.studentunion.identity.application.admin.view.AdminUserSummary;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.session.IdentitySessionProperties;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.domain.account.UserAccount;
import com.studentunion.identity.domain.account.UserAccountRepository;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.security.ReviewerCityGrantLookup;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("会员治理与即时审核授权")
class IdentityGovernancePersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final CurrentUser ADMIN = actor(UUID.randomUUID(), ActorRole.ADMIN);
    private static final CityCode CQ = new CityCode("cq");
    private static final ClientContext CLIENT = new ClientContext("127.0.0.1", null);
    @Autowired
    JdbcClient jdbc;
    @Autowired
    MockMvc mvc;
    @Autowired
    IdentitySessionProperties cookies;
    @Autowired
    UserAccountRepository accounts;
    @Autowired
    IdentityGovernanceService governance;
    @Autowired
    AdminIdentityReader reads;
    @Autowired
    SessionService sessions;
    @Autowired
    ReviewCityAuthorizer authorizer;
    @Autowired
    ReviewerCityGrantLookup lookup;

    @Test
    @DisplayName("停用吊销有效会话并记录数量，启用后原 Cookie 仍然无效")
    void suspensionRevokesActiveSessions() throws Exception {
        UserAccount user = save(ActorRole.MEMBER);
        Cookie cookie = new Cookie(cookies.cookieName(), sessions.issue(user.id(), CLIENT));
        sessions.issue(user.id(), CLIENT);
        assertThat(reads.detail(user.id()).activeSessionCount()).isEqualTo(2);

        governance.suspend(user.id(), version(user), "账号复核", ADMIN);

        mvc.perform(get("/api/v1/me").cookie(cookie)).andExpect(status().isUnauthorized());
        assertThat(jdbc.sql("""
                SELECT CAST(detail_json->>'revokedSessionCount' AS integer) FROM admin_audit_log
                WHERE target_id=? AND action=?
                """)
                .params(user.id().toString(), IdentityAudit.USER_SUSPENDED.code()).query(Integer.class).single())
                .isEqualTo(2);
        AdminUserDetail suspended = reads.detail(user.id());
        assertThat(suspended.status()).isEqualTo(AccountStatus.SUSPENDED);
        assertThat(suspended.activeSessionCount()).isZero();
        governance.activate(user.id(), suspended.version(), "复核完成", ADMIN);
        mvc.perform(get("/api/v1/me").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("停用账号不能签发新会话")
    void suspendedCannotLogIn() {
        UserAccount user = save(ActorRole.MEMBER);
        governance.suspend(user.id(), version(user), "账号复核", ADMIN);

        assertThatThrownBy(() -> sessions.issue(user.id(), CLIENT)).isInstanceOf(BadCredentialsException.class);
    }

    @Test
    @DisplayName("全设备登出只统计尚有效的会话")
    void revokeAllCountsOnlyActive() {
        UserAccount user = save(ActorRole.MEMBER);
        String expired = sessions.issue(user.id(), CLIENT);
        jdbc.sql("UPDATE user_session SET expires_at=now() WHERE user_id=?").param(user.id()).update();
        String active = sessions.issue(user.id(), CLIENT);

        assertThat(governance.revokeSessions(user.id(), "设备复核", ADMIN)).isOne();

        assertThat(sessions.resolve(active)).isEmpty();
        assertThat(sessions.resolve(expired)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "roles", "revoke-all", "unbind"})
    @DisplayName("存在其他管理员时，自身账号仍不能被自己锁定")
    void cannotLockSelf(String action) {
        UserAccount self = save(ActorRole.ADMIN);
        save(ActorRole.ADMIN);
        CurrentUser actor = actor(self.id(), ActorRole.ADMIN);

        assertThatThrownBy(() -> {
            switch (action) {
                case "suspend" -> governance.suspend(self.id(), version(self), "复核", actor);
                case "roles" ->
                    governance.replaceRoles(self.id(), Set.of(ActorRole.MEMBER), version(self), "复核", actor);
                case "revoke-all" -> governance.revokeSessions(self.id(), "复核", actor);
                case "unbind" -> governance.unbindTelegram(self.id(), version(self), "复核", actor);
                default -> throw new AssertionError(action);
            }
        }).isInstanceOf(ConflictException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("其他账号不能停用或降权最后一个有效管理员")
    void protectsLastAdministrator(boolean suspend) {
        UserAccount last = save(ActorRole.ADMIN);

        assertThatThrownBy(() -> reduceAdministrator(last, ADMIN, suspend)).isInstanceOf(ConflictException.class);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("两名管理员在独立事务内同时停用和降权对方，只能有一个操作提交")
    void preventsConcurrentWriteSkew() throws Exception {
        UserAccount first = save(ActorRole.ADMIN);
        UserAccount second = save(ActorRole.ADMIN);
        CountDownLatch ready = new CountDownLatch(2);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> suspend = pool.submit(() -> attempt(ready, first, second, true));
            Future<Boolean> demote = pool.submit(() -> attempt(ready, second, first, false));

            assertThat(List.of(suspend.get(10, TimeUnit.SECONDS), demote.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(jdbc.sql("""
                    SELECT count(*) FROM user_account a JOIN user_role r ON r.user_id=a.id
                    WHERE a.id IN (?,?) AND a.status='ACTIVE' AND r.role='ADMIN'
                    """).params(first.id(), second.id()).query(Long.class).single()).isOne();
        } finally {
            jdbc.sql("DELETE FROM user_role WHERE user_id IN (?,?)").params(first.id(), second.id()).update();
            jdbc.sql("DELETE FROM user_account WHERE id IN (?,?)").params(first.id(), second.id()).update();
        }
    }

    @Test
    @DisplayName("动态分城立即生效，降权后数据库授权清空且重新授予角色不会恢复旧授权")
    void immediatelyUpdatesEffectiveReviewerCities() throws Exception {
        UserAccount reviewer = save(ActorRole.REVIEWER);
        CurrentUser actor = actor(reviewer.id(), ActorRole.REVIEWER);
        Cookie cookie = new Cookie(cookies.cookieName(), sessions.issue(reviewer.id(), CLIENT));
        enableCity();

        governance.replaceCities(reviewer.id(), Set.of(CQ), "跨城支援", ADMIN);
        assertThat(authorizer.mayReview(actor, CQ)).isTrue();
        mvc.perform(get("/api/v1/review/listings").header(CITY_HEADER, CQ.value()).cookie(cookie))
                .andExpect(status().isOk());
        assertThat(reads.detail(reviewer.id()).grantedReviewCities()).containsExactly("cq");
        governance.replaceRoles(reviewer.id(), Set.of(ActorRole.MEMBER), version(reviewer), "岗位调整", ADMIN);

        mvc.perform(get("/api/v1/review/listings").header(CITY_HEADER, CQ.value()).cookie(cookie))
                .andExpect(status().isForbidden());
        assertThat(reads.detail(reviewer.id()).grantedReviewCities()).isEmpty();
        assertThat(authorizer.mayReview(actor, CQ)).isFalse();
        governance.replaceRoles(reviewer.id(), Set.of(ActorRole.REVIEWER), reads.detail(reviewer.id()).version(),
                "重新上岗", ADMIN);
        assertThat(authorizer.mayReview(actor, CQ)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("遗留分城记录不能越过有效状态或审核员角色要求")
    void rejectsStaleGrant(boolean suspended) {
        UserAccount user = save(suspended ? ActorRole.REVIEWER : ActorRole.MEMBER);
        enableCity();
        if (suspended) {
            governance.suspend(user.id(), version(user), "停用", ADMIN);
        }
        jdbc.sql("INSERT INTO reviewer_city_grant(user_id,city_code) VALUES(?,'cq')").param(user.id()).update();

        assertThat(lookup.grantedCities(user.id())).isEmpty();
        assertThatThrownBy(() -> governance.replaceCities(user.id(), Set.of(CQ), "调配", ADMIN))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("按城市反查仅返回该城市实际动态分配的审核员")
    void filtersReviewersByAssignedCity() {
        enableCity();
        UserAccount assigned = save(ActorRole.REVIEWER);
        save(ActorRole.REVIEWER);
        governance.replaceCities(assigned.id(), Set.of(CQ), "支援", ADMIN);

        PageResult<AdminUserSummary> page = reads.users(null, null, null, null, CQ, PageQuery.of(0));
        assertThat(page.totalElements()).isOne();
        assertThat(page.items()).extracting(AdminUserSummary::userId).containsExactly(assigned.id());
    }

    @Test
    @DisplayName("分城覆盖中含有未启用城市则整个操作失败")
    void rejectsUnknownCity() {
        UserAccount reviewer = save(ActorRole.REVIEWER);
        enableCity();

        assertThatThrownBy(() -> governance.replaceCities(reviewer.id(), Set.of(CQ, new CityCode("xx")),
                "调配", ADMIN)).isInstanceOf(BusinessException.class);
        assertThat(lookup.grantedCities(reviewer.id())).isEmpty();
    }

    private boolean attempt(CountDownLatch ready, UserAccount target, UserAccount actor, boolean suspend)
            throws InterruptedException {
        ready.countDown();
        if (!ready.await(5, TimeUnit.SECONDS)) {
            throw new AssertionError("并发治理未同时就绪");
        }
        try {
            reduceAdministrator(target, actor(actor.id(), ActorRole.ADMIN), suspend);
            return true;
        } catch (ConflictException expected) {
            return false;
        }
    }

    private void reduceAdministrator(UserAccount target, CurrentUser actor, boolean suspend) {
        if (suspend) {
            governance.suspend(target.id(), version(target), "复核", actor);
        } else {
            governance.replaceRoles(target.id(), Set.of(ActorRole.MEMBER), version(target), "复核", actor);
        }
    }

    private void enableCity() {
        jdbc.sql("INSERT INTO city(code,name,site_domain) VALUES('cq','重庆','cq.test')").update();
    }

    private UserAccount save(ActorRole role) {
        UserAccount user = UserAccount.register("user" + UUID.randomUUID().toString().substring(0, 8));
        user.replaceRoles(Set.of(role));
        return accounts.save(user);
    }

    private static long version(UserAccount user) {
        return Objects.requireNonNull(user.version());
    }

    private static CurrentUser actor(UUID id, ActorRole role) {
        return new CurrentUser(id.toString(), Set.of(role));
    }
}
