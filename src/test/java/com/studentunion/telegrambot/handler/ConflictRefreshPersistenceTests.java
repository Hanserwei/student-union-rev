package com.studentunion.telegrambot.handler;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.testsupport.BotReplyRecorder;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@SpringBootTest(properties = "app.telegram-bot.banner.enabled=false")
@Sql(scripts = {"/catalog/discovery.sql",
        "/report/workbench.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@DisplayName("私聊事务结束后的刷新和提示补偿")
class ConflictRefreshPersistenceTests {
    private static final TelegramChat CHAT = new TelegramChat(821, "private");
    private static final TelegramUser SENDER = new TelegramUser(CHAT.id(), false, null);
    private static final CityCode CITY = new CityCode("cd");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    TelegramUpdateDispatcher dispatcher;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    BotConversationRepository steps;
    @MockitoSpyBean
    CatalogOpsPort catalog;
    @MockitoSpyBean
    ReportOpsPort reports;
    @MockitoBean
    TelegramOperatorLookup operators;
    @MockitoBean
    TelegramApiClient api;

    private final TelegramOperator operator = admin();
    private BotReplyRecorder replies;

    private static TelegramOperator admin() {
        UUID id = UUID.randomUUID();
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.ADMIN));
        return new TelegramOperator(id, "admin", "管理员", actor, CHAT.id());
    }

    @BeforeEach
    void bind() {
        when(operators.findActiveOperator(CHAT.id())).thenReturn(Optional.of(operator));
        replies = new BotReplyRecorder(CHAT.id(), api);
    }

    @Test
    @DisplayName("专区移到偏移上限外后，回滚仅重签原城详情，重按写按钮也不再次调用下架")
    void refreshesMovedCollection() {
        UUID id = jdbc.sql("SELECT id FROM collection WHERE slug = 'mixed'").query(UUID.class).single();
        command(11, "/collections cd");
        String write = button("1. 下架 混合专区");
        jdbc.sql("UPDATE collection SET version = 1, sort_order = 20000 WHERE id = ?").param(id).update();
        jdbc.sql("""
                INSERT INTO collection (city_code, slug, title, rule_mode, sort_order)
                SELECT 'cd', 'other' || n, '其他专区', 'MANUAL', n FROM generate_series(1, 10100) n
                """).update();

        assertThat(click(12, write)).contains("409");
        String refresh = button(BotCardPresenter.REFRESH);
        assertThat(click(13, write)).contains("失效");
        assertThat(click(14, refresh)).contains("混合专区", "版本号：1").doesNotContain("其他专区");
        assertThat(click(15, refresh)).contains("混合专区");

        verify(catalog).setCollectionPublished(id, 0, false, CITY.value(), operator.actor());
        assertThat(jdbc.sql("SELECT publish_status FROM collection WHERE id = ?").param(id).query(String.class)
                .single()).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("报告置顶写入冲突后刷新同城操作控件，重复点击旧卡不能重放修改")
    void refreshesReportControls() {
        UUID id = UUID.fromString("60000000-0000-0000-0000-000000000002");
        command(21, "/report_pin " + id);
        String write = button("取消置顶");
        jdbc.sql("UPDATE report SET version = 4, pinned = false WHERE id = ?").param(id).update();

        assertThat(click(22, write)).contains("409");
        String refresh = button(BotCardPresenter.REFRESH);
        assertThat(click(23, write)).contains("失效");
        assertThat(click(24, refresh)).contains("未置顶", "版本 4", id.toString());

        assertThat(button("置顶")).isNotBlank();
        verify(reports).pinReport(id, false, 0, CITY.value(), operator.actor());
        assertThat(jdbc.sql("SELECT version FROM report WHERE id = ?").param(id).query(Long.class).single())
                .isEqualTo(4);
    }

    @Test
    @DisplayName("下架提示在提交后才交付，网络故障只清除刚保存的输入步骤")
    void compensatesAfterCommit() {
        command(31, "/listing A10");
        String write = button("下架");
        doAnswer(_ -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(steps.findActive(operator)).isPresent();
            throw mock(TelegramApiException.class);
        }).when(api).editMessageText(any(), any());

        assertThat(click(32, write)).contains("消息发送失败");

        assertThat(steps.findActive(operator)).isEmpty();
        assertThat(jdbc.sql("SELECT status FROM telegram_bot_update_receipt WHERE update_id = 32")
                .query(String.class).single()).isEqualTo("DONE");
    }

    private void command(long id, String text) {
        dispatcher.dispatch(new TelegramUpdate(id, new TelegramMessage(id, CHAT, SENDER, 10, text), null));
    }

    private String button(String label) {
        return replies.buttons().stream().filter(button -> label.equals(button.text()))
                .map(button -> Objects.requireNonNull(button.callbackData())).findFirst()
                .orElseThrow(() -> new AssertionError("找不到按钮 " + label + "，收到 " + replies.last().text()));
    }

    private String click(long id, String token) {
        replies.reset();
        var message = new TelegramMessage(21, CHAT, null, 10, null);
        var callback = new TelegramCallbackQuery("q" + id, SENDER, message, token);
        dispatcher.dispatch(new TelegramUpdate(id, null, callback));
        return replies.last().text();
    }
}
