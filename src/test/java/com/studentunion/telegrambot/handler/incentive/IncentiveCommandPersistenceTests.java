package com.studentunion.telegrambot.handler.incentive;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.ManualAdjustmentSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;
import com.studentunion.telegrambot.state.BotCallbackRepository;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("人工调账确认的持久化边界")
class IncentiveCommandPersistenceTests {
    private static final TelegramUser SENDER = new TelegramUser(5001, false, null);
    private static final TelegramChat PRIVATE = new TelegramChat(SENDER.id(), "private");
    private static final String REASON = "核对差额";
    private final UUID memberId = UUID.randomUUID();

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    TelegramUpdateDispatcher dispatcher;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    IncentiveOpsPort incentives;
    @Autowired
    BotSecurityContextRunner security;
    @MockitoBean
    TelegramApiClient api;
    @MockitoBean
    TelegramOperatorLookup operators;
    @MockitoBean
    IdentityOpsPort identity;
    @MockitoBean
    UserProfileLookup profiles;

    @Test
    @DisplayName("真实分发器重复点击只认领一次，按回调表中的键重试仍得到原分录")
    void postsOnce() {
        TelegramOperator admin = stubAdminAndMember();
        dispatcher.dispatch(message(1, "/adjust autumn points + 25"));
        dispatcher.dispatch(message(2, REASON));
        String data = confirmationData();
        String key = jdbc.sql("""
                SELECT idempotency_key FROM telegram_bot_callback_action
                 WHERE token_id = ? AND operator_id = ? AND consumed_at IS NULL
                """).params(data.substring(BotCallbackRepository.PREFIX.length()), admin.userId())
                .query(String.class).single();
        assertThat(key).isNotBlank();
        security.run(admin, () -> assertThat(incentives.accountSnapshot(memberId).availablePoints()).isZero());

        dispatcher.dispatch(click(3, data));
        dispatcher.dispatch(click(4, data));

        verify(api).editMessageText(any(), any());
        security.run(admin, () -> {
            IncentiveAccountSnapshot posted = incentives.accountSnapshot(memberId);
            assertThat(posted.availablePoints()).isEqualTo(25);
            assertThat(posted.recentPointsEntries()).hasSize(1);
            var retry = new AccountAdjustmentCommand("POINTS", "CREDIT", 25, key, REASON);
            ManualAdjustmentSnapshot receipt = incentives.adjustAccount(memberId, retry, admin.actor());
            assertThat(receipt.ledgerEntryId()).isEqualTo(posted.recentPointsEntries().getFirst().id());
            assertThat(incentives.accountSnapshot(memberId)).isEqualTo(posted);
        });
    }

    @Test
    @DisplayName("账本查询暂时失败后原始更新可重试，最终只有一条新分录")
    void retriesRolledBackAdjustment() {
        stubAdminAndMember();
        dispatcher.dispatch(message(19, "/adjust autumn points + 25"));
        dispatcher.dispatch(message(20, REASON));
        String data = confirmationData();
        when(profiles.accountExists(memberId)).thenThrow(new TransientDataAccessResourceException("临时失败"))
                .thenReturn(true);
        int before = entries();

        assertThatThrownBy(() -> dispatcher.dispatch(click(21, data)))
                .isInstanceOf(TransientDataAccessResourceException.class);
        dispatcher.dispatch(click(21, data));
        dispatcher.dispatch(click(22, data));

        assertThat(entries()).isEqualTo(before + 1);
        verify(api).editMessageText(any(), any());
    }

    @Test
    @DisplayName("取消后对同一会员同金额重开，旧确认不能记账或清除新的确认")
    void cancelledCardCannotConsumeReplacement() {
        stubAdminAndMember();
        String old = prepare(50);
        dispatcher.dispatch(message(52, "/cancel"));
        String replacement = prepare(53);

        dispatcher.dispatch(click(55, old));

        assertThat(entries()).isZero();
        assertThat(audits()).isZero();
        dispatcher.dispatch(click(56, replacement));
        assertThat(entries()).isOne();
        assertThat(audits()).isOne();
    }

    @Test
    @DisplayName("按钮有效期长于对话时，步骤到期也会阻止确认")
    void expiredConfirmation() {
        stubAdminAndMember();
        String data = prepare(60);
        jdbc.sql("""
                UPDATE telegram_bot_conversation
                SET updated_at = now() - INTERVAL '1 hour', expires_at = now() - INTERVAL '1 minute'
                WHERE telegram_user_id = ?
                """).param(SENDER.id()).update();

        dispatcher.dispatch(click(62, data));

        assertThat(entries()).isZero();
        assertThat(audits()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("取消和确认同时等待私聊锁，先取得锁的更新决定唯一业务结果")
    void concurrentCancelAndConfirm(boolean cancelFirst) throws Exception {
        stubAdminAndMember();
        int start = cancelFirst ? 70 : 80;
        String data = prepare(start);
        TelegramUpdate cancel = message(start + 2, "/cancel");
        TelegramUpdate confirm = click(start + 3, data);

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> waiting = transactions.execute(_ -> {
                jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('telegram-dialog:' || CAST(? AS text), 0))")
                        .param(SENDER.id()).query((rs, row) -> true).single();
                Future<?> first = pool.submit(() -> dispatcher.dispatch(cancelFirst ? cancel : confirm));
                awaitDialogQueue(1);
                Future<?> second = pool.submit(() -> dispatcher.dispatch(cancelFirst ? confirm : cancel));
                awaitDialogQueue(2);
                return List.of(first, second);
            });
            for (Future<?> update : waiting) {
                update.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(entries()).isEqualTo(cancelFirst ? 0 : 1);
        assertThat(audits()).isEqualTo(cancelFirst ? 0 : 1);
    }

    @Test
    @DisplayName("提示仍在发送时取消对话，旧调用返回后不能恢复步骤")
    void cancelsDuringPrompt() throws Exception {
        stubAdminAndMember();
        var sent = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        doAnswer(_ -> {
            sent.countDown();
            resume.await(5, TimeUnit.SECONDS);
            return null;
        }).when(api).sendMessage(eq(SENDER.id()),
                org.mockito.ArgumentMatchers.<TelegramText>argThat(text -> text.text().contains("请回复")));
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> task = executor.submit(() -> dispatcher.dispatch(message(45, "/adjust autumn points + 25")));
            assertThat(sent.await(5, TimeUnit.SECONDS)).isTrue();
            dispatcher.dispatch(message(46, "/cancel"));
            resume.countDown();
            task.get();

            assertThat(jdbc.sql("SELECT count(*) FROM telegram_bot_conversation WHERE telegram_user_id = ?")
                    .param(SENDER.id()).query(Integer.class).single()).isZero();
        }
    }

    /** 身份端口返回固定账号，分发、状态存储、激励账本与审计走真实 Spring Bean。 */
    private TelegramOperator stubAdminAndMember() {
        UUID id = UUID.randomUUID();
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.MEMBER, ActorRole.ADMIN));
        var admin = new TelegramOperator(id, "admin", "管理员", actor, SENDER.id());
        when(operators.findActiveOperator(SENDER.id())).thenReturn(Optional.of(admin));
        when(profiles.accountExists(memberId)).thenReturn(true);
        var member = new IdentityUserBrief(memberId, "autumn", "小秋", "ACTIVE", Set.of(ActorRole.MEMBER), true, 1);
        when(identity.findByUsername(member.username())).thenReturn(Optional.of(member));
        return admin;
    }

    /** 等待两个独立事务按指定次序入队，再释放测试线程持有的同一把私聊锁。 */
    private void awaitDialogQueue(int count) {
        await().pollInSameThread().until(() -> jdbc.sql("""
                SELECT count(*) FROM pg_locks
                WHERE locktype = 'advisory' AND NOT granted AND pg_backend_pid() = ANY(pg_blocking_pids(pid))
                """).query(Integer.class).single() == count);
    }

    private String prepare(int start) {
        dispatcher.dispatch(message(start, "/adjust autumn points + 25"));
        dispatcher.dispatch(message(start + 1, REASON));
        return confirmationData();
    }

    private String confirmationData() {
        ArgumentCaptor<TelegramText> content = ArgumentCaptor.forClass(TelegramText.class);
        verify(api, org.mockito.Mockito.atLeast(2)).sendMessage(eq(SENDER.id()), content.capture());
        String data = Objects.requireNonNull(content.getValue().replyMarkup())
                .inlineKeyboard().getFirst().getFirst().callbackData();
        return Objects.requireNonNull(data);
    }

    private static TelegramUpdate message(long id, String text) {
        return new TelegramUpdate(id, new TelegramMessage(id, PRIVATE, SENDER, 100, text), null);
    }

    private static TelegramUpdate click(long id, String data) {
        var original = new TelegramMessage(12, PRIVATE, new TelegramUser(71, true, null), 100, "确认");
        return new TelegramUpdate(id, null, new TelegramCallbackQuery("q" + id, SENDER, original, data));
    }

    private int audits() {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id = ?")
                .param(memberId.toString()).query(Integer.class).single();
    }

    private int entries() {
        return jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id = ?").param(memberId).query(Integer.class)
                .single();
    }
}
