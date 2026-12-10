package com.studentunion.auction.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.auction.application.AuctionAudit;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.application.admin.view.AdminAuctionHold;
import com.studentunion.auction.domain.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@DisplayName("场次批量操作的资金交割与失败隔离")
class AuctionBatchPersistenceTests extends AuctionAdminFixture {
    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;

    @Test
    @DisplayName("末位参与者退款失败使该场所有退款与审计回滚，下一场两笔退款完整提交")
    void rollsBackOnlyTheFailedAuction() throws Exception {
        open();
        UUID goodFirst = member();
        UUID goodSecond = member();
        bidding.placeBid(auctionId, goodFirst, 200);
        bidding.placeBid(auctionId, goodSecond, 300);
        UUID broken = activeAuction();
        bidding.placeBid(broken, member(), 200);
        bidding.placeBid(broken, member(), 300);
        List<AdminAuctionHold> holds = reads.holds(broken, PAGE).items();
        UUID last = holds.getLast().userId();
        jdbc.sql("UPDATE incentive_account SET frozen_points=0 WHERE user_id=?").param(last).update();
        VersionedTarget<UUID> untouched = target(broken);

        batch("cancel", reason(), List.of(untouched, target(auctionId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("BUSINESS_ERROR"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(reads.detail(broken).status()).isEqualTo(AuctionStatus.ACTIVE);
        assertThat(reads.detail(broken).version()).isEqualTo(untouched.expectedVersion());
        assertThat(points.getStanding(holds.getFirst().userId()).frozenPoints())
                .isEqualTo(holds.getFirst().frozenPoints());
        assertThat(reads.holds(broken, PAGE).items()).extracting(AdminAuctionHold::settlementState)
                .containsOnly("HELD");
        assertThat(refunds(broken)).isEmpty();
        assertThat(cancellationAudits(broken)).isEmpty();

        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.CANCELLED);
        assertThat(reads.holds(auctionId, PAGE).items()).extracting(AdminAuctionHold::settlementState)
                .containsOnly("REFUNDED");
        for (UUID id : List.of(goodFirst, goodSecond)) {
            assertThat(points.getStanding(id).availablePoints()).isEqualTo(1000);
            assertThat(points.getStanding(id).frozenPoints()).isZero();
        }
        assertThat(refunds(auctionId)).containsExactly(200L, 300L);
        assertThat(cancellationAudits(auctionId)).containsExactly(500L);
    }

    @Test
    @DisplayName("只有到期且尚未关闭的场次可批量交割，中标核销与资格同事务生效")
    void settlesOnlyEligibleAuctions() throws Exception {
        open();
        UUID winner = member();
        bidding.placeBid(auctionId, winner, 200);
        var later = new AuctionConfiguration("次场", "拍品", "规则", "须知", null, AuctionRules.DEFAULTS, START,
                END.plusSeconds(600));
        UUID future = service.create(later, AuctionStatus.ACTIVE, null, admin).auctionId();
        UUID cancelled = activeAuction();
        service.cancel(cancelled, reads.detail(cancelled).version(), "撤回", admin);
        UUID settled = activeAuction();
        clock.set(END);
        service.settleNow(settled, reads.detail(settled).version(), admin);

        batch("settle", json.createObjectNode(),
                List.of(target(future), target(cancelled), target(settled), target(auctionId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[2].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[3].status").value("SUCCEEDED"));

        assertThat(reads.detail(future).status()).isEqualTo(AuctionStatus.ACTIVE);
        assertThat(reads.detail(auctionId).winnerUserId()).isEqualTo(winner);
        assertThat(reads.qualifications(winner, auctionId, "SAPPER", null, PAGE).items()).hasSize(1);
        assertThat(points.getStanding(winner).frozenPoints()).isZero();
        assertThat(points.getStanding(winner).availablePoints()).isEqualTo(800);
    }

    @Test
    @DisplayName("上架只提交当前版本的待开拍场次")
    void activatesWithVersion() throws Exception {
        AuctionChangeReceipt other = service.create(configuration(AuctionRules.DEFAULTS), AuctionStatus.SCHEDULED, null,
                admin);

        batch("activate", json.createObjectNode(),
                List.of(new VersionedTarget<>(other.auctionId(), other.version() + 1), target(auctionId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].version").value(initialVersion + 1));
        assertThat(reads.detail(other.auctionId()).status()).isEqualTo(AuctionStatus.SCHEDULED);
        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.ACTIVE);
    }

    @Test
    @DisplayName("取消且有出价历史的场次在批量删除后仍可核对退款")
    void deletesOnlyWithoutHistory() throws Exception {
        UUID used = activeAuction();
        clock.set(START);
        bidding.placeBid(used, member(), 200);
        service.cancel(used, reads.detail(used).version(), "撤回", admin);

        batch("delete", reason(), List.of(target(used), target(auctionId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].status").value("SUCCEEDED"));

        assertThat(refunds(used)).containsExactly(200L);
        assertThat(reads.detail(used).status()).isEqualTo(AuctionStatus.CANCELLED);
        assertThat(jdbc.sql("SELECT count(*) FROM auction_session WHERE id=?").param(auctionId).query(Integer.class)
                .single()).isZero();
    }

    private List<Long> refunds(UUID id) {
        return jdbc.sql(
                "SELECT available_delta FROM points_ledger WHERE reference_id=? AND entry_type='AUCTION_REFUND' ORDER BY available_delta")
                .param(id).query(Long.class).list();
    }

    private List<Long> cancellationAudits(UUID id) {
        return jdbc
                .sql("SELECT detail_json->>'refundedPointsTotal' FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(id.toString(), AuctionAudit.AUCTION_CANCELLED.code()).query(Long.class).list();
    }

    private UUID activeAuction() {
        return service.create(configuration(AuctionRules.DEFAULTS), AuctionStatus.ACTIVE, null, admin).auctionId();
    }

    private VersionedTarget<UUID> target(UUID id) { return new VersionedTarget<>(id, reads.detail(id).version()); }

    private ObjectNode reason() { return json.createObjectNode().put("reason", "运营复核"); }

    private ResultActions batch(String action, ObjectNode fields, List<VersionedTarget<UUID>> items) throws Exception {
        fields.set("items", json.valueToTree(items));
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        return mvc.perform(post("/api/v1/admin/auctions/batch-" + action)
                .with(user(admin.principalId()).roles(ActorRole.ADMIN.roleName()))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType("application/json").content(json.writeValueAsBytes(fields)));
    }
}
