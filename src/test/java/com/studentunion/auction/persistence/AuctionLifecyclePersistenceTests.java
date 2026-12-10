package com.studentunion.auction.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.auction.application.AuctionBiddingService;
import com.studentunion.auction.application.AuctionQueries;
import com.studentunion.auction.application.AuctionSettlementService;
import com.studentunion.auction.application.view.BidPage;
import com.studentunion.auction.application.view.BidReceipt;
import com.studentunion.auction.domain.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.auction.domain.AuctionSessions;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
@Import(AuctionClockConfig.class)
@ActiveProfiles({"dev", "test"})
@DisplayName("积分竞拍在 PostgreSQL 的出价、资金与资格交割")
class AuctionLifecyclePersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final Instant START = Instant.parse("2026-06-01T11:00:00Z");
    private static final Instant END = START.plusSeconds(3600);

    @Autowired
    AuctionBiddingService bids;
    @Autowired
    AuctionSettlementService settlement;
    @Autowired
    AuctionQueries queries;
    @Autowired
    AuctionSessions sessions;
    @Autowired
    PointsAccountPort points;
    @Autowired
    AuctionTestClock clock;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    MockMvc mvc;
    private UUID auction;

    @BeforeEach
    void openAuction() {
        clock.set(START);
        auction = createAuction();
    }

    @ParameterizedTest
    @CsvSource({"false,5", "true,0"})
    @DisplayName("未绑定或信誉为零的会员无法冻结资金")
    void requiresEligibility(boolean bound, int reputation) {
        UUID user = member(1000, reputation, bound);

        assertThatThrownBy(() -> bids.placeBid(auction, user, 200)).isInstanceOf(ForbiddenException.class);
        assertThat(points.getStanding(user).frozenPoints()).isZero();
    }

    @Test
    @DisplayName("资金不足时出价、延时与个人冻结全部回滚")
    void insufficientBalance() {
        UUID user = member(199, 1, true);
        clock.set(END.minusSeconds(1));

        assertThatThrownBy(() -> bids.placeBid(auction, user, 200)).isInstanceOf(BusinessException.class);
        assertThat(queries.detail(auction, user).session().bidCount()).isZero();
        assertThat(queries.detail(auction, user).session().effectiveEndsAt()).isEqualTo(END);
        assertThat(points.getStanding(user)).isEqualTo(new PointsStanding(user, 199, 0, 1));
    }

    @Test
    @DisplayName("会员再次加价只冻结本人与新价之间的差额")
    void freezesOnlyIncrement() {
        UUID first = member(1000, 1, true);
        UUID second = member(1000, 1, true);
        bids.placeBid(auction, first, 200);
        bids.placeBid(auction, second, 300);

        BidReceipt raised = bids.placeBid(auction, first, 400);

        assertThat(raised.incrementalFreezeAmount()).isEqualTo(200);
        assertThat(points.getStanding(first)).isEqualTo(new PointsStanding(first, 600, 400, 1));
        assertThat(points.getStanding(second)).isEqualTo(new PointsStanding(second, 700, 300, 1));
        assertThat(queries.detail(auction, first).bids()).extracting("bidAmount").containsExactly(400L, 300L, 200L);
        assertThat(queries.detail(auction, first).bids().getFirst().bidder().displayName()).isEqualTo("测***");
    }

    @Test
    @DisplayName("详情最多十笔，插入更高的新出价后游标仍从原页末尾继续")
    void paginatesBidHistory() {
        UUID user = member(5000, 1, true);
        for (long amount = 200; amount <= 1200; amount += 100) {
            bids.placeBid(auction, user, amount);
        }
        assertThat(queries.detail(auction, user).bids()).hasSize(10);
        BidPage first = queries.bidHistory(auction, null, PageQuery.of(0, 10));
        assertThat(first.nextBeforeAmount()).isEqualTo(300);

        bids.placeBid(auction, user, 1300);
        BidPage rest = queries.bidHistory(auction, first.nextBeforeAmount(), PageQuery.of(0, 10));

        assertThat(rest.items()).extracting("bidAmount").containsExactly(200L);
        assertThat(rest.nextBeforeAmount()).isNull();
    }

    @Test
    @DisplayName("末段的连续有效出价每次延长 30 秒，耗尽 300 秒后保持原截止点")
    void extensionCap() {
        UUID user = member(5000, 1, true);
        Instant effective = END;
        for (int i = 0; i < 11; i++) {
            clock.set(effective.minusSeconds(60));
            BidReceipt receipt = bids.placeBid(auction, user, 200L + i * 100);
            assertThat(receipt.triggeredExtensionSeconds()).isEqualTo(i < 10 ? 30 : 0);
            effective = receipt.effectiveEndsAt();
        }
        assertThat(effective).isEqualTo(END.plusSeconds(300));
    }

    @Test
    @DisplayName("到期交割扣中标者冻结、退还其余参与者，重跑只保留一笔资格与各一笔流水")
    void settlesOnce() {
        UUID loser = member(1000, 1, true);
        UUID winner = member(1000, 1, true);
        bids.placeBid(auction, loser, 200);
        bids.placeBid(auction, winner, 300);
        clock.set(END);

        settlement.settle(auction);
        settlement.settle(auction);

        assertThat(points.getStanding(winner)).isEqualTo(new PointsStanding(winner, 700, 0, 1));
        assertThat(points.getStanding(loser)).isEqualTo(new PointsStanding(loser, 1000, 0, 1));
        assertThat(queries.detail(auction, winner).winner().qualification().qualificationName()).isEqualTo("工兵");
        assertThat(jdbc.sql("""
                SELECT count(*) FROM points_ledger WHERE idempotency_key IN (?,?)
                """).params("auction-win:" + auction + ":" + winner, "auction-refund:" + auction + ":" + loser)
                .query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    @DisplayName("无出价场次到期后可重复结算，不授予资格")
    void settlesEmptyAuction() {
        clock.set(END);
        settlement.settle(auction);
        settlement.settle(auction);

        assertThat(jdbc.sql("SELECT status FROM auction_session WHERE id=?").param(auction)
                .query(String.class).single()).isEqualTo("SETTLED");
        assertThat(jdbc.sql("SELECT count(*) FROM auction_qualification WHERE auction_id=?")
                .param(auction).query(Integer.class).single()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"BIDDING,false,false,1", "WON,false,false,0", "BIDDING,true,true,0", "WON,true,true,1",
            "WON,true,false,0", "LOST,true,true,0", "LOST,true,false,1", "ALL,true,true,1"})
    @DisplayName("我的拍卖按请求人及最新冻结状态筛选")
    void myTabs(String tab, boolean settle, boolean winningUser, int total) throws Exception {
        UUID loser = member(1000, 1, true);
        UUID winner = member(1000, 1, true);
        bids.placeBid(auction, loser, 200);
        bids.placeBid(auction, winner, 300);
        if (settle) {
            clock.set(END);
            settlement.settle(auction);
        }
        UUID reader = winningUser ? winner : loser;

        mvc.perform(get("/api/v1/me/auctions").param("tab", tab)
                .with(user(reader.toString()).roles(ActorRole.MEMBER.roleName())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(total));
    }

    @Test
    @DisplayName("两名会员并发同价只接受一笔，未接受者没有冻结")
    void serializesEqualBids() throws Exception {
        UUID first = member(300, 1, true);
        UUID other = member(300, 1, true);

        assertThat(race(() -> accepted(auction, first), () -> accepted(auction, other))).containsExactlyInAnyOrder(true,
                false);
        assertThat(points.getStanding(first).frozenPoints() + points.getStanding(other).frozenPoints()).isEqualTo(200);
    }

    @Test
    @DisplayName("同一会员并发参与两场的余额只能支持一次冻结")
    void preventsCrossAuctionOverspending() throws Exception {
        UUID user = member(300, 1, true);
        UUID otherAuction = createAuction();

        assertThat(race(() -> accepted(auction, user), () -> accepted(otherAuction, user)))
                .containsExactlyInAnyOrder(true, false);
        assertThat(points.getStanding(user)).isEqualTo(new PointsStanding(user, 100, 200, 1));
    }

    @Test
    @DisplayName("数据库拒绝超过预算的延时")
    void databaseExtensionConstraint() {
        assertThatThrownBy(() -> jdbc.sql("""
                UPDATE auction_session SET total_extended_seconds=301, effective_ends_at=scheduled_ends_at+interval '301 seconds'
                WHERE id=?
                """).param(auction).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("数据库拒绝场内冻结金额与出价不符的状态")
    void databaseHoldConstraint() {
        UUID user = member(300, 1, true);
        bids.placeBid(auction, user, 200);

        assertThatThrownBy(() -> jdbc.sql("UPDATE auction_participant_hold SET frozen_points=1 WHERE auction_id=?")
                .param(auction).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("数据库拒绝同场同价的重复出价")
    void databaseUniqueBid() {
        UUID user = member(300, 1, true);
        bids.placeBid(auction, user, 200);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO auction_bid(id, auction_id, bidder_user_id, bid_amount, incremental_freeze_amount,
                    triggered_extension_seconds, placed_at)
                SELECT ?,auction_id,bidder_user_id,bid_amount,incremental_freeze_amount,0,placed_at
                FROM auction_bid WHERE auction_id=?
                """).params(UUID.randomUUID(), auction).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("数据库拒绝对同一中标场次重复授予资格")
    void databaseUniqueQualification() {
        UUID user = member(300, 1, true);
        bids.placeBid(auction, user, 200);
        clock.set(END);
        settlement.settle(auction);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO auction_qualification(id, auction_id, user_id, qualification_code, qualification_name, granted_at)
                SELECT ?,auction_id,user_id,qualification_code,qualification_name,granted_at
                FROM auction_qualification WHERE auction_id=?
                """).params(UUID.randomUUID(), auction).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    private boolean accepted(UUID auctionId, UUID user) {
        try {
            bids.placeBid(auctionId, user, 200);
            return true;
        } catch (BusinessException rejected) {
            return false;
        }
    }

    private List<Boolean> race(Callable<Boolean> first, Callable<Boolean> second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> a = threads.submit(() -> {
                start.await();
                return first.call();
            });
            Future<Boolean> b = threads.submit(() -> {
                start.await();
                return second.call();
            });
            start.countDown();
            return List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        }
    }

    private UUID createAuction() {
        return sessions.save(AuctionSession.publish(new AuctionConfiguration("活动资格", "说明", "规则", "须知", null,
                new AuctionRules(200, 100, 60, 30, 300, "SAPPER", "工兵"), START, END))).id();
    }

    private UUID member(long balance, int reputation, boolean bound) {
        UUID id = UUID.randomUUID();
        String username = id.toString().replace("-", "");
        jdbc.sql("INSERT INTO user_account(id,username,display_name,invite_code,status) VALUES (?,?,'测试会员',?,'ACTIVE')")
                .params(id, username, username.toUpperCase(java.util.Locale.ROOT)).update();
        if (bound) {
            String externalId = Long.toString(id.getLeastSignificantBits() & Long.MAX_VALUE);
            jdbc.sql("""
                    INSERT INTO external_identity(id,user_id,provider,external_user_id,external_display_name,verified_at)
                    VALUES (?,?,'TELEGRAM',?,'测试会员',now())
                    """).params(UUID.randomUUID(), id, externalId).update();
        }
        jdbc.sql("INSERT INTO incentive_account(user_id,available_points,reputation_score) VALUES (?,?,?)")
                .params(id, balance, reputation).update();
        return id;
    }
}
