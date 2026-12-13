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

    /**
     * 在结算事务内按来源批量核对有效会员，锁定命中的绑定直到提交，防止已核对的来源在冻结名次前转移。
     * @param telegramUserIds 同一统计日的一页来源标识
     * @return 当前有效的来源与站内会员对应关系，未绑定或已停用者缺席
     */
    Map<Long, UUID> lockActiveMemberIds(Collection<Long> telegramUserIds);

    /** 批量解析当前有效绑定，未知或停用的成员不进入结果。持久化适配器使用一次集合查询。 */
    default Map<Long, UUID> activeMemberIds(Collection<Long> telegramUserIds) {
        Map<Long, UUID> members = new HashMap<>();
        telegramUserIds.forEach(id -> activeMemberId(id).ifPresent(user -> members.put(id, user)));
        return members;
    }
}
