package com.studentunion.identity;

import java.util.Optional;
import java.util.UUID;

/** 可信业务同步所用的身份映射，不向调用方公开账号或 Telegram 资料。 */
public interface TelegramMemberLookup {
    /** 返回已绑定且仍启用的站内会员；尚未绑定或已停用均返回空。 */
    Optional<UUID> activeMemberId(long telegramUserId);
}
