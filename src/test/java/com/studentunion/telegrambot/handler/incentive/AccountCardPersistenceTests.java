package com.studentunion.telegrambot.handler.incentive;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.jdbc.testsupport.PostgresReadBarrier;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("真实私聊事务中的核账和调账定位")
class AccountCardPersistenceTests extends AdminWriteHttp {
    private static final TelegramUser SENDER = new TelegramUser(8531, false, null);
    private final UUID operatorId = UUID.randomUUID();
    private final TelegramOperator admin = new TelegramOperator(operatorId, "admin", "管理员",
            new CurrentUser(operatorId.toString(), Set.of(ActorRole.ADMIN, ActorRole.MEMBER)), SENDER.id());

    @Autowired
    TelegramUpdateDispatcher dispatcher;
    @Autowired
    IncentiveOpsPort incentives;
    @Autowired
    BotSecurityContextRunner security;
    @Autowired
    TransactionTemplate transactions;
    @MockitoBean
    TelegramOperatorLookup operators;
    @MockitoBean
    TelegramApiClient api;

    @BeforeEach
    void operator() {
        when(operators.findActiveOperator(SENDER.id())).thenReturn(Optional.of(admin));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    @DisplayName("昵称相同且 Java 忽略大小写后相等时，调账仍按数据库登录规则选中停用会员")
    void resolvesOnlyLoginName(int order) {
        String username = "sam" + order;
        UUID target = insert(username, "SUSPENDED", order);
        UUID similar = insert("ſam" + order, "ACTIVE", 3 - order);

        dispatch(order, "/adjust SAM" + order + " points + 5");

        assertThat(card()).contains(username, target.toString()).doesNotContain(similar.toString());
        assertThat(jdbc.sql("""
                SELECT payload_json ->> 'userId' FROM telegram_bot_conversation WHERE operator_id = ?
                """).param(operatorId).query(String.class).single()).isEqualTo(target.toString());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    @DisplayName("首次开户和已有余额并发调账时，卡片中的余额和流水同属提交前或提交后")
    void consistentSnapshot(int previous) throws Exception {
        UUID target = insert("ledger" + previous, "ACTIVE", 0);
        if (previous > 0) {
            credit(target, 10);
        }

        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> read = transactions.execute(_ -> {
                credit(target, 25);
                // 旧实现会先读取未变的余额，直到单独读取流水才被阻塞。
                jdbc.sql("LOCK TABLE points_ledger IN ACCESS EXCLUSIVE MODE").update();
                Future<?> result = workers.submit(() -> dispatch(10 + previous, "/account " + target));
                PostgresReadBarrier.awaitReader(jdbc, "points_ledger");
                return result;
            });
            read.get(10, TimeUnit.SECONDS);
        }

        String text = card();
        boolean posted = text.contains("可用 +25");
        assertThat(text).contains("可用积分 " + (previous * 10 + (posted ? 25 : 0)) + " ·");
        if (previous > 0) {
            assertThat(text).contains("可用 +10");
        } else if (!posted) {
            assertThat(text).contains("暂无流水");
        }
    }

    @Test
    @DisplayName("核账只返回最近五笔分录，且保留余额中的更早历史")
    void latestFive() {
        UUID target = insert("recent", "ACTIVE", 0);
        for (int amount = 1; amount <= 6; amount++) {
            credit(target, amount);
        }

        dispatch(21, "/account recent");

        assertThat(card()).contains("可用积分 21").containsSubsequence("可用 +6", "可用 +5", "可用 +4", "可用 +3", "可用 +2")
                .doesNotContain("可用 +1 ");
    }

    private UUID insert(String username, String status, int order) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO user_account (id, username, display_name, invite_code, status, created_at)
                VALUES (?, ?, 'sam' || CAST(? AS text), ?, ?, DATE '2026-01-01' + CAST(? AS int))
                """)
                .params(id, username, username.substring(3), id.toString().replace("-", "").toUpperCase(Locale.ROOT),
                        status, order)
                .update();
        return id;
    }

    private void credit(UUID target, long amount) {
        var command = new AccountAdjustmentCommand("POINTS", "CREDIT", amount, UUID.randomUUID().toString(), "核对差额");
        security.run(admin, () -> incentives.adjustAccount(target, command, admin.actor()));
    }

    private void dispatch(int id, String text) {
        var message = new TelegramMessage(id, new TelegramChat(SENDER.id(), "private"), SENDER, 100, text);
        dispatcher.dispatch(new TelegramUpdate(id, message, null));
    }

    private String card() {
        ArgumentCaptor<TelegramText> card = ArgumentCaptor.forClass(TelegramText.class);
        verify(api).sendMessage(eq(SENDER.id()), card.capture());
        return card.getValue().text();
    }
}
