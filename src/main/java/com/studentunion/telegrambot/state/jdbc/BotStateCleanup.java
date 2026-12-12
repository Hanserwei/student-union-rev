package com.studentunion.telegrambot.state.jdbc;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 小批处理短期载荷，保留调账键、事件键与需要人工核对的结果。
 * SKIP LOCKED 避免清理与仍在执行的认领、日结相互等待。
 */
@Component
class BotStateCleanup {
    private final JdbcClient jdbc;

    BotStateCleanup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 即使停用 Bot 也应清理历史载荷。跨日去重保留八天，已归档的发言计数保留三十天。 */
    @Scheduled(fixedRateString = "30s", initialDelayString = "5m")
    void sweep() {
        deleteBatch("telegram_bot_callback_action", "expires_at <= now()", "expires_at");
        deleteBatch("telegram_bot_conversation", "expires_at <= now()", "expires_at");
        deleteBatch("telegram_bot_group_receipt", "received_at < now() - interval '8 days'", "received_at");
        deleteBatch("telegram_bot_update_receipt",
                "status IN ('DONE', 'REJECTED') AND created_at < now() - interval '8 days'", "created_at");
        deleteBatch("telegram_bot_speech_counter", "finalized_at < now() - interval '30 days'", "finalized_at");
        deleteBatch("telegram_bot_delivery",
                "status IN ('SENT', 'SKIPPED') AND updated_at < now() - interval '7 days'", "updated_at");
        // 发送中断时无法证明远端是否已接受，禁止自动重复广播。
        jdbc.sql("""
                UPDATE telegram_bot_delivery SET status = 'REVIEW', updated_at = now()
                WHERE id IN (SELECT id FROM telegram_bot_delivery
                    WHERE status = 'SENDING' AND updated_at < now() - interval '5 minutes'
                    LIMIT 500 FOR UPDATE SKIP LOCKED)
                """).update();
    }

    /** 表和条件仅由上面的固定清单提供，物理行标识只在同一条 SQL 内使用。 */
    private void deleteBatch(String table, String condition, String order) {
        jdbc.sql("""
                DELETE FROM %s WHERE ctid IN (
                    SELECT ctid FROM %s WHERE %s ORDER BY %s LIMIT 1000 FOR UPDATE SKIP LOCKED
                )
                """.formatted(table, table, condition, order)).update();
    }
}
