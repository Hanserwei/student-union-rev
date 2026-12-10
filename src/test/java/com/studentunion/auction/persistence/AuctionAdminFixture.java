package com.studentunion.auction.persistence;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.auction.application.AuctionAdminService;
import com.studentunion.auction.application.AuctionBiddingService;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.domain.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.auction.infrastructure.AdminAuctionReader;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;

/** 各组测试使用独立 PostgreSQL 生命周期；每个用例从新建待上架场次和可推进的 UTC 时钟开始。 */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@Import(AuctionClockConfig.class)
@ActiveProfiles({"dev", "test"})
abstract class AuctionAdminFixture {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    static final Instant START = Instant.parse("2026-06-01T10:00:00Z");
    static final Instant END = START.plusSeconds(600);
    static final PageQuery PAGE = PageQuery.of(0);
    final CurrentUser admin = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));

    @Autowired
    AuctionAdminService service;
    @Autowired
    AuctionBiddingService bidding;
    @Autowired
    AdminAuctionReader reads;
    @Autowired
    PointsAccountPort points;
    @Autowired
    AuctionTestClock clock;
    @Autowired
    JdbcClient jdbc;
    UUID auctionId;
    long initialVersion;

    @BeforeEach
    void schedule() {
        clock.set(START.minusSeconds(60));
        AuctionChangeReceipt created = service.create(configuration(AuctionRules.DEFAULTS), AuctionStatus.SCHEDULED,
                null, admin);
        auctionId = created.auctionId();
        initialVersion = created.version();
    }

    void open() {
        service.activate(auctionId, initialVersion, admin);
        clock.set(START);
    }

    static AuctionConfiguration configuration(AuctionRules rules) {
        return new AuctionConfiguration("工兵资格", "拍品说明", "规则", "参与须知", null, rules, START, END);
    }

    UUID member() { return member(1000); }

    UUID member(long available) {
        UUID id = UUID.randomUUID();
        String username = id.toString().replace("-", "");
        jdbc.sql("INSERT INTO user_account(id,username,display_name,invite_code,status) VALUES (?,?,'会员',?,'ACTIVE')")
                .params(id, username, username.toUpperCase(Locale.ROOT)).update();
        jdbc.sql("""
                INSERT INTO external_identity(id,user_id,provider,external_user_id,external_display_name,verified_at)
                VALUES (?,?,'TELEGRAM',?,'会员',now())
                """).params(UUID.randomUUID(), id, Long.toString(id.getLeastSignificantBits() & Long.MAX_VALUE))
                .update();
        jdbc.sql("INSERT INTO incentive_account(user_id,available_points,reputation_score) VALUES (?,?,1)")
                .params(id, available).update();
        return id;
    }
}
