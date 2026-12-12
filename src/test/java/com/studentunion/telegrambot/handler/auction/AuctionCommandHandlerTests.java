package com.studentunion.telegrambot.handler.auction;

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.auction.api.AuctionBrief;
import com.studentunion.auction.api.AuctionCancellationSnapshot;
import com.studentunion.auction.api.AuctionChangeSnapshot;
import com.studentunion.auction.api.AuctionDetailSnapshot;
import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.shared.audit.AdminAuditFilter;
import com.studentunion.shared.audit.AdminAuditQueryService;
import com.studentunion.shared.audit.AdminAuditRecord;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.testsupport.AdminCommandChat;

import static com.studentunion.telegrambot.testsupport.AdminCommandChat.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("竞拍管理私聊")
class AuctionCommandHandlerTests {
    private static final UUID ID = UUID.randomUUID();
    private static final String DETAIL = "/auction " + ID;
    private static final String CANCEL = "紧急取消并全额退款";
    private static final String REASON = "活动中止，退回全部担保";
    private static final Instant FUTURE = NOW.plusSeconds(60);

    private final AuctionOpsPort auctions = mock();
    private final AdminAuditQueryService audit = mock();
    private final AdminCommandChat chat = new AdminCommandChat(AuctionCommandHandler.class, auctions, audit);

    @Nested
    @DisplayName("实时管理员权限")
    class Authorization {
        @ParameterizedTest
        @ValueSource(strings = {"/auctions", "/auction"})
        @DisplayName("审核员不能查询列表或详情")
        void rejectsReviewer(String command) {
            chat.revokeAdmin();

            assertThat(chat.send(command)).contains("权限不足");
            verifyNoInteractions(auctions, audit);
        }

        @Test
        @DisplayName("确认前撤销管理员角色后不执行上架")
        void deniesConfirmationAfterDowngrade() {
            show("SCHEDULED", FUTURE);
            chat.click("上架开拍");
            chat.send("审核完成");
            chat.revokeAdmin();

            assertThat(chat.click("确认上架开拍")).contains("权限不足");
            verify(auctions, never()).activate(any(), anyLong(), any(), any());
        }

        @Test
        @DisplayName("取消理由也要重新检查管理员权限")
        void deniesReasonAfterDowngrade() {
            show("ACTIVE", FUTURE);
            chat.click(CANCEL);
            chat.revokeAdmin();

            assertThat(chat.send(REASON)).contains("权限不足");
            assertThat(chat.buttons()).isEmpty();
        }
    }

    @Nested
    @DisplayName("列表与详情")
    class Queries {
        @Test
        @DisplayName("翻页保留状态，出价人数按持仓去重，详情按钮带到对应场次")
        void pagesByStatusAndShowsHolders() {
            var first = PageQuery.of(0, 5);
            var second = PageQuery.of(1, 5);
            var item = new AuctionBrief(ID, "春季场", "ACTIVE", 7, 600L, 5, NOW, FUTURE);
            when(auctions.listAuctions("ACTIVE", first)).thenReturn(new PageResult<>(List.of(item), first, 6));
            when(auctions.listAuctions("ACTIVE", second)).thenReturn(new PageResult<>(List.of(item), second, 6));
            when(auctions.auctionDetail(ID)).thenReturn(detail("ACTIVE", FUTURE, 7));

            assertThat(chat.send("/auctions active")).contains("春季场", "ACTIVE", "最高价 600", "出价人数 2",
                    "5 笔", FUTURE + " UTC");
            assertThat(chat.click("下一页")).contains("第 2 页");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).contains("上一页").doesNotContain("下一页");

            assertThat(chat.click("查看详情 1")).contains(ID.toString(), "版本 7", "持仓 2 人", "冻结总额 900");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::url)
                    .contains("https://console.example.org/admin/auctions/" + ID);
        }

        @Test
        @DisplayName("已取消场次从同版本审计提取实际退款人数，不展示审计原因和角色")
        void usesRefundCountOnly() {
            var page = PageQuery.of(0, 5);
            var cancelled = new AuctionBrief(ID, "夏季场", "CANCELLED", 8, 600L, 5, NOW, FUTURE);
            when(auctions.listAuctions("CANCELLED", page))
                    .thenReturn(new PageResult<>(List.of(cancelled), page, 1));
            var filter = new AdminAuditFilter(null, "auction", "AUCTION_CANCELLED", "AUCTION",
                    ID.toString(), null, null, null);
            var latest = PageQuery.of(0, 1);
            AdminAuditRecord record = mock();
            when(record.detailJson()).thenReturn(JsonNodeFactory.instance.objectNode()
                    .put("version", 8).put("refundedCount", 3));
            when(audit.search(filter, latest)).thenReturn(new PageResult<>(List.of(record), latest, 1));

            assertThat(chat.send("/auctions CANCELLED")).contains("出价人数 3", "5 笔");
            verify(record, never()).reason();
            verify(record, never()).actorUserId();
            verify(record, never()).actorRoles();
        }

        @Test
        @DisplayName("已交割多笔场次不会把出价笔数或剩余持仓冒充历史人数")
        void reportsUnknownHistoricCount() {
            var page = PageQuery.of(0, 5);
            var closed = new AuctionBrief(ID, "春季场", "SETTLED", 8, 600L, 5, NOW.minusSeconds(600), NOW);
            when(auctions.listAuctions(null, page)).thenReturn(new PageResult<>(List.of(closed), page, 1));

            assertThat(chat.send("/auctions")).contains("历史人数未提供", "5 笔");
            verify(auctions, never()).auctionDetail(any());
            verifyNoInteractions(audit);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/auctions UNKNOWN", "/auction", "/auction 1-2-3-4-5", "/auction abc"})
        @DisplayName("无效筛选和非标准场次标识在调用端口前拒绝")
        void rejectsBadInput(String input) {
            assertThat(chat.send(input)).contains("/auction");
            verifyNoInteractions(auctions);
        }

        @ParameterizedTest
        @ValueSource(strings = {"CANCELLED", "SETTLED"})
        @DisplayName("终态场次仅有管理台深链")
        void terminalAuctionsAreReadOnly(String status) {
            show(status, NOW);

            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).containsExactly("管理台查看场次");
        }
    }

    @Nested
    @DisplayName("确认卡与写入回执")
    class Changes {
        @Test
        @DisplayName("上架须经二次确认，使用签发时的版本和当前管理员")
        void activatesAfterConfirmation() {
            show("SCHEDULED", FUTURE);
            when(auctions.activate(ID, 7, "审核完成", chat.actor())).thenReturn(new AuctionChangeSnapshot(ID, "ACTIVE", 8));

            assertThat(chat.click("上架开拍")).contains("操作原因");
            assertThat(chat.send("审核完成")).contains("再次确认", "版本 7", "审核完成");
            verify(auctions, never()).activate(any(), anyLong(), any(), any());

            assertThat(chat.click("确认上架开拍")).contains("ACTIVE", "版本 8");
            verify(auctions).activate(ID, 7, "审核完成", chat.actor());
        }

        @Test
        @DisplayName("原截止已过但延时未到，仍可取消且不开放手结")
        void waitsForEffectiveDeadline() {
            show("ACTIVE", FUTURE);

            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text)
                    .contains(CANCEL).doesNotContain("立即手结交割", "上架开拍");
        }

        @Test
        @DisplayName("实际截止瞬间允许手结，确认前不交割")
        void settlesAtDeadline() {
            show("ACTIVE", NOW);
            when(auctions.settleNow(ID, 7, "竞拍到期", chat.actor()))
                    .thenReturn(new AuctionChangeSnapshot(ID, "SETTLED", 8));

            assertThat(chat.click("立即手结交割")).contains("操作原因");
            assertThat(chat.send("竞拍到期")).contains("再次确认", NOW.toString(), "竞拍到期");
            verify(auctions, never()).settleNow(any(), anyLong(), any(), any());

            assertThat(chat.click("确认立即手结交割")).contains("SETTLED", "版本 8");
            verify(auctions).settleNow(ID, 7, "竞拍到期", chat.actor());
        }

        @Test
        @DisplayName("取消原因只生成影响预览，最终人数和积分取自退款回执")
        void cancellationUsesConfirmedVersionAndActualRefund() {
            show("ACTIVE", FUTURE);
            when(auctions.cancel(ID, 7, REASON, chat.actor()))
                    .thenReturn(new AuctionCancellationSnapshot(ID, "CANCELLED", 8, 3, 1200));

            assertThat(chat.click(CANCEL)).contains("取消原因", "/cancel");
            assertThat(chat.send(REASON)).contains("再次确认", "2 人", "900 积分", "版本 7");
            verify(auctions, never()).cancel(any(), anyLong(), any(), any());

            assertThat(chat.click("确认" + CANCEL)).contains("CANCELLED", "版本 8", "实际退款 3 人", "1200 积分");
            verify(auctions).cancel(ID, 7, REASON, chat.actor());
        }

        static Stream<@Nullable String> invalidReasons() {
            return Stream.of(null, "  ", "原".repeat(501), "\u00a0", "token=private", "/auctions");
        }

        @ParameterizedTest
        @MethodSource("invalidReasons")
        @DisplayName("无效回复保留取消步骤，下一条有效原因仍可进入确认")
        void keepsInvalidReasonPending(@Nullable String invalid) {
            show("SCHEDULED", FUTURE);
            chat.click(CANCEL);

            assertThat(chat.send(invalid)).contains("取消原因");
            assertThat(chat.send(REASON)).contains("再次确认");
            verify(auctions, never()).cancel(any(), anyLong(), any(), any());
        }

        @Test
        @DisplayName("输入期间出现新版本时拒绝签发旧版本的退款确认卡")
        void conflictsWhileTyping() {
            show("ACTIVE", FUTURE);
            chat.click(CANCEL);
            when(auctions.auctionDetail(ID)).thenReturn(detail("ACTIVE", FUTURE, 8));

            assertThat(chat.send(REASON)).contains("409", "刷新");
            assertThat(chat.click("刷新场次")).contains("版本 8");
        }

        @Test
        @DisplayName("确认后发生写冲突时提示 409 和刷新，不自动重试")
        void reportsWriteConflict() {
            show("ACTIVE", FUTURE);
            chat.click(CANCEL);
            chat.send(REASON);
            when(auctions.cancel(ID, 7, REASON, chat.actor())).thenThrow(new ConflictException("场次版本已变更"));

            assertThat(chat.click("确认" + CANCEL)).contains("409", "版本已变更", "刷新");
            verify(auctions).cancel(ID, 7, REASON, chat.actor());
        }
    }

    private void show(String status, Instant deadline) {
        when(auctions.auctionDetail(ID)).thenReturn(detail(status, deadline, 7));
        chat.send(DETAIL);
    }

    private static AuctionDetailSnapshot detail(String status, Instant deadline, long version) {
        boolean active = "ACTIVE".equals(status);
        return new AuctionDetailSnapshot(ID, "春季场", status, version,
                200, active ? 600L : null, active ? 5 : 0,
                active ? 2 : 0, active ? BigInteger.valueOf(900) : BigInteger.ZERO,
                NOW.minusSeconds(600), active ? NOW.minusSeconds(30) : deadline, deadline);
    }
}
