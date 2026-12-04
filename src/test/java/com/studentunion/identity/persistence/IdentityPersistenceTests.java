package com.studentunion.identity.persistence;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.application.admin.IdentityGovernanceService;
import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.auth.Registration;
import com.studentunion.identity.application.auth.SignedIn;
import com.studentunion.identity.application.favorite.FavoriteService;
import com.studentunion.identity.application.profile.AccountQueries;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.domain.referral.ReferralStatus;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.OpaqueTokens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker=true)
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(properties="app.identity.telegram.bot-token=integration-test-fixture")
@ActiveProfiles({"dev", "test"})
@DisplayName("PostgreSQL 身份、会话、邀请与收藏")
class IdentityPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    private static final ClientContext CLIENT = new ClientContext("127.0.0.1", null);
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    @Autowired IdentityGovernanceService governance;
    @Autowired AdminIdentityReader adminReads;
    @Autowired JdbcClient jdbc;
    @Autowired AuthService auth;
    @Autowired AccountQueries accounts;
    @Autowired SessionService sessions;
    @Autowired FavoriteService favorites;
    @Autowired Clock clock;

    @Test
    @DisplayName("大小写变体不能注册第二个账号")
    void caseInsensitiveUnique() {
        register("DemoOne");
        assertThatThrownBy(() -> register("DEMOONE")).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("密码错误、未知及停用账号返回同一认证错误")
    void loginFailures() {
        SignedIn member = register("SuspendedMember");
        jdbc.sql("UPDATE user_account SET status='SUSPENDED' WHERE id=?").param(member.user().userId()).update();
        assertThatThrownBy(() -> auth.login("unknown-user", "sample123", CLIENT))
                .isInstanceOf(BadCredentialsException.class).hasMessage("无法认证账号");
        assertThatThrownBy(() -> auth.login("SuspendedMember", "sample123", CLIENT))
                .isInstanceOf(BadCredentialsException.class).hasMessage("无法认证账号");
        assertThatThrownBy(() -> auth.login("SuspendedMember", "wrong", CLIENT))
                .isInstanceOf(BadCredentialsException.class).hasMessage("无法认证账号");
    }

    @Test
    @DisplayName("会话仅存 SHA-256 摘要且吊销后立即失效")
    void hashesAndRevokes() {
        SignedIn member = register("SessionUser");
        UUID id = member.user().userId();
        String hash = jdbc.sql("SELECT token_hash FROM user_session WHERE user_id=?").param(id).query(String.class).single();
        assertThat(hash).isEqualTo(OpaqueTokens.hash(member.sessionToken())).isNotEqualTo(member.sessionToken());
        assertThat(sessions.resolve(member.sessionToken())).isPresent();

        sessions.revoke(id, member.sessionToken());
        assertThat(sessions.resolve(member.sessionToken())).isEmpty();
    }

    @Test
    @DisplayName("已经过期的会话不再恢复主体")
    void expires() {
        SignedIn member = register("ExpiredSession");
        jdbc.sql("UPDATE user_session SET expires_at=now()-interval '1 second' WHERE user_id=?")
                .param(member.user().userId()).update();
        assertThat(sessions.resolve(member.sessionToken())).isEmpty();
    }

    @Test
    @DisplayName("停用账号的有效期内会话不再恢复主体")
    void suspendsSessions() {
        SignedIn member = register("Deactivated");
        jdbc.sql("UPDATE user_account SET status='SUSPENDED' WHERE id=?").param(member.user().userId()).update();
        assertThat(sessions.resolve(member.sessionToken())).isEmpty();
    }

    @Test
    @DisplayName("签名仅消费一次，大小写等价签名无法绕过防重放")
    void preventsReplay() throws Exception {
        Map<String, String> callback = callback("147811");
        auth.telegramLogin(callback, CLIENT);
        callback.computeIfPresent("hash", (key, value) -> value.toUpperCase(java.util.Locale.ROOT));

        assertThatThrownBy(() -> auth.telegramLogin(callback, CLIENT)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("注册同时消费回流凭据、激活邀请并登记 Modulith 发布")
    void qualifiesReferral() throws Exception {
        SignedIn inviter = register("InviteOwner");
        String inviteCode = accounts.me(inviter.user().userId()).inviteCode();
        String token = auth.telegramLogin(callback("992351"), CLIENT).pendingToken();
        assertThat(jdbc.sql("SELECT token_hash FROM telegram_pending_binding WHERE external_user_id='992351'")
                .query(String.class).single()).isEqualTo(OpaqueTokens.hash(token));

        SignedIn member = auth.register(new Registration("Invited", "sample123", "sample123", inviteCode, token, null), CLIENT);

        assertThat(accounts.me(member.user().userId()).telegram().bound()).isTrue();
        assertThat(accounts.invites(inviter.user().userId(), PageQuery.of(0)).qualifiedCount()).isOne();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM event_publication WHERE event_type LIKE '%ReferralQualifiedEvent'
                  AND serialized_event LIKE ?
                """).param("%" + member.user().userId() + "%").query(Long.class).single()).isOne();
        assertThatThrownBy(() -> auth.register(new Registration("InvitedTwice", "sample123", "sample123", null, token, null), CLIENT))
                .isInstanceOf(BusinessException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM user_account WHERE username='InvitedTwice'").query(Long.class).single()).isZero();
    }

    @Test
    @DisplayName("下架收藏不挤占页长，有效总数与列表同步更新")
    void filtersWithdrawnFavorites() {
        SignedIn member = register("FavoriteOwner");
        UUID owner = member.user().userId();
        CityCode city = new CityCode("cd");
        jdbc.sql("INSERT INTO city(code,name,site_domain) VALUES ('cd','成都','cd.test')").update();
        UUID district = UUID.randomUUID();
        jdbc.sql("INSERT INTO district(id,city_code,code,name) VALUES (?,'cd','jj','锦江')").param(district).update();
        for (String displayCode : java.util.List.of("CD1", "CD2")) {
            jdbc.sql("""
                    INSERT INTO listing(city_code,display_code,district_id,stage_name,age,publish_status,compliance_status,
                        compliance_verified_at,compliance_verified_by,published_at)
                    VALUES('cd',?,?,'公开档案',24,'PUBLISHED','VERIFIED',now(),'审核',now())
                    """).params(displayCode, district).update();
            favorites.change(owner, city, displayCode, true);
        }
        jdbc.sql("UPDATE listing SET publish_status='UNPUBLISHED',compliance_status='REVOKED' WHERE display_code='CD2'").update();

        var page = favorites.list(owner, PageQuery.of(0, 1));
        assertThat(page.totalElements()).isOne();
        assertThat(page.items()).singleElement().satisfies(card -> assertThat(card.displayCode()).isEqualTo("CD1"));
        assertThat(accounts.me(owner).favoriteCount()).isOne();
    }

    @Test
    @DisplayName("注册时待绑定的邀请在会员首次绑定后生效")
    void qualifiesOnLaterBinding() throws Exception {
        SignedIn inviter = register("LaterInviter");
        UUID inviterId = inviter.user().userId();
        String code = accounts.me(inviterId).inviteCode();
        SignedIn member = auth.register(new Registration("LaterInvitee", "sample123", "sample123", code, null, null), CLIENT);
        assertThat(accounts.invites(inviterId, PageQuery.of(0)).pendingCount()).isOne();

        auth.bindTelegram(member.user().userId(), callback("553791"));

        assertThat(accounts.invites(inviterId, PageQuery.of(0)).qualifiedCount()).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM external_identity WHERE user_id=?")
                .param(member.user().userId()).query(Long.class).single()).isOne();
    }

    @Test
    @DisplayName("通过 Telegram 标识查到受邀会员后，风控解绑保留已生效的邀请")
    void unbindKeepsReferral() throws Exception {
        UUID inviter = register("UnbindInviter").user().userId();
        String code = accounts.me(inviter).inviteCode();
        UUID invitee = auth.register(new Registration("UnbindInvitee", "sample123", "sample123", code, null, null),
                CLIENT).user().userId();
        auth.bindTelegram(invitee, callback("619825475210984563"));

        assertThat(adminReads.users("619825475210984563", AccountStatus.ACTIVE, ActorRole.MEMBER, true, null, PageQuery.of(0)).items())
                .singleElement().satisfies(row -> assertThat(row.userId()).isEqualTo(invitee));
        governance.unbindTelegram(invitee, adminReads.detail(invitee).version(), "复核解绑", ADMIN);

        assertThat(adminReads.detail(invitee).telegram().bound()).isFalse();
        assertThat(adminReads.detail(inviter).qualifiedReferralCount()).isOne();
        assertThat(adminReads.referrals(inviter, invitee, ReferralStatus.QUALIFIED, PageQuery.of(0)).items())
                .singleElement().satisfies(row -> assertThat(row.qualifiedAt()).isNotNull());
    }

    @Test
    @DisplayName("旧版本解绑不能移除刚绑定的外部身份")
    void rejectsUnbindFromStaleSnapshot() throws Exception {
        UUID id = register("StaleUnbind").user().userId();
        long priorVersion = adminReads.detail(id).version();
        auth.bindTelegram(id, callback("98765"));

        assertThatThrownBy(() -> governance.unbindTelegram(id, priorVersion, "复核", ADMIN))
                .isInstanceOf(ConflictException.class);
        assertThat(adminReads.detail(id).telegram().bound()).isTrue();
    }

    @Test
    @DisplayName("未绑定 Telegram 的账号解绑返回未找到")
    void rejectsMissingBinding() {
        UUID id = register("NeverBound").user().userId();
        long version = adminReads.detail(id).version();

        assertThatThrownBy(() -> governance.unbindTelegram(id, version, "复核", ADMIN))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private SignedIn register(String name) {
        return auth.register(new Registration(name, "sample123", "sample123", null, null, null), CLIENT);
    }

    private Map<String, String> callback(String id) throws Exception {
        String date = Long.toString(clock.instant().getEpochSecond());
        String data = "auth_date="+date+"\nfirst_name=Demo\nid="+id;
        byte[] key = MessageDigest.getInstance("SHA-256").digest("integration-test-fixture".getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        String hash = HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        return new HashMap<>(Map.of("id",id, "first_name", "Demo", "auth_date",date, "hash",hash));
    }
}
