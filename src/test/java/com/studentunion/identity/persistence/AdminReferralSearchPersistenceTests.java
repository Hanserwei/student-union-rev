package com.studentunion.identity.persistence;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import com.studentunion.identity.application.admin.view.AdminReferralEntry;
import com.studentunion.identity.domain.referral.ReferralStatus;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles({"dev", "test"})
@Transactional
@DisplayName("邀请台账的身份展示与检索")
class AdminReferralSearchPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired AdminIdentityReader reads;
    @Autowired JdbcClient jdbc;
    private final UUID inviter = UUID.randomUUID();
    private final UUID invitee = UUID.randomUUID();

    @BeforeEach
    void referral() {
        jdbc.sql("""
                INSERT INTO user_account(id,username,display_name,invite_code,status)
                VALUES (?,'NorthAccount','北岸','NORTH123','SUSPENDED'), (?,'SouthAccount','南山','SOUTH123','ACTIVE')
                """).params(inviter, invitee).update();
        jdbc.sql("""
                INSERT INTO user_referral(id,inviter_user_id,invitee_user_id,invite_code_used,status)
                VALUES (?,?,?,'PREVIOUSCODE','PENDING_TELEGRAM_BINDING')
                """).params(UUID.randomUUID(), inviter, invitee).update();
    }

    @ParameterizedTest
    @ValueSource(strings = {"NoRTh", "北岸", "SoUtH", "南山", "vioUsc"})
    @DisplayName("邀请双方的当前用户名和昵称以及实际使用的历史邀请码均可模糊检索")
    void search(String q) {
        PageResult<AdminReferralEntry> page = reads.referrals(null, null, null, q, PageQuery.of(0));

        assertThat(page.totalElements()).isOne();
        assertThat(page.items()).singleElement().satisfies(row -> {
            assertThat(row.inviterUsername()).isEqualTo("NorthAccount");
            assertThat(row.inviterDisplayName()).isEqualTo("北岸");
            assertThat(row.inviteeUsername()).isEqualTo("SouthAccount");
            assertThat(row.inviteeDisplayName()).isEqualTo("南山");
        });
    }

    @Test
    @DisplayName("模糊检索仍按精确状态条件缩小结果")
    void statusFilter() {
        PageResult<AdminReferralEntry> page = reads.referrals(inviter, invitee, ReferralStatus.QUALIFIED,
                "北岸", PageQuery.of(0));

        assertThat(page.totalElements()).isZero();
        assertThat(page.items()).isEmpty();
    }
}
