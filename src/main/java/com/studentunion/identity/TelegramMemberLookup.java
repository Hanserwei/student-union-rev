package com.studentunion.identity;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 可信业务同步所用的身份映射，不向调用方公开账号或 Telegram 资料。 */
public interface TelegramMemberLookup {
    /** 返回已绑定且仍启用的站内会员；尚未绑定或已停用均返回空。 */
    Optional<UUID> activeMemberId(long telegramUserId);

    /** 批量解析当前有效绑定，未知或停用的成员不进入结果。持久化适配器使用一次集合查询。 */
    default Map<Long, UUID> activeMemberIds(Collection<Long> telegramUserIds) {
        Map<Long, UUID> members = new HashMap<>();
        telegramUserIds.forEach(id -> activeMemberId(id).ifPresent(user -> members.put(id, user)));
        return members;
    }
}
