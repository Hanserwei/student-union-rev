package com.studentunion.identity.infrastructure;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        return Optional.ofNullable(activeMemberIds(List.of(telegramUserId)).get(telegramUserId));
    }

    @Override
    public Map<Long, UUID> activeMemberIds(Collection<Long> telegramUserIds) {
        return bindings(telegramUserIds, false);
    }

    @Override
    public Map<Long, UUID> lockActiveMemberIds(Collection<Long> telegramUserIds) {
        return bindings(telegramUserIds, true);
    }

    /** 结算只锁绑定行，账号状态仍由发奖前的参榜资格查询复核。普通导入无需持有这些锁。 */
    private Map<Long, UUID> bindings(Collection<Long> telegramUserIds, boolean lock) {
        if (telegramUserIds.isEmpty())
            return Map.of();
        return jdbc.sql("""
                SELECT e.external_user_id, e.user_id FROM external_identity e JOIN user_account a ON a.id = e.user_id
                WHERE e.provider = 'TELEGRAM' AND e.external_user_id IN (:ids) AND a.status = 'ACTIVE'
                """ + (lock ? " ORDER BY e.external_user_id FOR SHARE OF e" : ""))
                .param("ids", telegramUserIds.stream().map(String::valueOf).toList()).query(rs -> {
                    Map<Long, UUID> members = new HashMap<>();
                    while (rs.next())
                        members.put(Long.valueOf(rs.getString(1)), rs.getObject(2, UUID.class));
                    return members;
                });
    }
}
