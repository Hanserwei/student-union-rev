package com.studentunion.incentive.persistence;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.incentive.application.activity.ActivityCard;
import com.studentunion.incentive.application.activity.ActivityQueries;
import com.studentunion.incentive.application.personal.IncentiveSummary;
import com.studentunion.incentive.application.personal.PersonalIncentiveQueries;
import com.studentunion.incentive.application.personal.view.PointsLedgerEntry;
import com.studentunion.incentive.application.reward.IncentiveRewards;
import com.studentunion.incentive.domain.badge.BadgeProgress;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("个人激励白名单读模型")
class PersonalIncentiveReadPersistenceTests {
    private static final Instant NOW = Instant.parse("2026-03-04T00:00:00Z");

    @TestBean Clock clock;

    static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired JdbcClient jdbc;
    @Autowired ActivityQueries activities;
    @Autowired PersonalIncentiveQueries personal;
    @Autowired IncentiveRewards rewards;

    @Test
    @DisplayName("零余额会员的两个页面从同一本规则字典取得四级门槛")
    void defaultBadgeDictionary() {
        UUID owner = UUID.randomUUID();

        List<BadgeProgress> badges = personal.badges(owner);
        IncentiveSummary summary = personal.summary(owner);

        assertThat(badges).extracting(BadgeProgress::requiredReputation).containsExactly(0L, 5L, 50L, 100L);
        assertThat(summary.currentBadge()).isEqualTo(badges.getFirst());
        assertThat(summary.nextBadge()).isEqualTo(badges.get(1));
        assertThat(summary.unlockedBadgeCount()).isOne();
        assertThat(summary.totalPoints()).isZero();
    }

    @Test
    @DisplayName("个人流水只包含当前会员且总数与分页使用同一条件")
    void privateLedger() {
        UUID owner = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        rewards.grantTask(owner, first, 20, 1);
        rewards.grantTask(UUID.randomUUID(), UUID.randomUUID(), 999, 10);

        PageResult<PointsLedgerEntry> transactions = personal.ledger(owner, PageQuery.of(0, 1));

        assertThat(transactions.totalElements()).isOne();
        assertThat(transactions.items()).singleElement().satisfies(entry -> {
            assertThat(entry.availableDelta()).isEqualTo(20);
            assertThat(entry.availableBalanceAfter()).isEqualTo(20);
            assertThat(entry.referenceId()).isEqualTo(first);
        });
    }

    @Test
    @DisplayName("列表和详情都只显示已发布且处于有效期的活动")
    void activityVisibility() {
        UUID visible = activity("PUBLISHED", NOW, NOW.plusSeconds(10));
        UUID expired = activity("PUBLISHED", NOW.minusSeconds(10), NOW);
        activity("PUBLISHED", NOW.plusSeconds(1), NOW.plusSeconds(10));
        activity("DRAFT", NOW, NOW.plusSeconds(10));

        PageResult<ActivityCard> page = activities.list(PageQuery.of(0));

        assertThat(page.totalElements()).isOne();
        assertThat(page.items()).extracting(ActivityCard::id).containsExactly(visible);
        assertThat(activities.detail(visible).body()).isEqualTo("活动正文");
        assertThatThrownBy(() -> activities.detail(expired)).isInstanceOf(ResourceNotFoundException.class);
    }

    private UUID activity(String publication, Instant start, Instant end) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO incentive_activity(id, title, summary, body, starts_at, ends_at, publish_status)
                VALUES (?, '活动', '简介', '活动正文', ?, ?, ?)
                """).params(id, Timestamp.from(start), Timestamp.from(end), publication).update();
        return id;
    }
}
