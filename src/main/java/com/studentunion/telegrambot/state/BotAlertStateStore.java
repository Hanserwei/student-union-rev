package com.studentunion.telegrambot.state;

import java.util.Optional;

/** 跨实例协调相同健康告警的通知与恢复。 */
public interface BotAlertStateStore {
    /** 仅首次、指纹改变、恢复后复发或冷却到期时原子取得一次通知资格。 */
    boolean claim(BotAlert alert);

    /** 按稳定的监控项标识读取当前未恢复的指纹，供健康检查重启后确认恢复。 */
    Optional<BotAlert> findActive(String key);

    /** 将尚未恢复的同一指纹标记为已恢复，仅实际发生转换时返回 true。 */
    boolean resolve(BotAlert alert);
}
