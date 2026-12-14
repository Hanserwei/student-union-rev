package com.studentunion.telegrambot.notification.alert;

import java.util.Set;
import java.util.UUID;

/**
 * 认领成功后持有的独占租约。相同指纹复发时旧代次不能确认送达或恢复。
 * @param alert 告警类型与异常计数指纹
 * @param generation 本次独占认领的唯一标识
 * @param delivered 当前通知轮次已送达的管理员，补投时跳过
 */
public record BotAlertClaim(BotAlert alert, UUID generation, Set<Long> delivered) {
    /** 防止修改调用方的集合后改变补投目标。 */
    public BotAlertClaim {
        delivered = Set.copyOf(delivered);
    }
}
