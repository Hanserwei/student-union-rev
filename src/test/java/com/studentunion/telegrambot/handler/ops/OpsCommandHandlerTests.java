package com.studentunion.telegrambot.handler.ops;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;

import com.studentunion.media.api.MediaJobBrief;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaPurgeSnapshot;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.system.IncompletePublicationStatus;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationMetadata;
import com.studentunion.shared.system.PublicationStats;
import com.studentunion.shared.system.resubmission.FailedResubmissionResult;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.testsupport.AdminCommandChat;

import static com.studentunion.telegrambot.testsupport.AdminCommandChat.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("后台运维私聊")
class OpsCommandHandlerTests {
    private static final PageQuery FIRST_FIVE = PageQuery.of(0, 5);
    private static final UUID JOB = UUID.randomUUID();
    private static final PublicationMetadata FAILED = event(Status.FAILED, null);
    private static final String SINGLE = "单条重投 1";
    private static final String ALL = "重投全部失败事件";
    private static final String RETRY = "重试该失败任务 1";
    private static final String PURGE = "执行分批清理";
    private static final String REASON = "队列恢复，按工单复核后执行";

    private final ModulithEventOpsService events = mock();
    private final MediaOpsPort media = mock();
    private final AdminCommandChat chat = new AdminCommandChat(OpsCommandHandler.class, events, media);

    @Nested
    @DisplayName("权限和输入步骤")
    class ReasonChecks {
        @Test
        @DisplayName("仅具审核角色的账号不可打开运维面板")
        void deniesReviewer() {
            chat.revokeAdmin();

            assertThat(chat.send("/ops")).contains("权限不足");
            verifyNoInteractions(events, media);
        }

        @Test
        @DisplayName("操作员撤权后旧面板无法读取媒体统计")
        void deniesPanelSwitch() {
            showEvents();
            chat.revokeAdmin();

            assertThat(chat.click("媒体运维")).contains("权限不足");
            verifyNoInteractions(media);
        }

        @Test
        @DisplayName("输入期间失去管理员权限时不能执行重投")
        void deniesReply() {
            showEvents();
            chat.click(SINGLE);
            chat.revokeAdmin();

            assertThat(chat.send(REASON)).contains("权限不足");
            verify(events, never()).resubmit(any(), anyString());
        }

        static Stream<Arguments> invalidInputs() {
            return Stream.of(SINGLE, ALL, RETRY, PURGE).flatMap(label -> Stream
                    .of(null, " \n\t", "原".repeat(501), "/ops").map(input -> Arguments.of(label, input)));
        }

        @ParameterizedTest
        @MethodSource("invalidInputs")
        @DisplayName("单条和批量写入均先等待有效原因，无效输入不触发操作")
        void rejectsInvalidReasons(String label, @Nullable String input) {
            showEvents();
            if (RETRY.equals(label) || PURGE.equals(label)) {
                openMedia();
            }
            assertThat(chat.click(label)).contains("原因", "/cancel");

            assertThat(chat.send(input)).contains("1 至 500");

            verify(events, never()).resubmit(any(), anyString());
            verify(events, never()).resubmitFailed(anyInt(), anyString());
            verify(media, never()).retryJob(any(), anyString(), any());
            verify(media, never()).purgeExpired(anyInt(), anyBoolean(), any(), any());
        }

        @Test
        @DisplayName("清理警告发送失败后不把下一条消息误作清理授权")
        void doesNotArmUnannouncedPurge() {
            showEvents();
            openMedia();
            chat.failNextPrompt();

            assertThat(chat.click(PURGE)).contains("消息发送失败");
            assertThat(chat.send(REASON)).contains("无法识别");
            verify(media, never()).purgeExpired(anyInt(), anyBoolean(), any(), any());
        }

        @Test
        @DisplayName("认领令牌提前过期时不重投并结束旧步骤")
        void discardsExpiredRequest() {
            showEvents();
            chat.click(ALL);
            chat.expireTokens();

            assertThat(chat.send(REASON)).contains("409", "过期");
            assertThat(chat.send("/ops")).contains("事件健康");
            verify(events, never()).resubmitFailed(anyInt(), anyString());
        }

        @Test
        @DisplayName("确认前被撤销管理员角色时拒绝操作，不接受旧确认卡的权限")
        void deniesConfirmation() {
            showEvents();
            chat.click(ALL);
            chat.send(REASON);
            chat.revokeAdmin();

            assertThat(chat.click("确认执行")).contains("权限不足");
            verify(events, never()).resubmitFailed(anyInt(), anyString());
        }

        @Test
        @DisplayName("取消已签发的销毁确认卡后，旧令牌不能触发写入")
        void rejectsCancelledConfirmation() {
            showEvents();
            openMedia();
            chat.click(PURGE);
            chat.send(REASON);
            String token = Objects.requireNonNull(chat.buttons().getFirst().callbackData());

            chat.send("/cancel");

            assertThat(chat.clickToken(token)).contains("失效");
            verify(media, never()).purgeExpired(anyInt(), anyBoolean(), any(), any());
        }

        @Test
        @DisplayName("取消输入后普通文本不能再执行先前的清理")
        void cancelsPendingPurge() {
            showEvents();
            openMedia();
            chat.click(PURGE);

            chat.send("/cancel");

            assertThat(chat.send(REASON)).contains("无法识别");
            verify(media, never()).purgeExpired(anyInt(), anyBoolean(), any(), any());
        }
    }

    @Nested
    @DisplayName("事件健康与重投")
    class Publications {
        @Test
        @DisplayName("按最近投递时刻严格过滤超过五分钟的等待项，失败和停滞合计最多五条")
        void showsFirstFiveIssues() {
            PublicationMetadata processing = event(Status.PROCESSING, null);
            PublicationMetadata boundary = event(Status.PUBLISHED, NOW.minusSeconds(300));
            PublicationMetadata stale = event(Status.PUBLISHED, null);
            PublicationMetadata claimed = event(Status.RESUBMITTED, NOW.minusSeconds(301));
            PublicationMetadata recent = event(Status.RESUBMITTED, NOW.minusSeconds(1));
            PublicationMetadata sixth = event(Status.FAILED, null);
            List<PublicationMetadata> rows = List.of(processing, boundary, stale, claimed, recent, FAILED,
                    event(Status.FAILED, null), event(Status.FAILED, null), sixth);
            var page = PageQuery.of(0, PageQuery.MAX_SIZE);
            when(events.stats()).thenReturn(new PublicationStats(9, 4, 1, 2, 89));
            when(events.incomplete(null, null, null, page)).thenReturn(new PageResult<>(rows, page, 9));

            String text = chat.send("/ops");

            assertThat(text).contains("未完成 9", "失败 4", "停滞超过 5 分钟 2", "近 24 小时完成 89",
                    stale.id().toString(), claimed.id().toString(), FAILED.id().toString())
                    .doesNotContain(processing.id().toString(), boundary.id().toString(), recent.id().toString(),
                            sixth.id().toString());
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text)
                    .contains(SINGLE, "单条重投 3", ALL, "媒体运维").doesNotContain("单条重投 2", "单条重投 6");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::url)
                    .contains("https://console.example.org/admin/ops/events");
        }

        @Test
        @DisplayName("首批均在处理时继续向后寻找停滞发布")
        void findsStaleBeyondFirstPage() {
            var first = PageQuery.of(0, PageQuery.MAX_SIZE);
            var next = PageQuery.of(1, PageQuery.MAX_SIZE);
            List<PublicationMetadata> busy = IntStream.range(0, first.size())
                    .mapToObj(_ -> event(Status.PROCESSING, null)).toList();
            PublicationMetadata stale = event(Status.PUBLISHED, null);
            when(events.stats()).thenReturn(new PublicationStats(101, 0, 100, 1, 5));
            when(events.incomplete(null, null, null, first)).thenReturn(new PageResult<>(busy, first, 101));
            when(events.incomplete(null, null, null, next)).thenReturn(new PageResult<>(List.of(stale), next, 101));

            assertThat(chat.send("/ops")).contains(stale.id().toString(), "停滞");
        }

        static Stream<String> validReasons() {
            return Stream.of("补", "原".repeat(500));
        }

        @ParameterizedTest
        @MethodSource("validReasons")
        @DisplayName("单条重投透传边界长度理由，在实际管理员审计上下文中调用")
        void resubmitsAsAdmin(String reason) {
            showEvents();
            chat.click(SINGLE);
            var resolver = new CurrentUserResolver(new AuthenticationTrustResolverImpl());
            when(events.resubmit(FAILED.id(), reason)).thenAnswer(_ -> {
                assertThat(resolver.resolve()).isEqualTo(chat.actor());
                return new PublicationMetadata(FAILED.id(), "listener", "Event", Status.RESUBMITTED,
                        FAILED.publicationDate(), NOW, 2);
            });

            assertThat(chat.send(reason)).contains("原因已收录").doesNotContain(reason);
            verify(events, never()).resubmit(any(), anyString());
            assertThat(chat.click("确认执行")).contains(FAILED.id().toString(), "RESUBMITTED");
            verify(events).resubmit(FAILED.id(), reason);
            assertThat(resolver.resolve().isGuest()).isTrue();
        }

        @Test
        @DisplayName("全部失败重投沿用零秒筛选，积压减少时继续处理下一批并汇总实际受理量")
        void resubmitsMultipleBatches() {
            showEvents();
            chat.click(ALL);
            when(events.stats()).thenReturn(new PublicationStats(103, 103, 0, 0, 0),
                    new PublicationStats(3, 3, 0, 0, 100));
            when(events.resubmitFailed(0, REASON)).thenReturn(new FailedResubmissionResult(100, 100, true),
                    new FailedResubmissionResult(3, 2, false));

            assertThat(chat.send(REASON)).contains("原因已收录").doesNotContain(REASON);
            assertThat(chat.click("确认执行")).contains("选中 103 条", "实际受理重投 102 条");
        }

        @Test
        @DisplayName("存在无法认领的候选时停止，避免无限重投失败队首")
        void stopsAtBlockedBatch() {
            showEvents();
            chat.click(ALL);
            when(events.resubmitFailed(0, REASON)).thenReturn(new FailedResubmissionResult(100, 0, true));

            assertThat(chat.send(REASON)).contains("原因已收录").doesNotContain(REASON);
            assertThat(chat.click("确认执行")).contains("实际受理重投 0 条", "刷新");
            verify(events).resubmitFailed(0, REASON);
        }

        @Test
        @DisplayName("重投后立即失败的记录仍占据队首时不循环领取")
        void stopsWhenFailuresReturnImmediately() {
            showEvents();
            chat.click(ALL);
            when(events.stats()).thenReturn(new PublicationStats(101, 101, 0, 0, 0));
            when(events.resubmitFailed(0, REASON)).thenReturn(new FailedResubmissionResult(100, 100, true));

            assertThat(chat.send(REASON)).contains("原因已收录").doesNotContain(REASON);
            assertThat(chat.click("确认执行")).contains("实际受理重投 100 条", "刷新");
            verify(events).resubmitFailed(0, REASON);
        }
    }

    @Nested
    @DisplayName("媒体任务与分批清理")
    class Evidence {
        @Test
        @DisplayName("全站媒体统计和白名单任务摘要附管理台链接，可切回事件面板")
        void showsOnlyMediaMetadata() {
            showEvents();

            assertThat(openMedia()).contains("待处理 6", "处理中 2", "失败 1", "过期 9", "孤立 4",
                    "近 24 小时拒绝访问 8", JOB.toString(), "3/3").doesNotContain("private/key");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::url)
                    .contains("https://console.example.org/admin/ops/media");
            assertThat(chat.click("事件健康")).contains("Modulith 事件健康");
        }

        @Test
        @DisplayName("重试只按按钮中的任务标识执行，保留审计理由和主体")
        void retriesAsAdmin() {
            showEvents();
            openMedia();
            assertThat(chat.click(RETRY)).contains(JOB.toString());
            assertThat(chat.send("  ")).contains("操作原因");
            when(media.retryJob(JOB, REASON, chat.actor())).thenReturn(job("PENDING"));

            assertThat(chat.send(REASON)).contains("原因已收录").doesNotContain(REASON);
            assertThat(chat.click("确认执行")).contains(JOB.toString(), "PENDING").doesNotContain("private/key");
            verify(media).retryJob(JOB, REASON, chat.actor());
        }

        @Test
        @DisplayName("凭证清理默认每类五十份，透传审计数据并显示两类实际销毁数及剩余提示")
        void purgesBothQueues() {
            showEvents();
            openMedia();
            assertThat(chat.click(PURGE)).contains("每类最多 50", "无法撤销");
            when(media.purgeExpired(50, true, REASON, chat.actor()))
                    .thenReturn(new MediaPurgeSnapshot(15, 8, false, true));

            assertThat(chat.send(REASON)).contains("原因已收录").doesNotContain(REASON);
            verify(media, never()).purgeExpired(anyInt(), anyBoolean(), any(), any());
            assertThat(chat.click("确认执行")).contains("过期凭证 15 份", "孤立凭证 8 份", "仍有待清理");
            verify(media).purgeExpired(50, true, REASON, chat.actor());
        }

        @Test
        @DisplayName("任务状态冲突时结束步骤，不把下一条消息当作新的重试")
        void finishesOnConflict() {
            showEvents();
            openMedia();
            chat.click(RETRY);
            when(media.retryJob(JOB, REASON, chat.actor())).thenThrow(new ConflictException("凭证已过期"));

            assertThat(chat.send(REASON)).contains("原因已收录").doesNotContain(REASON);
            assertThat(chat.click("确认执行")).contains("409", "刷新");
            assertThat(chat.send(REASON)).contains("无法识别");
            verify(media).retryJob(JOB, REASON, chat.actor());
        }
    }

    @Test
    @DisplayName("健康面板不提供批量重投和凭证清理，仍可切页和刷新")
    void hidesEmptyMaintenance() {
        when(events.stats()).thenReturn(new PublicationStats(0, 0, 0, 0, 17));
        when(media.stats(null)).thenReturn(new MediaStatsSnapshot(0, 0, 0, 0, 0, 0));

        chat.send("/ops");

        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text)
                .contains("● 事件健康", "↻ 刷新", "← 返回首页").doesNotContain(ALL);
        chat.click("媒体运维");
        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text)
                .contains("● 媒体运维", "↻ 刷新", "← 返回首页").doesNotContain(PURGE);
    }

    private void showEvents() {
        when(events.stats()).thenReturn(new PublicationStats(1, 1, 0, 0, 19));
        when(events.incomplete(IncompletePublicationStatus.FAILED, null, null, FIRST_FIVE))
                .thenReturn(new PageResult<>(List.of(FAILED), FIRST_FIVE, 1));
        chat.send("/ops");
    }

    private String openMedia() {
        when(media.stats(null)).thenReturn(new MediaStatsSnapshot(6, 2, 1, 9, 4, 8));
        when(media.failedJobs(null, FIRST_FIVE))
                .thenReturn(new PageResult<>(List.of(job("FAILED")), FIRST_FIVE, 1));
        return chat.click("媒体运维");
    }

    private static MediaJobBrief job(String status) {
        return new MediaJobBrief(JOB, "private/key", status, 3, 3, NOW.plusSeconds(3600), NOW);
    }

    private static PublicationMetadata event(Status status, @Nullable Instant lastAttempt) {
        return new PublicationMetadata(UUID.randomUUID(), "listener", "ExampleEvent", status, NOW.minusSeconds(600),
                lastAttempt, 1);
    }
}
