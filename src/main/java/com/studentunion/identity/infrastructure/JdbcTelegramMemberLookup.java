package com.studentunion.identity.infrastructure;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.identity.TelegramMemberLookup;

/** 外部标识作为精确匹配的字符串保存，查询时同时核对提供方和账号状态。 */
@Repository
class JdbcTelegramMemberLookup implements TelegramMemberLookup {
    private final JdbcClient jdbc;

    JdbcTelegramMemberLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UUID> activeMemberId(long telegramUserId) {
        return jdbc.sql("""
                SELECT e.user_id FROM external_identity e JOIN user_account a ON a.id=e.user_id
                WHERE e.provider='TELEGRAM' AND e.external_user_id=? AND a.status='ACTIVE'
                """).param(Long.toString(telegramUserId)).query(UUID.class).optional();
    }
}
