package com.studentunion.auction.application;

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;

import com.studentunion.auction.api.AuctionBrief;
import com.studentunion.auction.api.AuctionCancellationSnapshot;
import com.studentunion.auction.api.AuctionChangeSnapshot;
import com.studentunion.auction.api.AuctionDetailSnapshot;
import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.auction.application.admin.AuctionCancellationReceipt;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.application.admin.view.AdminAuctionDetail;
import com.studentunion.auction.application.admin.view.AdminAuctionStats;
import com.studentunion.auction.application.admin.view.AdminAuctionSummary;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.auction.infrastructure.AdminAuctionReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("竞拍运营端口")
class AuctionOpsAdapterTests {
    private static final Instant START = Instant.parse("2026-05-01T00:00:00Z");
    private static final Instant END = START.plusSeconds(600);
    private static final BigInteger TOTAL = BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE);

    private final UUID id = UUID.randomUUID();
    private final CurrentUser admin = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private final AdminAuctionReader reader = mock();
    private final AuctionAdminService service = mock();
    private final AuctionOpsPort port = new AuctionOpsAdapter(reader, service);

    @Nested
    @DisplayName("场次查询")
    class Queries {
        @Test
        @DisplayName("统计区分待上架、开放和到期待交割，跨账户冻结总额保留完整精度")
        void stats() {
            when(reader.stats()).thenReturn(new AdminAuctionStats(1, 2, 3, 4, 5, TOTAL));

            assertThat(port.stats()).isEqualTo(new AuctionStatsSnapshot(1, 2, 3, 4, 5, TOTAL));
        }

        @ParameterizedTest
        @NullSource
        @EnumSource(AuctionStatus.class)
        @DisplayName("列表按可选状态查询，不限定创建时间，保留分页总数和空最高价")
        void list(@Nullable AuctionStatus filter) {
            PageQuery page = PageQuery.of(1, 5);
            AuctionStatus status = filter == null ? AuctionStatus.SCHEDULED : filter;
            var row = new AdminAuctionSummary(id, "资格", status, START, END, END, null, 0, 3, START.minusSeconds(60));
            when(reader.list(filter, null, null, page)).thenReturn(new PageResult<>(List.of(row), page, 6));

            PageResult<AuctionBrief> result = port.listAuctions(filter == null ? null : filter.name(), page);

            var expected = new AuctionBrief(id, "资格", status.name(), 3, null, 0, 0, START, END);
            assertThat(result).isEqualTo(new PageResult<>(List.of(expected), page, 6));
        }

        @Test
        @DisplayName("非法状态不能降级为全量查询")
        void rejectsUnknownStatus() {
            assertThatThrownBy(() -> port.listAuctions("ENDED", PageQuery.of(0))).isInstanceOf(BusinessException.class);

            verifyNoInteractions(reader);
        }

        @Test
        @DisplayName("详情区分原定和延时后的实际截止时间，持仓总额不截断")
        void detail() {
            Instant extended = END.plusSeconds(30);
            AdminAuctionDetail detail = mock();
            when(detail.auctionId()).thenReturn(id);
            when(detail.title()).thenReturn("资格");
            when(detail.status()).thenReturn(AuctionStatus.ACTIVE);
            when(detail.version()).thenReturn(8L);
            when(detail.rules()).thenReturn(AuctionRules.DEFAULTS);
            when(detail.highestBidAmount()).thenReturn(Long.MAX_VALUE - 500);
            when(detail.bidCount()).thenReturn(4);
            when(detail.heldCount()).thenReturn(2L);
            when(detail.heldPointsTotal()).thenReturn(TOTAL);
            when(detail.startsAt()).thenReturn(START);
            when(detail.scheduledEndsAt()).thenReturn(END);
            when(detail.effectiveEndsAt()).thenReturn(extended);
            when(reader.detail(id)).thenReturn(detail);

            assertThat(port.auctionDetail(id)).isEqualTo(new AuctionDetailSnapshot(
                    id, "资格", "ACTIVE", 8,
                    200, Long.MAX_VALUE - 500, 4,
                    2, TOTAL, START, END, extended));
        }
    }

    @Nested
    @DisplayName("场次变更")
    class Changes {
        @Test
        @DisplayName("上架沿用操作员和预期版本，回传实际保存版本")
        void activate() {
            when(service.activate(id, 4, admin)).thenReturn(new AuctionChangeReceipt(id, AuctionStatus.ACTIVE, 5));

            assertThat(port.activate(id, 4, admin)).isEqualTo(new AuctionChangeSnapshot(id, "ACTIVE", 5));
        }

        @Test
        @DisplayName("手动交割委派给到期结算用例")
        void settleNow() {
            when(service.settleNow(id, 7, admin)).thenReturn(new AuctionChangeReceipt(id, AuctionStatus.SETTLED, 8));

            assertThat(port.settleNow(id, 7, admin)).isEqualTo(new AuctionChangeSnapshot(id, "SETTLED", 8));
        }

        @Test
        @DisplayName("取消原因交给原用例审计，回传实际退款人数和金额")
        void cancel() {
            when(service.cancel(id, 8, "场次撤回", admin))
                    .thenReturn(new AuctionCancellationReceipt(id, AuctionStatus.CANCELLED, 9, 2, 850));

            assertThat(port.cancel(id, 8, "场次撤回", admin))
                    .isEqualTo(new AuctionCancellationSnapshot(id, "CANCELLED", 9, 2, 850));
        }

        @Test
        @DisplayName("取消原因空白时不启动退款")
        void rejectsBlankReason() {
            assertThatThrownBy(() -> port.cancel(id, 8, "  ", admin)).isInstanceOf(BusinessException.class);

            verifyNoInteractions(service);
        }

        @Test
        @DisplayName("保留服务报告的版本冲突，不替换预期版本重试")
        void propagatesConflict() {
            var conflict = new ConflictException("资料版本已变更");
            when(service.activate(id, 2, admin)).thenThrow(conflict);

            assertThatThrownBy(() -> port.activate(id, 2, admin)).isSameAs(conflict);
        }

        @Test
        @DisplayName("审核员不能通过运营端口发起交割")
        void rejectsReviewer() {
            var reviewer = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.REVIEWER));

            assertThatThrownBy(() -> port.settleNow(id, 1, reviewer)).isInstanceOf(ForbiddenException.class);

            verifyNoInteractions(service);
        }
    }
}
