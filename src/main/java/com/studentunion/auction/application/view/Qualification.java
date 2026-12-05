package com.studentunion.auction.application.view;

import java.time.Instant;

/**
 * 中标时复制的资格名称、代码及授予时刻。
 *
 * @param qualificationCode 发给中标会员的资格编码，供授权和台账查询使用
 * @param qualificationName 发放时登记的中标资格展示名称
 * @param grantedAt 中标资格随交割事务发放的 UTC 时刻
 */
public record Qualification(
        String qualificationCode,
        String qualificationName,
        Instant grantedAt) {}
