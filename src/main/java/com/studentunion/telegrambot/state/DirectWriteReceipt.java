package com.studentunion.telegrambot.state;

import java.util.UUID;

/**
 * 更新收据的最小结果，供重复投递核对原操作和拒绝同一目标的迟到指令。
 * @param target 该次实际写入的稳定资源标识
 * @param version 首次写入成功后的资源版本
 */
public record DirectWriteReceipt(UUID target, long version) {}
