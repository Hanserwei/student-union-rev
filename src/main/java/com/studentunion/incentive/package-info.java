/**
 * 积分账本、信誉、徽章、任务活动与排行限界上下文。
 * 仅依赖 shared、report、identity，依据公开契约和事件处理激励，
 * 事件消费需保证重复交付时的幂等性。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Incentives and reputation",
        allowedDependencies = {"shared", "report", "identity"})
package com.studentunion.incentive;
