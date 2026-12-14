package com.studentunion.identity.persistence;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Telegram 操作员实时绑定与通知范围")
class TelegramOperatorLookupPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    JdbcClient jdbc;
    @Autowired
    TelegramOperatorLookup lookup;

    @Test
    @DisplayName("按大整数外部标识查询站内名称和完整角色，撤权后立即失效")
    void exposesCurrentRoles() {
        long telegramId = 4_567_891_234L;
        UUID id = account(telegramId, ActorRole.MEMBER, ActorRole.REVIEWER);
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.MEMBER, ActorRole.REVIEWER));

        assertThat(lookup.findActiveOperator(telegramId))
                .contains(new TelegramOperator(id, "user" + telegramId, "站内昵称", actor, telegramId));

        jdbc.sql("DELETE FROM user_role WHERE user_id = ? AND role = ?")
                .params(id, ActorRole.REVIEWER.roleName()).update();
        assertThat(lookup.findActiveOperator(telegramId)).isEmpty();
    }

    @Test
    @DisplayName("停用或解除绑定的操作员无法执行命令或接收通知")
    void ignoresSuspendedAndUnbound() {
        UUID suspended = account(12, ActorRole.ADMIN);
        UUID unbound = account(22, ActorRole.ADMIN);
        jdbc.sql("UPDATE user_account SET status = 'SUSPENDED' WHERE id = ?").param(suspended).update();
        jdbc.sql("DELETE FROM external_identity WHERE user_id = ?").param(unbound).update();

        assertThat(lookup.findActiveOperator(12)).isEmpty();
        assertThat(lookup.findActiveOperator(22)).isEmpty();
        assertThat(lookup.activeAdminTelegramUserIds()).isEmpty();
        assertThat(lookup.activeReviewerTelegramUserIds(new CityCode("cd"))).isEmpty();
    }

    @Test
    @DisplayName("管理员跨城收件，审核员按授权收件，去重后按数字升序排列")
    void scopesRecipients() {
        jdbc.sql("INSERT INTO city (code, name, site_domain) VALUES ('cd', '成都', 'cd.test')").update();
        account(101, ActorRole.ADMIN);
        grant(account(20, ActorRole.ADMIN, ActorRole.REVIEWER));
        grant(account(9, ActorRole.REVIEWER));
        grant(account(15, ActorRole.MEMBER));
        account(5, ActorRole.REVIEWER);

        assertThat(lookup.activeAdminTelegramUserIds()).containsExactly(20L, 101L);
        assertThat(lookup.activeReviewerTelegramUserIds(new CityCode("cd"))).containsExactly(9L, 20L, 101L);
        assertThat(lookup.activeReviewerTelegramUserIds(new CityCode("cq"))).containsExactly(20L, 101L);
    }

    @Test
    @DisplayName("排队后撤销分城即失去单人收件资格，无城市的通知始终要求管理员")
    void rechecksQueuedRecipient() {
        var city = new CityCode("cd");
        jdbc.sql("INSERT INTO city (code, name, site_domain) VALUES ('cd', '成都', 'cd.test')").update();
        UUID reviewer = account(9, ActorRole.REVIEWER);
        grant(reviewer);
        account(10, ActorRole.ADMIN);
        assertThat(lookup.canNotify(9, city)).isTrue();
        assertThat(lookup.canNotify(9, null)).isFalse();
        assertThat(lookup.canNotify(10, null)).isTrue();

        jdbc.sql("DELETE FROM reviewer_city_grant WHERE user_id = ?").param(reviewer).update();

        assertThat(lookup.canNotify(9, city)).isFalse();
        assertThat(lookup.canNotify(10, city)).isTrue();
    }

    private UUID account(long telegramId, ActorRole... roles) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO user_account (id, username, display_name, invite_code, status)
                VALUES (?, ?, '站内昵称', ?, 'ACTIVE')
                """).params(id, "user" + telegramId, "TEST" + telegramId).update();
        jdbc.sql("""
                INSERT INTO external_identity (id, user_id, provider, external_user_id,
                        external_display_name, verified_at)
                VALUES (gen_random_uuid(), ?, 'TELEGRAM', ?, '外部昵称', now())
                """).params(id, Long.toString(telegramId)).update();
        for (ActorRole role : roles) {
            jdbc.sql("INSERT INTO user_role (user_id, role) VALUES (?, ?)").params(id, role.roleName()).update();
        }
        return id;
    }

    private void grant(UUID userId) {
        jdbc.sql("INSERT INTO reviewer_city_grant (user_id, city_code) VALUES (?, 'cd')").param(userId).update();
    }
}
