package com.studentunion.telegrambot.handler.ops;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.WithActor;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.BotConfirmation;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversationRepository;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@WithActor(ActorRole.ADMIN)
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("私聊运维确认的事务边界")
class OpsConfirmationPersistenceTests {
    private static final String REASON = "核对存储恢复";
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private final UUID user = UUID.randomUUID();
    private final CurrentUser actor = new CurrentUser(user.toString(), Set.of(ActorRole.ADMIN));
    private final UUID job = UUID.randomUUID();

    @Autowired
    TelegramUpdateDispatcher dispatcher;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    BotConversationRepository conversations;
    @Autowired
    BotCallbackRepository callbacks;
    @MockitoBean
    TelegramOperatorLookup operators;
    @MockitoBean
    TelegramApiClient api;
    @MockitoSpyBean
    MediaOpsPort media;

    @Test
    @DisplayName("任务重置后事务临时失败，重投原更新只提交一次任务重置与审计")
    void retriesSameUpdate() {
        failedJob();
        TelegramUpdate click = confirmation(41, OpsPanels.RETRY);
        doAnswer(call -> {
            call.callRealMethod();
            throw new TransientDataAccessResourceException("写入中断");
        }).doCallRealMethod().when(media).retryJob(job, REASON, actor);

        assertThatThrownBy(() -> dispatcher.dispatch(click)).isInstanceOf(TransientDataAccessResourceException.class);
        assertThat(receipt(click)).isEmpty();
        assertThat(status()).isEqualTo("FAILED");
        assertThat(audits()).isZero();

        dispatcher.dispatch(click);
        dispatcher.dispatch(click);

        assertThat(receipt(click)).contains("DONE");
        assertThat(status()).isEqualTo("PENDING");
        assertThat(audits()).isOne();
        verify(api).editMessageText(any(), any());
    }

    @Test
    @DisplayName("物理清理中断保留核对收据，原更新再次到达不会重新启动整批")
    void neverReplaysPurge() {
        TelegramUpdate click = confirmation(42, OpsPanels.PURGE);
        doThrow(new TransientDataAccessResourceException("分批中断")).when(media)
                .purgeExpired(50, true, REASON, actor);

        assertThatThrownBy(() -> dispatcher.dispatch(click)).isInstanceOf(TransientDataAccessResourceException.class);
        dispatcher.dispatch(click);

        assertThat(receipt(click)).contains("REVIEW");
        verify(media).purgeExpired(50, true, REASON, actor);
    }

    private TelegramUpdate confirmation(long id, String operation) {
        var operator = new TelegramOperator(user, "admin", "管理员", actor, id);
        when(operators.findActiveOperator(id)).thenReturn(Optional.of(operator));
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("operation", operation).put("reason", REASON);
        data.putObject("target").put("id", job.toString());
        BotCallbackAction action = BotConfirmation.prepare(conversations, operator,
                new BotCallbackAction(OpsReasonStep.CONFIRM, data, null, null));
        String token = callbacks.issue(operator, action);
        var sender = new TelegramUser(id, false, null);
        var message = new TelegramMessage(1, new TelegramChat(id, "private"), null, 1, "确认");
        return new TelegramUpdate(id, null, new TelegramCallbackQuery("confirm", sender, message, token));
    }

    private void failedJob() {
        UUID asset = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO media_asset (id, access_level, storage_scope, object_key, content_type, size_bytes, sha256,
                    processing_status, claim_token_hash, city_code, retention_expires_at)
                VALUES (?, 'PRIVATE_REVIEW_EVIDENCE', 'private-review-evidence', 'test', 'image/png', 10,
                    repeat('a', 64), 'FAILED', repeat('b', 64), 'cd', now() + interval '1 day')
                """).param(asset).update();
        jdbc.sql("""
                INSERT INTO media_processing_job (id, asset_id, job_type, status, attempts, next_run_at,
                    created_at, updated_at)
                VALUES (?, ?, 'SANITIZE_AND_PROCESS', 'FAILED', 3, now(), now(), now())
                """).params(job, asset).update();
    }

    private Optional<String> receipt(TelegramUpdate click) {
        return jdbc.sql("SELECT status FROM telegram_bot_update_receipt WHERE update_id = ?")
                .param(click.updateId()).query(String.class).optional();
    }

    private String status() {
        return jdbc.sql("SELECT status FROM media_processing_job WHERE id = ?").param(job).query(String.class).single();
    }

    private int audits() {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE action = 'MEDIA_JOB_RETRIED' AND target_id = ?")
                .param(job.toString()).query(Integer.class).single();
    }
}
