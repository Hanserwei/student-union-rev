/**
 * 积分竞拍限界上下文。负责竞拍状态、有权参与的主体与积分结算规则，
 * 仅通过 shared、identity、incentive 的公开契约协作。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Points auction",
        allowedDependencies = {"shared", "identity", "incentive"})
package com.studentunion.auction;
