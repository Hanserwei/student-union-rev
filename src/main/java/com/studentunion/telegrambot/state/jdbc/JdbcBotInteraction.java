package com.studentunion.telegrambot.state.jdbc;

import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.DomainException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.web.trace.RequestIdFilter;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotCommitActions;
import com.studentunion.telegrambot.state.BotInteraction;
import com.studentunion.telegrambot.state.DirectWriteReceipt;

/**
 * 同一 Telegram 用户的操作在 PostgreSQL 排队，覆盖尚无会话行的首次输入。
 * 普通操作的认领、会话、业务与成功审计共用一个提交点。只在释放锁和连接之后发出回复。
 */
@Service
class JdbcBotInteraction implements BotInteraction {
    private final JdbcClient jdbc;
    private final TelegramOperatorLookup operators;
    private final BotCallbackRepository callbacks;
    private final String botKey;
    private final TransactionTemplate writes;

    JdbcBotInteraction(JdbcClient jdbc, TelegramOperatorLookup operators, BotCallbackRepository callbacks,
            TelegramBotProperties properties, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.operators = operators;
        this.callbacks = callbacks;
        this.botKey = properties.polling().botKey();
        this.writes = new TransactionTemplate(manager);
        writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        writes.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * 在私聊锁内复核身份、认领并收集回复。普通事务回滚后仅对确定拒绝另行认领，冲突卡在该收据提交后重建。
     * 独立任务先提交 RUNNING，异常转 REVIEW。发送失败仅补偿仍匹配的提示步骤。
     * @return 重复更新的核对提示或处理器提示，空值表示无需追加回复
     * @throws ServiceUnavailableException 普通事务暂时不可用，可按原更新重试
     * @throws RuntimeException 未恢复的拒绝、存储或发送异常，独立任务中断及提交后失败均不可自动重做业务
     */
    @Override
    public @Nullable String handle(TelegramOperator operator, TelegramUpdate update,
            Supplier<@Nullable String> action) {
        var pending = new BotCommitActions();
        long id = update.updateId();
        String notice;
        try {
            notice = writes.execute(status -> process(operator, update, pending, action, status));
        } catch (ServiceUnavailableException transientFailure) {
            throw transientFailure;
        } catch (DomainException | OptimisticLockingFailureException | AccessDeniedException rejected) {
            boolean claimed = reject(operator, update, pending);
            if (claimed
                    && (rejected instanceof ConflictException || rejected instanceof OptimisticLockingFailureException)
                    && pending.replyToConflict()) {
                return null;
            }
            throw rejected;
        }
        if (pending.hasBatch()) {
            runIndependent(id, pending);
        }
        pending.send();
        return notice;
    }

    /** 重复投递在私聊锁内短路，普通写入和独立批次的初始收据均在本事务提交。 */
    private @Nullable String process(TelegramOperator operator, TelegramUpdate update, BotCommitActions pending,
            Supplier<@Nullable String> action, TransactionStatus status) {
        lock(operator);
        long id = update.updateId();
        if (!claim(operator, update, "DONE")) {
            return previous(operator, id);
        }
        String result = pending.capture(action);
        // 内层事务可能已标记回滚。此时不能交付本轮排队的卡片，也不能启动独立批次。
        if (status.isRollbackOnly()) {
            throw new ConflictException("状态已变化，请重新查询");
        }
        if (update.message() != null && pending.receipt() != null) {
            recordResult(id, pending.receipt());
        }
        if (pending.hasBatch()) {
            change(id, "RUNNING");
        }
        return result;
    }

    private void lock(TelegramOperator operator) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('telegram-dialog:' || CAST(? AS text), 0))")
                .param(operator.telegramUserId()).query((rs, row) -> true).single();
        // 排队期间绑定或角色可能改变，不能沿用锁外的操作员快照。
        if (operators.findActiveOperator(operator.telegramUserId())
                .filter(current -> current.actor().equals(operator.actor())).isEmpty()) {
            throw new ForbiddenException("操作员身份发生变化，请重新查询");
        }
    }

    private boolean claim(TelegramOperator operator, TelegramUpdate update, String state) {
        return jdbc.sql("""
                INSERT INTO telegram_bot_update_receipt
                    (bot_key, update_id, operator_id, status, trace_id, telegram_user_id, message_id)
                VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """).params(botKey, update.updateId(), operator.userId(), state, RequestIdFilter.currentOrNew(),
                operator.telegramUserId(), update.message() == null ? null : update.message().messageId())
                .update() == 1;
    }

    /** 只向原操作者恢复版本，避免把历史状态当作当前状态。 */
    private String previous(TelegramOperator operator, long id) {
        if (operator.actor().hasRole(ActorRole.ADMIN)) {
            return jdbc.sql("""
                    SELECT result_version FROM telegram_bot_update_receipt WHERE bot_key = ? AND update_id = ?
                      AND operator_id = ? AND telegram_user_id = ? AND result_version IS NOT NULL
                    """).params(botKey, id, operator.userId(), operator.telegramUserId()).query(Long.class).optional()
                    .map(version -> "此指令已完成，原操作版本 " + version + "，请刷新核对当前状态。")
                    .orElse("此更新已处理，请核对原操作结果。");
        }
        return "此更新已处理，请核对原操作结果。";
    }

    /** 同一私聊已持有事务锁。迟到的快捷写入连同本次版本、审计一并回滚，其他目标互不影响。 */
    private void recordResult(long id, DirectWriteReceipt result) {
        int applied = jdbc.sql("""
                UPDATE telegram_bot_update_receipt AS current
                SET action_target = :target, result_version = :version
                WHERE bot_key = :key AND update_id = :id AND NOT EXISTS (
                    SELECT 1 FROM telegram_bot_update_receipt AS newer
                    WHERE newer.bot_key = current.bot_key AND newer.telegram_user_id = current.telegram_user_id
                        AND newer.action_target = :target AND newer.message_id >= current.message_id
                )
                """).param("target", result.target()).param("version", result.version())
                .param("key", botKey).param("id", id).update();
        if (applied != 1) {
            throw new ConflictException("该目标已有更新的指令");
        }
    }

    /** 确定的业务拒绝不再重放。瞬时数据库异常直接回滚，交给传输层使用原更新重试。 */
    private boolean reject(TelegramOperator operator, TelegramUpdate update, BotCommitActions pending) {
        return Boolean.TRUE.equals(writes.execute(_ -> {
            if (!claim(operator, update, "REJECTED")) {
                return false;
            }
            if (pending.removedStep() != null) {
                jdbc.sql("""
                        DELETE FROM telegram_bot_conversation
                        WHERE telegram_user_id = ? AND operator_id = ? AND step_id = ?
                        """).params(operator.telegramUserId(), operator.userId(), pending.removedStep()).update();
            }
            String data = update.callbackQuery() == null ? null : update.callbackQuery().data();
            if (data != null && data.startsWith(BotCallbackRepository.PREFIX)) {
                callbacks.consume(operator, data.substring(BotCallbackRepository.PREFIX.length()));
            }
            return true;
        }));
    }

    /** 重投和物理删除自身分批提交，崩溃时保留执行中收据，禁止再次自动启动整批。 */
    private void runIndependent(long id, BotCommitActions pending) {
        try {
            pending.runBatch(() -> jdbc.sql("""
                    UPDATE telegram_bot_update_receipt SET completed_batches = completed_batches + 1
                    WHERE bot_key = ? AND update_id = ?
                    """).params(botKey, id).update());
            change(id, "DONE");
        } catch (RuntimeException failure) {
            change(id, "REVIEW");
            throw failure;
        }
    }

    private void change(long id, String state) {
        jdbc.sql("UPDATE telegram_bot_update_receipt SET status = ? WHERE bot_key = ? AND update_id = ?")
                .params(state, botKey, id).update();
    }
}
