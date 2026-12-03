package com.studentunion.incentive.persistence;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.ReferralQualifiedEvent;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.report.ReportApprovedEvent;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles({"dev", "test"})
@DisplayName("激励事件的实际 Modulith 投递与双账本事务")
class IncentiveEventAndRankingPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate transaction;
    @Autowired JdbcClient jdbc;
    @Autowired PointsAccountPort accounts;

    @Test
    @DisplayName("邀请按事件及邀请归因双重去重，只给邀请人 100 积分")
    void creditsInviterOnce() {
        var original = new ReferralQualifiedEvent(UUID.randomUUID(), Instant.now(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID());

        deliver(original);
        deliver(original);
        deliver(new ReferralQualifiedEvent(UUID.randomUUID(), original.occurredAt(), original.referralId(),
                original.inviterUserId(), original.inviteeUserId()));

        assertThat(jdbc.sql("SELECT first_delivery FROM incentive_event_consumption WHERE business_id=?")
                .param(original.referralId()).query(Boolean.class).list()).containsExactlyInAnyOrder(true, false);
        assertThat(accounts.getStanding(original.inviterUserId()))
                .isEqualTo(new PointsStanding(original.inviterUserId(), 100, 0, 0));
        assertThat(accounts.getStanding(original.inviteeUserId()))
                .isEqualTo(new PointsStanding(original.inviteeUserId(), 0, 0, 0));
        assertThat(jdbc.sql("SELECT idempotency_key FROM points_ledger WHERE user_id=?")
                .param(original.inviterUserId()).query(String.class).list()).containsExactly("referral:" + original.referralId());
    }

    @ParameterizedTest
    @CsvSource({"false,50,1", "true,80,2"})
    @DisplayName("实名报告按核验结果分开入账，重投相同报告不增加篇数")
    void creditsReportOnce(boolean evidence, long points, int reputation) {
        UUID author = UUID.randomUUID();
        UUID report = UUID.randomUUID();
        ReportApprovedEvent event = approval(report, author, evidence);

        deliver(event);
        deliver(event);
        deliver(approval(report, author, evidence));

        assertThat(accounts.getStanding(author)).isEqualTo(new PointsStanding(author, points, 0, reputation));
        assertThat(jdbc.sql("SELECT approved_report_count FROM incentive_account WHERE user_id=?")
                .param(author).query(Integer.class).single()).isOne();
        assertThat(jdbc.sql("SELECT sum(available_delta) FROM points_ledger WHERE user_id=?")
                .param(author).query(Long.class).single()).isEqualTo(points);
        assertThat(jdbc.sql("SELECT count(*) FROM reputation_event WHERE user_id=?")
                .param(author).query(Integer.class).single()).isEqualTo(reputation);
    }

    @Test
    @DisplayName("带凭证的游客报告记录消费，但无积分或信誉分录")
    void consumesGuestApproval() {
        UUID report = UUID.randomUUID();
        ReportApprovedEvent event = approval(report, null, true);

        deliver(event);
        deliver(event);

        assertThat(jdbc.sql("SELECT count(*) FROM incentive_event_consumption WHERE event_id=?")
                .param(event.eventId()).query(Integer.class).single()).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE reference_id=?").param(report).query(Integer.class).single())
                .isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM reputation_event WHERE reference_id=?").param(report).query(Integer.class).single())
                .isZero();
    }

    @ParameterizedTest
    @CsvSource({"5,100", "10,250", "20,500"})
    @DisplayName("篇数从档位前一篇推进到里程碑时，重复投递仍只产生一笔额外奖励")
    void awardsMilestone(int threshold, long bonus) {
        UUID author = UUID.randomUUID();
        jdbc.sql("INSERT INTO incentive_account (user_id,approved_report_count) VALUES (?,?)").params(author, threshold - 1).update();
        ReportApprovedEvent event = approval(UUID.randomUUID(), author, false);

        deliver(event);
        deliver(approval(event.reportId(), author, false));

        assertThat(accounts.getStanding(author)).isEqualTo(new PointsStanding(author, 50 + bonus, 0, 1));
        assertThat(jdbc.sql("SELECT available_delta FROM points_ledger WHERE idempotency_key=?")
                .param("report-milestone:" + author + ":" + threshold).query(Long.class).single()).isEqualTo(bonus);
    }

    @Test
    @DisplayName("数据库拒绝改写既有积分和信誉事实")
    void enforcesAppendOnlyHistory() {
        UUID author = UUID.randomUUID();
        deliver(approval(UUID.randomUUID(), author, true));

        assertThatThrownBy(() -> jdbc.sql("UPDATE points_ledger SET description='重写' WHERE user_id=?").param(author).update())
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM reputation_event WHERE user_id=?").param(author).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("第二本账写入失败时撤销基础积分及消费回执，修复后同一事件可成功重投")
    void rollsBackConsumptionAndBothLedgers() {
        UUID author = UUID.randomUUID();
        ReportApprovedEvent event = approval(UUID.randomUUID(), author, true);
        jdbc.sql("INSERT INTO incentive_account (user_id,reputation_score) VALUES (?,?)")
                .params(author, Long.MAX_VALUE).update();

        transaction.executeWithoutResult(status -> events.publishEvent(event));
        await().atMost(Duration.ofSeconds(10)).until(() -> publications(event, "FAILED") == 1);

        assertThat(accounts.getStanding(author)).isEqualTo(new PointsStanding(author, 0, 0, Long.MAX_VALUE));
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id=?")
                .param(author).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM incentive_event_consumption WHERE event_id=?")
                .param(event.eventId()).query(Integer.class).single()).isZero();

        jdbc.sql("UPDATE incentive_account SET reputation_score=0 WHERE user_id=?").param(author).update();
        deliver(event);
        assertThat(accounts.getStanding(author)).isEqualTo(new PointsStanding(author, 80, 0, 2));
    }

    private ReportApprovedEvent approval(UUID report, @Nullable UUID author, boolean evidence) {
        Instant occurredAt = Instant.now();
        return new ReportApprovedEvent(UUID.randomUUID(), occurredAt, report, new CityCode("cd"), UUID.randomUUID(),
                author, evidence, occurredAt);
    }

    /** 等待这一次投递完成，使相同事件的第二次发布也有独立的可观察回执。 */
    private void deliver(DomainEvent event) {
        int before = publications(event, "COMPLETED");
        transaction.executeWithoutResult(status -> events.publishEvent(event));
        await().atMost(Duration.ofSeconds(10)).until(() -> publications(event, "COMPLETED") > before);
    }

    private int publications(DomainEvent event, String status) {
        return jdbc.sql("""
                SELECT count(*) FROM event_publication
                WHERE serialized_event::jsonb->>'eventId'=? AND status=?
                """).params(event.eventId().toString(), status).query(Integer.class).single();
    }
}
