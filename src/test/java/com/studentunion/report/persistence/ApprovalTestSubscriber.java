package com.studentunion.report.persistence;

import org.springframework.transaction.event.TransactionalEventListener;

import com.studentunion.report.ReportApprovedEvent;

/** 测试专属订阅者，让 Modulith 为真实审核事务建立可验证的投递记录。 */
class ApprovalTestSubscriber {

    @TransactionalEventListener
    void receive(ReportApprovedEvent approved) {
        // 奖励业务留给后续消费者，测试仅检查发布登记与业务状态是否共同提交和回滚。
    }
}
