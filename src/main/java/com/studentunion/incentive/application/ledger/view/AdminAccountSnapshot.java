package com.studentunion.incentive.application.ledger.view;

import java.util.UUID;

/**
 * 管理端核账余额及账户版本；未开户时版本与所有余额均为零。
 *
 * @param userId 积分与信誉账户所属会员的站内标识
 * @param availablePoints 当前可支配的非负整数积分，已冻结的担保单独记账
 * @param frozenPoints 当前仍用作竞拍担保的非负整数积分
 * @param reputationScore 账户当前的非负整数信誉值，用于判定徽章与竞拍资格
 * @param approvedReportCount 奖励消费者已为该作者确认并去重的通过报告篇数
 * @param version 激励账户的乐观锁版本，未开户时返回零
 */
public record AdminAccountSnapshot(
        UUID userId,
        long availablePoints,
        long frozenPoints,
        long reputationScore,
        int approvedReportCount,
        long version) {}
