package com.studentunion.incentive.api;

/**
 * 单笔人工调账的业务参数。目标账号与当前操作者独立传入，不从交互表单恢复操作者身份。
 *
 * @param kind 待调整账本，仅允许 POINTS 或 REPUTATION
 * @param direction 变动方向，仅允许 CREDIT 或 DEBIT
 * @param amount 要增加或扣减的正整数点数
 * @param idempotencyKey 全局请求键，1 至 80 个字符，同一笔重试时保持不变
 * @param reason 账单和审计共用的非空白原因，最多 500 个字符
 */
public record AccountAdjustmentCommand(
        String kind,
        String direction,
        long amount,
        String idempotencyKey,
        String reason) {}
