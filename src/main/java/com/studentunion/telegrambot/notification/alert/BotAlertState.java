package com.studentunion.telegrambot.notification.alert;

import java.util.UUID;

/**
 * 巡检采样前读取的告警状态，包括已恢复的故障。只有相同代次的观察结果可以触发下一次状态转换。
 * @param alert 监控项及最近一次故障指纹
 * @param generation 最近一次认领或恢复时生成的代次
 * @param resolved 是否已确认恢复，复发时须重新领取租约
 */
public record BotAlertState(BotAlert alert, UUID generation, boolean resolved) {}
